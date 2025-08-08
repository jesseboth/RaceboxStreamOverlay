package com.raceboxparser.app.bluetooth

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.util.Log
import com.raceboxparser.app.model.BluetoothDeviceInfo
import com.raceboxparser.app.model.ConnectionStatus
import com.raceboxparser.app.model.RaceboxData
import com.raceboxparser.app.util.ThreadWatchdog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.util.Timer
import java.util.TimerTask
import java.util.UUID

/**
 * Manager class for handling Bluetooth operations with the Racebox Mini
 */
class BluetoothManager(private val context: Context) {
    
    companion object {
        private const val TAG = "BluetoothManager"
        
        // Standard SPP UUID for most Bluetooth devices
        private val SPP_UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        
        // Buffer size for reading data
        private const val BUFFER_SIZE = 1024
        
        // Demo mode update interval (ms)
        private const val DEMO_UPDATE_INTERVAL = 500L
    }
    
    // Bluetooth adapter
    private val bluetoothAdapter: BluetoothAdapter? = BluetoothAdapter.getDefaultAdapter()
    
    // Connection state
    private val _connectionStatus = MutableStateFlow(ConnectionStatus.DISCONNECTED)
    val connectionStatus: StateFlow<ConnectionStatus> = _connectionStatus.asStateFlow()
    
    // Racebox data
    private val _raceboxData = MutableStateFlow(RaceboxData())
    val raceboxData: StateFlow<RaceboxData> = _raceboxData.asStateFlow()
    
    // Socket and streams
    private var socket: BluetoothSocket? = null
    private var inputStream: InputStream? = null
    
    // Flag to control the reading loop
    private var isReading = false
    
    // Flag to control the demo mode
    private var isDemoMode = false
    
    // Timer for demo mode
    private var demoTimer: Timer? = null
    
    /**
     * Check if Bluetooth is available and enabled
     */
    fun isBluetoothEnabled(): Boolean {
        return bluetoothAdapter?.isEnabled == true
    }
    
    /**
     * Get a list of paired devices
     */
    fun getPairedDevices(): List<BluetoothDeviceInfo> {
        val pairedDevices = bluetoothAdapter?.bondedDevices ?: emptySet()
        return pairedDevices.map { device ->
            BluetoothDeviceInfo(
                name = device.name ?: "Unknown Device",
                address = device.address
            )
        }
    }
    
    /**
     * Connect to a device by address
     */
    suspend fun connectToDevice(address: String): Boolean = withContext(Dispatchers.IO) {
        try {
            // Update status
            _connectionStatus.value = ConnectionStatus.CONNECTING
            
            // Get the device
            val device = bluetoothAdapter?.getRemoteDevice(address)
                ?: throw IOException("Device not found")
            
            // Close any existing connection
            closeConnection()
            
            // Create a socket and connect
            socket = device.createRfcommSocketToServiceRecord(SPP_UUID)
            socket?.connect()
            
            // Get the input stream
            inputStream = socket?.inputStream
            
            // Start reading data
            isReading = true
            startReading()
            
            // Update status
            _connectionStatus.value = ConnectionStatus.CONNECTED
            
            true
        } catch (e: Exception) {
            Log.e(TAG, "Error connecting to device: ${e.message}")
            _connectionStatus.value = ConnectionStatus.ERROR
            closeConnection()
            false
        }
    }
    
    /**
     * Close the connection
     */
    fun closeConnection() {
        isReading = false
        
        try {
            inputStream?.close()
            socket?.close()
        } catch (e: Exception) {
            Log.e(TAG, "Error closing connection: ${e.message}")
        }
        
        inputStream = null
        socket = null
        
        if (_connectionStatus.value != ConnectionStatus.ERROR) {
            _connectionStatus.value = ConnectionStatus.DISCONNECTED
        }
    }
    
    /**
     * Start reading data from the device
     */
    private suspend fun startReading() = withContext(Dispatchers.IO) {
        val buffer = ByteArray(BUFFER_SIZE)
        
        while (isReading) {
            try {
                val inputStream = inputStream ?: break
                
                // Read data
                val bytesRead = inputStream.read(buffer)
                
                if (bytesRead > 0) {
                    // Process the data
                    val data = parseRaceboxData(buffer, bytesRead)
                    _raceboxData.value = data
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error reading data: ${e.message}")
                _connectionStatus.value = ConnectionStatus.ERROR
                break
            }
        }
        
        closeConnection()
    }
    
    /**
     * Parse the raw data from the Racebox Mini
     * 
     * Note: This is a placeholder implementation. The actual parsing logic
     * will depend on the Racebox Mini protocol, which needs to be reverse-engineered
     * from the official app or documentation.
     */
    private fun parseRaceboxData(buffer: ByteArray, bytesRead: Int): RaceboxData {
        // TODO: Implement actual parsing logic based on Racebox protocol
        
        // For now, we'll just create dummy data for testing
        // In a real implementation, this would parse the buffer according to the protocol
        return RaceboxData(
            speed = 80f + (Math.random() * 20).toFloat(),
            gForceX = (-1f + (Math.random() * 2).toFloat()),
            gForceY = (-1f + (Math.random() * 2).toFloat()),
            gForceZ = (0.8f + (Math.random() * 0.4).toFloat())
        )
    }
    
    /**
     * Check if a device is currently connected
     */
    fun isDeviceConnected(): Boolean {
        return socket != null && _connectionStatus.value == ConnectionStatus.CONNECTED
    }
    
    /**
     * Generate dummy data for demo mode
     */
    private fun generateDummyData(): RaceboxData {
        return RaceboxData(
            speed = 80f + (Math.random() * 20).toFloat(),
            gForceX = (-1f + (Math.random() * 2).toFloat()),
            gForceY = (-1f + (Math.random() * 2).toFloat()),
            gForceZ = (0.8f + (Math.random() * 0.4).toFloat()),
            timestamp = System.currentTimeMillis()
        )
    }
    
    /**
     * Start demo mode to generate dummy data
     */
    suspend fun startDemoMode() = withContext(Dispatchers.IO) {
        if (isDemoMode) return@withContext
        
        try {
            isDemoMode = true
            Log.i(TAG, "Starting demo mode")
            
            // Stop any existing timer
            stopDemoTimer()
            
            // Generate initial dummy data
            _raceboxData.value = generateDummyData()
            
            // Define a restartable demo mode function
            val startDemoThread = {
                Thread {
                    try {
                        Log.d(TAG, "Demo mode thread started")
                        // Keep generating data until demo mode is turned off
                        while (isDemoMode) {
                            try {
                                val newData = generateDummyData()
                                _raceboxData.value = newData
                                
                                // Update the watchdog timestamp
                                ThreadWatchdog.updateThreadTimestamp("DemoModeThread")
                                
                                Thread.sleep(DEMO_UPDATE_INTERVAL)
                            } catch (e: InterruptedException) {
                                Log.d(TAG, "Demo mode thread interrupted")
                                break
                            } catch (e: Exception) {
                                Log.e(TAG, "Error in demo mode thread: ${e.message}")
                                e.printStackTrace()
                            }
                        }
                        Log.d(TAG, "Demo mode thread finished")
                    } catch (e: Exception) {
                        Log.e(TAG, "Critical error in demo mode thread: ${e.message}")
                        e.printStackTrace()
                    }
                }.apply {
                    // Make this a daemon thread that won't prevent app shutdown
                    isDaemon = true
                    name = "DemoModeThread"
                    priority = Thread.MAX_PRIORITY
                    start()
                }
            }
            
            // Start the initial thread
            startDemoThread()
            
            // Register with the watchdog
            ThreadWatchdog.registerThread("DemoModeThread") {
                Log.w(TAG, "Demo mode thread died, restarting...")
                startDemoThread()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error in demo mode: ${e.message}")
            e.printStackTrace()
            isDemoMode = false
            stopDemoTimer()
        }
    }
    
    /**
     * Stop the demo timer
     */
    private fun stopDemoTimer() {
        try {
            demoTimer?.cancel()
            demoTimer = null
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping demo timer: ${e.message}")
            e.printStackTrace()
        }
    }
    
    /**
     * Stop demo mode
     */
    fun stopDemoMode() {
        isDemoMode = false
        stopDemoTimer()
        
        // Unregister from watchdog
        ThreadWatchdog.unregisterThread("DemoModeThread")
        
        Log.i(TAG, "Stopping demo mode")
    }
    
    /**
     * Check if demo mode is active
     */
    fun isDemoModeActive(): Boolean {
        return isDemoMode
    }
}
