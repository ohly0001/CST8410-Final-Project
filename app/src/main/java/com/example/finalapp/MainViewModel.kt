package com.example.finalapp

import android.Manifest
import android.app.Application
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.graphics.Bitmap
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.util.Base64
import androidx.annotation.RequiresPermission
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.finalapp.bt.BluetoothManager
import com.example.finalapp.data.AppDatabase
import com.example.finalapp.data.HistoryEntity
import com.example.finalapp.model.SensorMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.util.UUID

class MainViewModel(application: Application) : AndroidViewModel(application), SensorEventListener {
    private val app = application
    private val sensorManager = app.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val lightSensor = sensorManager.getDefaultSensor(Sensor.TYPE_LIGHT)
    private val proxSensor = sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY)

    val adapter = BluetoothAdapter.getDefaultAdapter()
    private val uuid: UUID = UUID.randomUUID() // app session UUID; displayed as QR
    val uuidString: String get() = uuid.toString()
    val deviceName: String @RequiresPermission(Manifest.permission.BLUETOOTH_CONNECT)
    get() = adapter.name ?: "Unknown"

    // flows for UI
    private val _localLight = MutableStateFlow<Float?>(null)
    val localLight: StateFlow<Float?> = _localLight

    private val _localProx = MutableStateFlow<Float?>(null)
    val localProx: StateFlow<Float?> = _localProx

    private val _localThumbBase64 = MutableStateFlow<String?>(null)
    val localThumbBase64: StateFlow<String?> = _localThumbBase64

    private val _remoteMessages = MutableStateFlow<List<SensorMessage>>(emptyList())
    val remoteMessages: StateFlow<List<SensorMessage>> = _remoteMessages

    private val db = AppDatabase.get(app).historyDao()
    private val btManager = BluetoothManager(adapter, "FinalAppService", uuid)

    private val json = Json { encodeDefaults = true }

    init {
        registerSensors()
    }

    fun registerSensors() {
        sensorManager.registerListener(this, lightSensor, SensorManager.SENSOR_DELAY_NORMAL)
        sensorManager.registerListener(this, proxSensor, SensorManager.SENSOR_DELAY_NORMAL)
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_LIGHT -> _localLight.value = event.values.firstOrNull()
            Sensor.TYPE_PROXIMITY -> _localProx.value = event.values.firstOrNull()
        }
        // broadcast local values to connected sockets — omitted here, but you can implement sending
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    fun setThumbnailBitmap(bitmap: Bitmap) {
        viewModelScope.launch {
            val base64 = bitmapToBase64(bitmap)
            _localThumbBase64.value = base64
        }
    }

    private suspend fun bitmapToBase64(bitmap: Bitmap): String = withContext(Dispatchers.IO) {
        val baos = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 70, baos)
        Base64.encodeToString(baos.toByteArray(), Base64.DEFAULT)
    }

    fun startServer(onNewRemote: (SensorMessage) -> Unit) {
        viewModelScope.launch {
            btManager.startServer { wrapper ->
                // read incoming lines (in a loop)
                viewModelScope.launch {
                    while (true) {
                        val line = wrapper.readLine() ?: break
                        try {
                            val msg = json.decodeFromString<SensorMessage>(line)
                            // update remote list
                            _remoteMessages.value += msg
                            onNewRemote(msg)
                        } catch (_: Exception) {
                            // ignore
                        }
                    }
                }
            }
        }
    }

    fun stopServer() {
        btManager.stopServer()
    }

    fun connectTo(device: android.bluetooth.BluetoothDevice, onConnected: (Boolean) -> Unit) {
        viewModelScope.launch {
            val wrapper = btManager.connectTo(device)
            if (wrapper != null) {
                onConnected(true)
                // spawn read loop
                viewModelScope.launch {
                    while (true) {
                        val line = wrapper.readLine() ?: break
                        try {
                            val msg = json.decodeFromString<SensorMessage>(line)
                            _remoteMessages.value += msg
                        } catch (_: Exception) {}
                    }
                }
            } else {
                onConnected(false)
            }
        }
    }

    // Saves to local DB and posts to server
    fun takePhotoAndUpload(serverUrl: String) {
        viewModelScope.launch {
            val base64 = _localThumbBase64.value
            val entry = HistoryEntity(
                timestamp = System.currentTimeMillis(),
                localLight = _localLight.value,
                localProximity = _localProx.value,
                remoteDeviceName = _remoteMessages.value.lastOrNull()?.deviceName,
                remoteUUID = _remoteMessages.value.lastOrNull()?.uuid,
                remoteLight = _remoteMessages.value.lastOrNull()?.light,
                remoteProximity = _remoteMessages.value.lastOrNull()?.proximity,
                imageBase64 = base64
            )
            db.insert(entry)

            // post to server
            val payload = mapOf(
                "timestamp" to entry.timestamp,
                "localLight" to entry.localLight,
                "localProximity" to entry.localProximity,
                "remoteDeviceName" to entry.remoteDeviceName,
                "remoteUUID" to entry.remoteUUID,
                "remoteLight" to entry.remoteLight,
                "remoteProximity" to entry.remoteProximity,
                "imageBase64" to entry.imageBase64
            )
            val body = json.encodeToString(payload).toRequestBody("application/json".toMediaType())
            val req = Request.Builder().url("$serverUrl/upload").post(body).build()
            val client = OkHttpClient()
            try {
                client.newCall(req).execute().use { _ ->
                    // ignore body
                }
            } catch (_: Exception) {
                // network failed; we still saved locally
            }
        }
    }

    fun clearHistory(serverUrl: String) {
        viewModelScope.launch {
            db.clearAll()
            // ask server to clear
            val client = OkHttpClient()
            val req = Request.Builder().url("$serverUrl/clear").post("".toRequestBody("text/plain".toMediaType())).build()
            try { client.newCall(req).execute().use{} } catch(_: Exception) {}
        }
    }
}
