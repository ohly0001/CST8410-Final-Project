package com.example.finalapp.bt

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.*
import java.util.*

class BluetoothManager(
    private val adapter: BluetoothAdapter,
    private val serviceName: String = "BTPhotoRecorderService",
    private val serviceUuid: UUID
) {
    private var serverSocket: BluetoothServerSocket? = null
    private val tag = "BluetoothManager"

    suspend fun startServer(onNewConnection: (SocketWrapper) -> Unit) = withContext(Dispatchers.IO) {
        serverSocket = adapter.listenUsingRfcommWithServiceRecord(serviceName, serviceUuid)
        while (true) {
            val socket = try {
                serverSocket?.accept()
            } catch (e: IOException) {
                Log.e(tag, "Server accept failed: ${e.message}")
                break
            }
            socket?.let {
                val wrapper = SocketWrapper(it)
                onNewConnection(wrapper)
            }
        }
    }

    fun stopServer() {
        try {
            serverSocket?.close()
        } catch (e: Exception) { }
    }

    suspend fun connectTo(device: BluetoothDevice): SocketWrapper? = withContext(Dispatchers.IO) {
        val uuid = serviceUuid
        val socket = device.createRfcommSocketToServiceRecord(uuid)
        adapter.cancelDiscovery()
        try {
            socket.connect()
            SocketWrapper(socket)
        } catch (e: IOException) {
            Log.e(tag, "connect failed: ${e.message}")
            try { socket.close() } catch (x: Exception) {}
            null
        }
    }

    // wrapper to read/write lines (JSON messages)
    class SocketWrapper(private val socket: BluetoothSocket) {
        private val reader = BufferedReader(InputStreamReader(socket.inputStream))
        private val writer = BufferedWriter(OutputStreamWriter(socket.outputStream))

        suspend fun sendLine(line: String) = withContext(Dispatchers.IO) {
            writer.write(line + "\n")
            writer.flush()
        }

        suspend fun readLine(): String? = withContext(Dispatchers.IO) {
            reader.readLine()
        }

        fun close() {
            try { socket.close() } catch (e: Exception) {}
        }
    }
}