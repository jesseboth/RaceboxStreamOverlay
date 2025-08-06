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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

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
    private lateinit var bluetoothManager: BluetoothManager
    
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
        
        // Initialize Bluetooth manager
        bluetoothManager = BluetoothManager(this)
        
        // Collect connection status
        serviceScope.launch {
            bluetoothManager.connectionStatus.collectLatest { status ->
                _serviceStatus.value = _serviceStatus.value.copy(
                    connectionStatus = status,
                    errorMessage = if (status == ConnectionStatus.ERROR) "Connection error" else null
                )
                
                // Update notification
                updateNotification()
            }
        }
        
        // Collect Racebox data
        serviceScope.launch {
            bluetoothManager.raceboxData.collectLatest { data ->
                _raceboxData.value = data
            }
        }
    }
    
    /**
     * Called when the service is started
     */
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.d(TAG, "Service started")
        
        // Create notification channel
        createNotificationChannel()
        
        // Start as a foreground service with notification
        startForeground(NOTIFICATION_ID, createNotification())
        
        // Start HTTP server
        startHttpServer()
        
        // Update service status
        _serviceStatus.value = _serviceStatus.value.copy(
            isRunning = true,
            serverPort = serverPort
        )
        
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
        
        // Stop HTTP server
        stopHttpServer()
        
        // Close Bluetooth connection
        bluetoothManager.closeConnection()
        
        // Cancel coroutines
        serviceJob.cancel()
        
        // Update service status
        _serviceStatus.value = _serviceStatus.value.copy(
            isRunning = false
        )
    }
    
    /**
     * Connect to a Bluetooth device
     */
    fun connectToDevice(address: String) {
        serviceScope.launch {
            bluetoothManager.connectToDevice(address)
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
            httpServer = HttpServer(serverPort, _raceboxData)
            httpServer?.start()
            
            Log.i(TAG, "HTTP server started on port $serverPort")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start HTTP server: ${e.message}")
            _serviceStatus.value = _serviceStatus.value.copy(
                errorMessage = "Failed to start server: ${e.message}"
            )
        }
    }
    
    /**
     * Stop the HTTP server
     */
    private fun stopHttpServer() {
        httpServer?.stop()
        httpServer = null
        Log.i(TAG, "HTTP server stopped")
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
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        
        val status = when (_serviceStatus.value.connectionStatus) {
            ConnectionStatus.CONNECTED -> "Connected"
            ConnectionStatus.CONNECTING -> "Connecting..."
            ConnectionStatus.DISCONNECTED -> "Disconnected"
            ConnectionStatus.ERROR -> "Error"
        }
        
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Racebox Parser")
            .setContentText("Status: $status")
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentIntent(pendingIntent)
            .build()
    }
    
    /**
     * Update the notification
     */
    private fun updateNotification() {
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(NOTIFICATION_ID, createNotification())
    }
    
    /**
     * Binder class for client communication
     */
    inner class LocalBinder : Binder() {
        fun getService(): RaceboxService = this@RaceboxService
    }
}
