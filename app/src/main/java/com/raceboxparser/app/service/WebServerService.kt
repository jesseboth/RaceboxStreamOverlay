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
import com.raceboxparser.app.model.RaceboxData
import com.raceboxparser.app.server.HttpServer
import com.raceboxparser.app.util.ThreadWatchdog
import com.raceboxparser.app.util.WakeLockManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Timer
import java.util.TimerTask

/**
 * Standalone service for running the HTTP server with simulated data
 * This service is completely decoupled from Bluetooth functionality
 */
class WebServerService : Service() {
    
    companion object {
        private const val TAG = "WebServerService"
        private const val NOTIFICATION_ID = 2
        private const val CHANNEL_ID = "WebServerServiceChannel"
        private const val DEFAULT_PORT = 8080
        private const val DATA_UPDATE_INTERVAL = 500L // 500ms
    }
    
    // Binder for client communication
    private val binder = LocalBinder()
    
    // Coroutine scope for service operations
    private val serviceJob = SupervisorJob()
    private val serviceScope = CoroutineScope(Dispatchers.IO + serviceJob)
    
    // HTTP server
    private var httpServer: HttpServer? = null
    private var serverPort = DEFAULT_PORT
    
    // Service status
    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()
    
    // Racebox data (simulated)
    private val _raceboxData = MutableStateFlow(RaceboxData())
    val raceboxData: StateFlow<RaceboxData> = _raceboxData.asStateFlow()
    
    // Flag to control the data generation thread
    private var isGeneratingData = false
    
    // Thread for generating data
    private var dataGenerationThread: Thread? = null
    
    /**
     * Called when the service is created
     */
    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "Service created")
    }
    
    /**
     * Called when the service is started
     */
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.d(TAG, "Service started")
        
        try {
            // Create notification channel
            createNotificationChannel()
            
            // Start as a foreground service with notification
            startForeground(NOTIFICATION_ID, createNotification())
            
            // Acquire a wake lock to prevent the service from being killed
            try {
                WakeLockManager.acquireWakeLock(applicationContext, "WebServerService")
                Log.d(TAG, "Wake lock acquired for web server")
            } catch (e: Exception) {
                Log.e(TAG, "Error acquiring wake lock: ${e.message}")
                e.printStackTrace()
            }
            
            // Move server startup to a background thread to avoid ANR
            serviceScope.launch(Dispatchers.IO) {
                try {
                    Log.d(TAG, "Starting HTTP server in background thread")
                    // Start HTTP server
                    startHttpServer()
                    
                    // Start generating simulated data
                    startDataGeneration()
                    
                    // Update running status on main thread
                    withContext(Dispatchers.Main) {
                        _isRunning.value = true
                        Log.d(TAG, "Web server is now running")
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error starting server in background: ${e.message}")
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
                WakeLockManager.releaseWakeLock("WebServerService")
                Log.d(TAG, "Wake lock released for web server")
            } catch (e: Exception) {
                Log.e(TAG, "Error releasing wake lock: ${e.message}")
                e.printStackTrace()
            }
            
            // Stop HTTP server
            stopHttpServer()
            
            // Stop data generation
            stopDataGeneration()
            
            // Cancel coroutines
            serviceJob.cancel()
            
            // Update running status
            _isRunning.value = false
            
        } catch (e: Exception) {
            Log.e(TAG, "Error in onDestroy: ${e.message}")
            e.printStackTrace()
        }
    }
    
    /**
     * Start the HTTP server
     */
    private fun startHttpServer() {
        try {
            // Stop any existing server
            stopHttpServer()
            
            // Create and start a new server
            httpServer = HttpServer(
                port = serverPort,
                raceboxDataFlow = _raceboxData,
                isDemoMode = true // Always in demo mode
            )
            httpServer?.start()
            
            // Get the device's IP address for the notification
            val ipAddress = getDeviceIpAddress()
            
            Log.i(TAG, "HTTP server started on port $serverPort")
            Log.i(TAG, "Server URLs: http://$ipAddress:$serverPort or http://localhost:$serverPort")
            
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start HTTP server: ${e.message}")
            e.printStackTrace()
        }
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
     * Start generating simulated data
     */
    private fun startDataGeneration() {
        try {
            // Stop any existing data generation
            stopDataGeneration()
            
            // Generate initial data
            _raceboxData.value = generateSimulatedData()
            
            // Set flag to indicate data generation is active
            isGeneratingData = true
            
            // Define a restartable data generation function
            val startDataThread = {
                Thread {
                    try {
                        Log.d(TAG, "Data generation thread started")
                        // Keep generating data until stopped
                        while (isGeneratingData) {
                            try {
                                // Generate new data
                                val newData = generateSimulatedData()
                                _raceboxData.value = newData
                                
                                // Update the watchdog timestamp
                                ThreadWatchdog.updateThreadTimestamp("WebServerDataGenerationThread")
                                
                                // Sleep for the update interval
                                Thread.sleep(DATA_UPDATE_INTERVAL)
                            } catch (e: InterruptedException) {
                                Log.d(TAG, "Data generation thread interrupted")
                                break
                            } catch (e: Exception) {
                                Log.e(TAG, "Error in data generation thread: ${e.message}")
                                e.printStackTrace()
                            }
                        }
                        Log.d(TAG, "Data generation thread finished")
                    } catch (e: Exception) {
                        Log.e(TAG, "Critical error in data generation thread: ${e.message}")
                        e.printStackTrace()
                    }
                }.apply {
                    // Make this a daemon thread that won't prevent app shutdown
                    isDaemon = true
                    name = "WebServerDataGenerationThread"
                    priority = Thread.MAX_PRIORITY
                    start()
                }
            }
            
            // Start the initial thread
            startDataThread()
            
            // Register with the watchdog
            ThreadWatchdog.registerThread("WebServerDataGenerationThread") {
                Log.w(TAG, "Data generation thread died, restarting...")
                startDataThread()
            }
            
            Log.i(TAG, "Started generating simulated data in dedicated thread")
            
        } catch (e: Exception) {
            Log.e(TAG, "Error starting data generation: ${e.message}")
            e.printStackTrace()
        }
    }
    
    /**
     * Stop generating simulated data
     */
    private fun stopDataGeneration() {
        try {
            // Set flag to stop the thread
            isGeneratingData = false
            
            // Unregister from watchdog
            ThreadWatchdog.unregisterThread("WebServerDataGenerationThread")
            
            // Interrupt the thread if it's running
            dataGenerationThread?.interrupt()
            dataGenerationThread = null
            
            Log.i(TAG, "Stopped generating simulated data")
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping data generation: ${e.message}")
            e.printStackTrace()
        }
    }
    
    /**
     * Generate simulated Racebox data
     */
    private fun generateSimulatedData(): RaceboxData {
        return RaceboxData(
            speed = 80f + (Math.random() * 20).toFloat(),
            gForceX = (-1f + (Math.random() * 2).toFloat()),
            gForceY = (-1f + (Math.random() * 2).toFloat()),
            gForceZ = (0.8f + (Math.random() * 0.4).toFloat()),
            timestamp = System.currentTimeMillis()
        )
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
        
        return "localhost"
    }
    
    /**
     * Create the notification channel
     */
    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val name = "Web Server Service"
            val descriptionText = "Web server for Racebox data"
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
            
            val ipAddress = getDeviceIpAddress()
            val serverUrl = "http://$ipAddress:$serverPort or http://localhost:$serverPort"
            
            return NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("Racebox Web Server")
                .setContentText("Server URL: $serverUrl")
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentIntent(pendingIntent)
                .build()
        } catch (e: Exception) {
            Log.e(TAG, "Error creating notification: ${e.message}")
            e.printStackTrace()
            
            // Return a basic notification as fallback
            return NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("Racebox Web Server")
                .setContentText("Server Running")
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .build()
        }
    }
    
    /**
     * Binder class for client communication
     */
    inner class LocalBinder : Binder() {
        fun getService(): WebServerService = this@WebServerService
    }
}
