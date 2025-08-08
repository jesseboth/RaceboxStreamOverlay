package com.raceboxparser.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.raceboxparser.app.MainActivity
import com.raceboxparser.app.R
import com.raceboxparser.app.bluetooth.BluetoothManager
import com.raceboxparser.app.model.ConnectionStatus
import com.raceboxparser.app.model.RaceboxData
import com.raceboxparser.app.model.ServiceStatus
import com.raceboxparser.app.server.HttpServer
import com.raceboxparser.app.util.AppConfig
import com.raceboxparser.app.util.ThreadWatchdog
import com.raceboxparser.app.util.WakeLockManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Background service for maintaining Bluetooth connection and HTTP server
 */
class RaceboxService : Service() {
    
    companion object {
        private const val TAG = "RaceboxService"
        private const val NOTIFICATION_ID = 1
        private const val CHANNEL_ID = "RaceboxServiceChannel"
        private const val DEFAULT_PORT = 8080
    }
    
    // Binder for client communication
    private val binder = LocalBinder()
    
    // Coroutine scope for service operations
    private val serviceJob = SupervisorJob()
    private val serviceScope = CoroutineScope(Dispatchers.IO + serviceJob)
    
    // Bluetooth manager
    private lateinit var _bluetoothManager: BluetoothManager
    val bluetoothManager: BluetoothManager
        get() = _bluetoothManager
    
    // HTTP server
    private var httpServer: HttpServer? = null
    private var serverPort = DEFAULT_PORT
    
    // Service status
    private val _serviceStatus = MutableStateFlow(ServiceStatus())
    val serviceStatus: StateFlow<ServiceStatus> = _serviceStatus.asStateFlow()
    
    // Racebox data
    private val _raceboxData = MutableStateFlow(RaceboxData())
    val raceboxData: StateFlow<RaceboxData> = _raceboxData.asStateFlow()
    
    /**
     * Called when the service is created
     */
    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "Service created")
        
        try {
            // Start the thread watchdog
            ThreadWatchdog.start()
            
            // Initialize Bluetooth manager
            try {
                _bluetoothManager = BluetoothManager(this)
            } catch (e: Exception) {
                Log.e(TAG, "Error initializing Bluetooth manager: ${e.message}")
                e.printStackTrace()
            }
            
            // Collect connection status
            serviceScope.launch {
                try {
                    bluetoothManager.connectionStatus.collectLatest { status ->
                        try {
                            _serviceStatus.value = _serviceStatus.value.copy(
                                connectionStatus = status,
                                errorMessage = if (status == ConnectionStatus.ERROR) "Connection error" else null
                            )
                            
                            // Update notification
                            updateNotification()
                            
                            // Restart HTTP server when connection status changes to update demo mode
                            if (httpServer != null && _serviceStatus.value.isRunning) {
                                startHttpServer()
                            }
                        } catch (e: Exception) {
                            Log.e(TAG, "Error processing connection status: ${e.message}")
                            e.printStackTrace()
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error collecting connection status: ${e.message}")
                    e.printStackTrace()
                }
            }
            
            // Collect Racebox data
            serviceScope.launch {
                try {
                    bluetoothManager.raceboxData.collectLatest { data ->
                        try {
                            _raceboxData.value = data
                        } catch (e: Exception) {
                            Log.e(TAG, "Error updating Racebox data: ${e.message}")
                            e.printStackTrace()
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error collecting Racebox data: ${e.message}")
                    e.printStackTrace()
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error in onCreate: ${e.message}")
            e.printStackTrace()
        }
    }
    
    /**
     * Called when the service is started
     */
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.d(TAG, "Service started")
        
        try {
            // Create notification channel (lightweight operation, can stay on main thread)
            try {
                createNotificationChannel()
            } catch (e: Exception) {
                Log.e(TAG, "Error creating notification channel: ${e.message}")
                e.printStackTrace()
            }
            
            // Start as a foreground service with notification (required on main thread)
            try {
                startForeground(NOTIFICATION_ID, createNotification())
            } catch (e: Exception) {
                Log.e(TAG, "Error starting foreground service: ${e.message}")
                e.printStackTrace()
            }
            
            // Acquire a wake lock to prevent the service from being killed
            try {
                WakeLockManager.acquireWakeLock(applicationContext, "RaceboxService")
                Log.d(TAG, "Wake lock acquired for service")
            } catch (e: Exception) {
                Log.e(TAG, "Error acquiring wake lock: ${e.message}")
                e.printStackTrace()
            }
            
            // Set service as running immediately so UI can update
            _serviceStatus.value = _serviceStatus.value.copy(
                isRunning = true,
                serverPort = serverPort
            )
            
            // Move all heavy operations to background thread
            serviceScope.launch(Dispatchers.IO) {
                try {
                    Log.d(TAG, "Starting background setup tasks")
                    
                    // Start HTTP server
                    try {
                        startHttpServer()
                    } catch (e: Exception) {
                        Log.e(TAG, "Error starting HTTP server: ${e.message}")
                        e.printStackTrace()
                    }
                    
                    // Start demo mode if no device is connected
                    try {
                        startDemoModeIfNeeded()
                    } catch (e: Exception) {
                        Log.e(TAG, "Error starting demo mode: ${e.message}")
                        e.printStackTrace()
                    }
                    
                    Log.d(TAG, "Background setup tasks completed")
                } catch (e: Exception) {
                    Log.e(TAG, "Error in background setup tasks: ${e.message}")
                    e.printStackTrace()
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error in onStartCommand: ${e.message}")
            e.printStackTrace()
        }
        
        return START_STICKY
    }
    
    /**
     * Start demo mode if no device is connected, based on app configuration
     */
    private fun startDemoModeIfNeeded() {
        try {
            if (!bluetoothManager.isDeviceConnected()) {
                if (AppConfig.AUTO_ENTER_DEMO_MODE) {
                    // Enter demo mode automatically
                    Log.i(TAG, "No device connected, starting demo mode (AUTO_ENTER_DEMO_MODE=true)")
                    
                    // Update service status to show demo mode
                    _serviceStatus.value = _serviceStatus.value.copy(
                        connectionStatus = ConnectionStatus.DISCONNECTED,
                        errorMessage = "Running in demo mode - no device connected"
                    )
                    
                    // Start demo mode in a coroutine with a timeout
                    serviceScope.launch {
                        try {
                            withContext(Dispatchers.IO) {
                                bluetoothManager.startDemoMode()
                            }
                        } catch (e: Exception) {
                            Log.e(TAG, "Error starting demo mode: ${e.message}")
                            e.printStackTrace()
                        }
                    }
                } else {
                    // Just show a warning - demo mode is disabled by configuration
                    Log.w(TAG, "No device connected, demo mode disabled (AUTO_ENTER_DEMO_MODE=false)")
                    _serviceStatus.value = _serviceStatus.value.copy(
                        connectionStatus = ConnectionStatus.DISCONNECTED,
                        errorMessage = "Warning: No Racebox device connected - data unavailable"
                    )
                }
                
                // Update notification in both cases
                updateNotification()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error in startDemoModeIfNeeded: ${e.message}")
            e.printStackTrace()
        }
    }
    
    /**
     * Called when the service is bound
     */
    override fun onBind(intent: Intent?): IBinder {
        return binder
    }
    
    /**
     * Called when the service is destroyed
     */
    override fun onDestroy() {
        super.onDestroy()
        Log.d(TAG, "Service destroyed")
        
        try {
            // Release wake lock
            try {
                WakeLockManager.releaseWakeLock("RaceboxService")
                Log.d(TAG, "Wake lock released for service")
            } catch (e: Exception) {
                Log.e(TAG, "Error releasing wake lock: ${e.message}")
                e.printStackTrace()
            }
            
            // Stop the watchdog
            try {
                ThreadWatchdog.stop()
                Log.d(TAG, "Thread watchdog stopped")
            } catch (e: Exception) {
                Log.e(TAG, "Error stopping thread watchdog: ${e.message}")
                e.printStackTrace()
            }
            
            // Stop HTTP server
            try {
                stopHttpServer()
            } catch (e: Exception) {
                Log.e(TAG, "Error stopping HTTP server in onDestroy: ${e.message}")
                e.printStackTrace()
            }
            
            // Stop demo mode if active
            try {
                bluetoothManager.stopDemoMode()
            } catch (e: Exception) {
                Log.e(TAG, "Error stopping demo mode in onDestroy: ${e.message}")
                e.printStackTrace()
            }
            
            // Close Bluetooth connection
            try {
                bluetoothManager.closeConnection()
            } catch (e: Exception) {
                Log.e(TAG, "Error closing Bluetooth connection in onDestroy: ${e.message}")
                e.printStackTrace()
            }
            
            // Cancel coroutines
            try {
                serviceJob.cancel()
            } catch (e: Exception) {
                Log.e(TAG, "Error canceling coroutines in onDestroy: ${e.message}")
                e.printStackTrace()
            }
            
            // Update service status
            try {
                _serviceStatus.value = _serviceStatus.value.copy(
                    isRunning = false
                )
            } catch (e: Exception) {
                Log.e(TAG, "Error updating service status in onDestroy: ${e.message}")
                e.printStackTrace()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error in onDestroy: ${e.message}")
            e.printStackTrace()
        }
    }
    
    /**
     * Connect to a Bluetooth device
     */
    fun connectToDevice(address: String) {
        try {
            serviceScope.launch {
                try {
                    Log.i(TAG, "Connecting to device: $address")
                    bluetoothManager.connectToDevice(address)
                } catch (e: Exception) {
                    Log.e(TAG, "Error connecting to device: ${e.message}")
                    e.printStackTrace()
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error launching connect coroutine: ${e.message}")
            e.printStackTrace()
        }
    }
    
    /**
     * Start the HTTP server
     */
    private fun startHttpServer() {
        try {
            // Stop any existing server
            try {
                stopHttpServer()
            } catch (e: Exception) {
                Log.e(TAG, "Error stopping existing HTTP server: ${e.message}")
                e.printStackTrace()
            }
            
            // Create and start a new server with demo mode status
            try {
                val isDemoMode = try {
                    bluetoothManager.isDemoModeActive()
                } catch (e: Exception) {
                    Log.e(TAG, "Error checking demo mode: ${e.message}")
                    e.printStackTrace()
                    false
                }
                
                httpServer = HttpServer(
                    port = serverPort, 
                    raceboxDataFlow = _raceboxData,
                    isDemoMode = isDemoMode
                )
                httpServer?.start()
                
                // Get the device's IP address for the notification
                val ipAddress = try {
                    getDeviceIpAddress()
                } catch (e: Exception) {
                    Log.e(TAG, "Error getting device IP address: ${e.message}")
                    e.printStackTrace()
                    ""
                }
                
                // Update service status with server info
                _serviceStatus.value = _serviceStatus.value.copy(
                    serverPort = serverPort,
                    errorMessage = if (ipAddress.isNotEmpty()) {
                        "Server URL: http://$ipAddress:$serverPort or http://localhost:$serverPort"
                    } else {
                        "Server URL: http://localhost:$serverPort"
                    }
                )
                
                Log.i(TAG, "HTTP server started on port $serverPort")
            } catch (e: Exception) {
                Log.e(TAG, "Error creating or starting HTTP server: ${e.message}")
                e.printStackTrace()
                _serviceStatus.value = _serviceStatus.value.copy(
                    errorMessage = "Failed to start server: ${e.message}"
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start HTTP server (outer try/catch): ${e.message}")
            e.printStackTrace()
            _serviceStatus.value = _serviceStatus.value.copy(
                errorMessage = "Failed to start server: ${e.message}"
            )
        }
    }
    
    /**
     * Get the device's IP address
     */
    private fun getDeviceIpAddress(): String {
        try {
            val interfaces = java.net.NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val networkInterface = interfaces.nextElement()
                
                // Skip loopback and inactive interfaces
                if (networkInterface.isLoopback || !networkInterface.isUp) {
                    continue
                }
                
                val addresses = networkInterface.inetAddresses
                while (addresses.hasMoreElements()) {
                    val address = addresses.nextElement()
                    
                    // Skip IPv6 and loopback addresses
                    if (address.isLoopbackAddress || address is java.net.Inet6Address) {
                        continue
                    }
                    
                    return address.hostAddress
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error getting device IP address: ${e.message}")
        }
        
        return ""
    }
    
    /**
     * Stop the HTTP server
     */
    private fun stopHttpServer() {
        try {
            if (httpServer != null) {
                try {
                    httpServer?.stop()
                    Log.i(TAG, "HTTP server stopped")
                } catch (e: Exception) {
                    Log.e(TAG, "Error stopping HTTP server: ${e.message}")
                    e.printStackTrace()
                } finally {
                    httpServer = null
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error in stopHttpServer: ${e.message}")
            e.printStackTrace()
            httpServer = null
        }
    }
    
    /**
     * Create the notification channel
     */
    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val name = "Racebox Service"
            val descriptionText = "Racebox data service"
            val importance = NotificationManager.IMPORTANCE_LOW
            val channel = NotificationChannel(CHANNEL_ID, name, importance).apply {
                description = descriptionText
            }
            
            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.createNotificationChannel(channel)
        }
    }
    
    /**
     * Create the notification
     */
    private fun createNotification(): Notification {
        try {
            val pendingIntent = PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE
            )
            
            val isDemoMode = try {
                bluetoothManager.isDemoModeActive()
            } catch (e: Exception) {
                Log.e(TAG, "Error checking demo mode in createNotification: ${e.message}")
                e.printStackTrace()
                false
            }
            
            val status = when {
                isDemoMode -> "Demo Mode (No Device)"
                _serviceStatus.value.connectionStatus == ConnectionStatus.CONNECTED -> "Connected"
                _serviceStatus.value.connectionStatus == ConnectionStatus.CONNECTING -> "Connecting..."
                _serviceStatus.value.connectionStatus == ConnectionStatus.DISCONNECTED -> "Disconnected"
                else -> "Error"
            }
            
            return NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("Racebox Parser")
                .setContentText("Status: $status")
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentIntent(pendingIntent)
                .build()
        } catch (e: Exception) {
            Log.e(TAG, "Error creating notification: ${e.message}")
            e.printStackTrace()
            
            // Return a basic notification as fallback
            return NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("Racebox Parser")
                .setContentText("Service Running")
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .build()
        }
    }
    
    /**
     * Update the notification
     */
    private fun updateNotification() {
        try {
            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.notify(NOTIFICATION_ID, createNotification())
        } catch (e: Exception) {
            Log.e(TAG, "Error updating notification: ${e.message}")
            e.printStackTrace()
        }
    }
    
    /**
     * Binder class for client communication
     */
    inner class LocalBinder : Binder() {
        fun getService(): RaceboxService = this@RaceboxService
    }
}
