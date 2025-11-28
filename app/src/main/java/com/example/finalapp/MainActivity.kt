package com.example.finalapp

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.finalapp.data.AppDatabase
import com.example.finalapp.ui.theme.FinalAppTheme
import com.google.zxing.BarcodeFormat
import com.journeyapps.barcodescanner.BarcodeEncoder

class MainActivity : ComponentActivity() {

    private val vm: MainViewModel by viewModels()
    //Emulator: http://10.0.2.2:3000
    private val serverUrl = "http://192.168.1.100:3000"

    // Camera launcher
    private val takePictureLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                val bmp = result.data?.extras?.get("data") as? Bitmap
                bmp?.let { vm.setThumbnailBitmap(it) }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Request basic runtime permissions
        requestPermissions(
            arrayOf(
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.CAMERA,
                Manifest.permission.ACCESS_FINE_LOCATION
            ), 1
        )

        setContent {
            FinalAppTheme {
                val localLight by vm.localLight.collectAsState()
                val localProx by vm.localProx.collectAsState()
                val localThumb by vm.localThumbBase64.collectAsState()
                val remotes by vm.remoteMessages.collectAsState()

                Scaffold(
                    topBar = { TopAppBar(title = { Text("Final App") }) },
                    content = { padding ->
                        Column(
                            modifier = Modifier
                                .padding(padding)
                                .padding(16.dp)
                        ) {
                            Text("Device: ${vm.deviceName}")
                            Spacer(Modifier.height(8.dp))

                            Row {
                                Button(onClick = { vm.startServer {} }) { Text("Start server") }
                                Spacer(Modifier.width(8.dp))
                                Button(onClick = { vm.stopServer() }) { Text("Stop server") }
                            }

                            Spacer(Modifier.height(12.dp))

                            // QR code of UUID
                            val barcodeEncoder = BarcodeEncoder()
                            val bitmapQr = barcodeEncoder.encodeBitmap(
                                vm.uuidString,
                                BarcodeFormat.QR_CODE, 300, 300
                            )
                            Image(
                                bitmap = bitmapQr.asImageBitmap(),
                                contentDescription = "UUID QR",
                                modifier = Modifier.size(150.dp)
                            )

                            Spacer(Modifier.height(12.dp))

                            // Connect to remote
                            Button(onClick = { connectToRemote() }) { Text("Connect to remote device") }

                            Spacer(Modifier.height(12.dp))
                            Text("Local Sensors")
                            SensorRow("Ambient Light", localLight?.toString() ?: "n/a")
                            SensorRow("Proximity", localProx?.toString() ?: "n/a")
                            if (localThumb != null) {
                                val bytes =
                                    android.util.Base64.decode(localThumb, android.util.Base64.DEFAULT)
                                val bmp =
                                    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Thumbnail",
                                    modifier = Modifier.size(80.dp)
                                )
                            } else {
                                Text("No thumbnail yet")
                            }

                            Spacer(Modifier.height(12.dp))
                            Button(onClick = {
                                val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
                                takePictureLauncher.launch(intent)
                            }) {
                                Text("Take Photo (capture thumbnail)")
                            }

                            Spacer(Modifier.height(12.dp))
                            Text("Remote Devices")
                            LazyColumn {
                                items(remotes.size) { idx ->
                                    val m = remotes[idx]
                                    Card(
                                        modifier = Modifier
                                            .padding(8.dp)
                                            .fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.padding(8.dp)) {
                                            Text("Device: ${m.deviceName}")
                                            Text("UUID: ${m.uuid}")
                                            Text("Light: ${m.light}")
                                            Text("Proximity: ${m.proximity}")
                                        }
                                    }
                                }
                            }

                            Spacer(Modifier.height(12.dp))
                            Button(onClick = {
                                vm.takePhotoAndUpload(serverUrl) // change server IP as needed
                                Toast.makeText(this@MainActivity, "Uploaded & saved locally", Toast.LENGTH_SHORT).show()
                            }) { Text("Take photo + upload to server") }

                            Spacer(Modifier.height(12.dp))
                            Button(onClick = {
                                vm.clearHistory(serverUrl)
                                Toast.makeText(this@MainActivity, "Cleared local and asked server to clear", Toast.LENGTH_SHORT).show()
                            }) { Text("Clear history (local + server)") }

                            Spacer(Modifier.height(12.dp))
                            Divider()
                            Text("History")
                            HistoryList(vm)
                        }
                    }
                )
            }
        }
    }

    private fun connectToRemote() {
        val pairedDevices: Set<BluetoothDevice>? = vm.adapter.bondedDevices
        if (!pairedDevices.isNullOrEmpty()) {
            val device = pairedDevices.first() // simple demo: pick first paired device
            vm.connectTo(device) { success ->
                if (success) {
                    Toast.makeText(this, "Connected to ${device.name}", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "Failed to connect", Toast.LENGTH_SHORT).show()
                }
            }
        } else {
            Toast.makeText(this, "No paired devices found", Toast.LENGTH_SHORT).show()
        }
    }
}

@Composable
fun SensorRow(name: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(8.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(name)
        Text(value)
    }
}

@Composable
fun HistoryList(vm: MainViewModel) {
    val context = LocalContext.current
    val db = AppDatabase.get(context).historyDao()
    val items by androidx.compose.runtime.produceState(initialValue = emptyList<com.example.finalapp.data.HistoryEntity>()) {
        db.getAll().collect { value = it }
    }
    LazyColumn {
        items(items.size) { idx ->
            val it = items[idx]
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(6.dp)
                    .clickable {
                        // You can add dialog showing all details
                    }
            ) {
                Column(modifier = Modifier.padding(8.dp)) {
                    Text(text = "Time: ${java.util.Date(it.timestamp)}")
                    Text(text = "Local Light: ${it.localLight}")
                    Text(text = "Local Proximity: ${it.localProximity}")
                }
            }
        }
    }
}
