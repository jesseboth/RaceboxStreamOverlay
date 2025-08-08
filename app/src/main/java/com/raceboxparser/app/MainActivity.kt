package com.raceboxparser.app

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.raceboxparser.app.model.ConnectionStatus
import com.raceboxparser.app.service.RaceboxService
import com.raceboxparser.app.service.WebServerService
import com.raceboxparser.app.ui.DeviceAdapter
import com.raceboxparser.app.util.AppConfig
import com.raceboxparser.app.util.PermissionHelper
import com.raceboxparser.app.util.ServiceHelper
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    
    // UI elements
    private lateinit var statusTextView: TextView
    private lateinit var serverUrlTextView: TextView
    private lateinit var speedTextView: TextView
    private lateinit var gforceXTextView: TextView
    private lateinit var gforceYTextView: TextView
    private lateinit var gforceZTextView: TextView
    private lateinit var scanButton: Button
    private lateinit var serviceButton: Button
    private lateinit var webServerButton: Button
    private lateinit var devicesRecyclerView: RecyclerView
    
    // Device adapter
    private lateinit var deviceAdapter: DeviceAdapter
    
    // Service connections
    private var raceboxService: RaceboxService? = null
    private var webServerService: WebServerService? = null
    private var raceboxServiceBound = false
    private var webServerServiceBound = false
    
    // Bluetooth adapter
    private val bluetoothAdapter: BluetoothAdapter? = BluetoothAdapter.getDefaultAdapter()
    
    // Permission request launcher
    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val allGranted = permissions.entries.all { it.value }
        if (allGranted) {
            scanForDevices()
        } else {
            Toast.makeText(this, R.string.permission_required, Toast.LENGTH_LONG).show()
        }
    }
    
    // Racebox service connection
    private val raceboxServiceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val binder = service as RaceboxService.LocalBinder
            raceboxService = binder.getService()
            raceboxServiceBound = true
            
            // Observe service status
            observeServiceStatus()
            
            // Observe Racebox data
            observeRaceboxData()
        }
        
        override fun onServiceDisconnected(name: ComponentName?) {
            raceboxService = null
            raceboxServiceBound = false
        }
    }
    
    // Web server service connection
    private val webServerServiceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val binder = service as WebServerService.LocalBinder
            webServerService = binder.getService()
            webServerServiceBound = true
            
            // Observe web server status
            observeWebServerStatus()
        }
        
        override fun onServiceDisconnected(name: ComponentName?) {
            webServerService = null
            webServerServiceBound = false
        }
    }
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        
        // Initialize UI elements
        initializeUI()
        
        // Set up device adapter
        setupDeviceAdapter()
        
        // Set up button click listeners
        setupClickListeners()
        
        // Add debug indicator if in debug mode
        if (AppConfig.isInDebugMode()) {
            addDebugModeIndicator()
        }
    }
    
    /**
     * Add a visual indicator when running in debug mode
     */
    private fun addDebugModeIndicator() {
        try {
            // Create a TextView for the debug badge
            val debugBadge = TextView(this).apply {
                text = if (AppConfig.AUTO_ENTER_DEMO_MODE) "DEMO MODE" else "DEBUG"
                setTextColor(ContextCompat.getColor(context, android.R.color.holo_red_light))
                setBackgroundColor(ContextCompat.getColor(context, android.R.color.black))
                setPadding(16, 4, 16, 4)
                textSize = 10f
                alpha = 0.7f
            }
            
            // Add the debug badge to the root layout
            val layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                // Position at top-right
                gravity = Gravity.TOP or Gravity.END
                topMargin = 24
                rightMargin = 24
            }
            
            (findViewById<View>(android.R.id.content) as ViewGroup).addView(debugBadge, layoutParams)
            
            Log.d("MainActivity", "Added debug mode indicator: ${if (AppConfig.AUTO_ENTER_DEMO_MODE) "DEMO MODE" else "DEBUG"}")
        } catch (e: Exception) {
            Log.e("MainActivity", "Error adding debug indicator: ${e.message}")
            e.printStackTrace()
        }
    }
    
    override fun onStart() {
        super.onStart()
        
        // Bind to the Racebox service
        Intent(this, RaceboxService::class.java).also { intent ->
            bindService(intent, raceboxServiceConnection, Context.BIND_AUTO_CREATE)
        }
        
        // Bind to the Web Server service
        Intent(this, WebServerService::class.java).also { intent ->
            bindService(intent, webServerServiceConnection, Context.BIND_AUTO_CREATE)
        }
    }
    
    override fun onStop() {
        super.onStop()
        
        // Unbind from the Racebox service
        if (raceboxServiceBound) {
            unbindService(raceboxServiceConnection)
            raceboxServiceBound = false
        }
        
        // Unbind from the Web Server service
        if (webServerServiceBound) {
            unbindService(webServerServiceConnection)
            webServerServiceBound = false
        }
    }
    
    /**
     * Initialize UI elements
     */
    private fun initializeUI() {
        statusTextView = findViewById(R.id.statusTextView)
        serverUrlTextView = findViewById(R.id.serverUrlTextView)
        speedTextView = findViewById(R.id.speedTextView)
        gforceXTextView = findViewById(R.id.gforceXTextView)
        gforceYTextView = findViewById(R.id.gforceYTextView)
        gforceZTextView = findViewById(R.id.gforceZTextView)
        scanButton = findViewById(R.id.scanButton)
        serviceButton = findViewById(R.id.serviceButton)
        webServerButton = findViewById(R.id.webServerButton)
        devicesRecyclerView = findViewById(R.id.devicesRecyclerView)
    }
    
    /**
     * Set up the device adapter
     */
    private fun setupDeviceAdapter() {
        deviceAdapter = DeviceAdapter { device ->
            // Connect to the selected device
            raceboxService?.connectToDevice(device.address)
        }
        
        devicesRecyclerView.apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = deviceAdapter
        }
    }
    
    /**
     * Set up button click listeners
     */
    private fun setupClickListeners() {
        try {
            // Scan button
            scanButton.setOnClickListener {
                try {
                    if (checkPermissions()) {
                        scanForDevices()
                    } else {
                        requestPermissions()
                    }
                } catch (e: Exception) {
                    Log.e("MainActivity", "Error in scan button click: ${e.message}")
                    e.printStackTrace()
                }
            }
            
            // Service button
            serviceButton.setOnClickListener {
                try {
                    val isRunning = try {
                        raceboxService?.serviceStatus?.value?.isRunning == true
                    } catch (e: Exception) {
                        Log.e("MainActivity", "Error checking service status: ${e.message}")
                        e.printStackTrace()
                        false
                    }
                    
                    if (isRunning) {
                        stopService()
                    } else {
                        startService()
                    }
                } catch (e: Exception) {
                    Log.e("MainActivity", "Error in service button click: ${e.message}")
                    e.printStackTrace()
                    Toast.makeText(
                        this,
                        "Error toggling service: ${e.message}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
            
            // Web Server button
            webServerButton.setOnClickListener {
                Log.d("MainActivity", "Web Server button clicked")
                try {
                    // Check if service is bound
                    if (!webServerServiceBound || webServerService == null) {
                        Log.w("MainActivity", "WebServerService not bound, starting service directly")
                        // Start the service directly without checking status
                        startWebServerService()
                        Toast.makeText(
                            this,
                            "Starting web server...",
                            Toast.LENGTH_SHORT
                        ).show()
                        return@setOnClickListener
                    }
                    
                    val isRunning = try {
                        val running = webServerService?.isRunning?.value == true
                        Log.d("MainActivity", "Web server is running: $running")
                        running
                    } catch (e: Exception) {
                        Log.e("MainActivity", "Error checking web server status: ${e.message}")
                        e.printStackTrace()
                        false
                    }
                    
                    if (isRunning) {
                        Log.d("MainActivity", "Stopping web server")
                        stopWebServerService()
                    } else {
                        Log.d("MainActivity", "Starting web server")
                        startWebServerService()
                    }
                } catch (e: Exception) {
                    Log.e("MainActivity", "Error in web server button click: ${e.message}")
                    e.printStackTrace()
                    Toast.makeText(
                        this,
                        "Error toggling web server: ${e.message}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        } catch (e: Exception) {
            Log.e("MainActivity", "Error setting up click listeners: ${e.message}")
            e.printStackTrace()
        }
    }
    
    /**
     * Observe service status
     */
    private fun observeServiceStatus() {
        lifecycleScope.launch {
            try {
                raceboxService?.serviceStatus?.collectLatest { status ->
                    try {
                        // Check if demo mode is active
                        val isDemoMode = try {
                            raceboxService?.bluetoothManager?.isDemoModeActive() == true
                        } catch (e: Exception) {
                            Log.e("MainActivity", "Error checking demo mode: ${e.message}")
                            e.printStackTrace()
                            false
                        }
                        
                        // Update status text
                        val statusText = when {
                            isDemoMode -> getString(R.string.status_demo_mode)
                            status.connectionStatus == ConnectionStatus.CONNECTED -> getString(R.string.status_connected)
                            status.connectionStatus == ConnectionStatus.CONNECTING -> getString(R.string.status_connecting)
                            status.connectionStatus == ConnectionStatus.DISCONNECTED -> getString(R.string.status_disconnected)
                            else -> getString(R.string.status_error, status.errorMessage ?: "Unknown error")
                        }
                        statusTextView.text = statusText
                        
                        // Update server URL
                        if (status.isRunning && status.errorMessage?.startsWith("Server URL:") == true) {
                            // Show the full server URL from the error message
                            serverUrlTextView.text = status.errorMessage
                        } else {
                            // Show the default server URL
                            serverUrlTextView.text = getString(R.string.server_url, status.serverPort)
                        }
                        
                        // Update service button
                        serviceButton.text = if (status.isRunning) {
                            getString(R.string.stop_service)
                        } else {
                            getString(R.string.start_service)
                        }
                        
                        // Show appropriate toast message based on connection status and configuration
                        if (status.isRunning) {
                            try {
                                if (isDemoMode) {
                                    // In demo mode
                                    Toast.makeText(
                                        this@MainActivity,
                                        "Running in demo mode - no device connected",
                                        Toast.LENGTH_LONG
                                    ).show()
                                } else if (!AppConfig.AUTO_ENTER_DEMO_MODE && 
                                          status.connectionStatus == ConnectionStatus.DISCONNECTED &&
                                          status.errorMessage?.contains("Warning") == true) {
                                    // Not in demo mode, no device connected, and demo mode disabled
                                    Toast.makeText(
                                        this@MainActivity,
                                        "Warning: No Racebox device connected. Data will not be available.",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            } catch (e: Exception) {
                                Log.e("MainActivity", "Error showing toast: ${e.message}")
                                e.printStackTrace()
                            }
                        }
                    } catch (e: Exception) {
                        Log.e("MainActivity", "Error processing service status: ${e.message}")
                        e.printStackTrace()
                    }
                }
            } catch (e: Exception) {
                Log.e("MainActivity", "Error collecting service status: ${e.message}")
                e.printStackTrace()
            }
        }
    }
    
    /**
     * Observe Racebox data
     */
    private fun observeRaceboxData() {
        lifecycleScope.launch {
            try {
                raceboxService?.raceboxData?.collectLatest { data ->
                    try {
                        // Update speed
                        speedTextView.text = getString(R.string.current_speed, data.speed)
                        
                        // Update G-force
                        gforceXTextView.text = getString(R.string.current_gforce_x, data.gForceX)
                        gforceYTextView.text = getString(R.string.current_gforce_y, data.gForceY)
                        gforceZTextView.text = getString(R.string.current_gforce_z, data.gForceZ)
                    } catch (e: Exception) {
                        Log.e("MainActivity", "Error updating UI with Racebox data: ${e.message}")
                        e.printStackTrace()
                    }
                }
            } catch (e: Exception) {
                Log.e("MainActivity", "Error collecting Racebox data: ${e.message}")
                e.printStackTrace()
            }
        }
    }
    
    /**
     * Scan for Bluetooth devices
     */
    private fun scanForDevices() {
        // Get paired devices
        val pairedDevices = bluetoothAdapter?.bondedDevices?.toList()
        
        if (pairedDevices.isNullOrEmpty()) {
            Toast.makeText(this, R.string.no_devices_found, Toast.LENGTH_SHORT).show()
            return
        }
        
        // Convert to device info objects
        val deviceInfoList = pairedDevices.map { device ->
            com.raceboxparser.app.model.BluetoothDeviceInfo(
                name = device.name ?: "Unknown Device",
                address = device.address
            )
        }
        
        // Update the adapter
        deviceAdapter.updateDevices(deviceInfoList)
    }
    
    /**
     * Start the service
     */
    private fun startService() {
        // Check if we need notification permission for foreground service
        if (ServiceHelper.isMissingForegroundServicePermission(this)) {
            Toast.makeText(
                this,
                "Notification permission is required to start the service",
                Toast.LENGTH_LONG
            ).show()
            requestPermissions()
            return
        }

        // Start the service using the helper
        ServiceHelper.startServiceSafely(
            context = this,
            serviceClass = RaceboxService::class.java,
            onStarted = {
                Log.i("MainActivity", "Service start requested")
                Toast.makeText(
                    this,
                    "Starting service...",
                    Toast.LENGTH_SHORT
                ).show()
            },
            onError = { e ->
                Log.e("MainActivity", "Error starting service: ${e.message}")
                e.printStackTrace()
                Toast.makeText(
                    this,
                    "Error starting service: ${e.message}",
                    Toast.LENGTH_LONG
                ).show()
            }
        )
    }
    
    /**
     * Stop the service
     */
    private fun stopService() {
        ServiceHelper.stopServiceSafely(
            context = this,
            serviceClass = RaceboxService::class.java,
            onStopped = {
                Log.i("MainActivity", "Service stop requested")
            },
            onError = { e ->
                Log.e("MainActivity", "Error stopping service: ${e.message}")
                e.printStackTrace()
            }
        )
    }
    
    /**
     * Check if we have the necessary permissions
     */
    private fun checkPermissions(): Boolean {
        val permissions = getRequiredPermissions()
        return permissions.all {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }
    }
    
    /**
     * Request the necessary permissions
     */
    private fun requestPermissions() {
        val permissions = getRequiredPermissions()
        requestPermissionLauncher.launch(permissions.toTypedArray())
    }
    
    /**
     * Get the required permissions based on Android version
     */
    private fun getRequiredPermissions(): List<String> {
        val permissions = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        
        // Add Bluetooth permissions for Android 12+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            permissions.add(Manifest.permission.BLUETOOTH_SCAN)
            permissions.add(Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            permissions.add(Manifest.permission.BLUETOOTH)
            permissions.add(Manifest.permission.BLUETOOTH_ADMIN)
        }
        
        // Add notification permission for Android 13+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        
        return permissions
    }
    
    /**
     * Observe web server status
     */
    private fun observeWebServerStatus() {
        lifecycleScope.launch {
            try {
                webServerService?.isRunning?.collectLatest { isRunning ->
                    try {
                        // Update web server button
                        webServerButton.text = if (isRunning) {
                            getString(R.string.stop_web_server)
                        } else {
                            getString(R.string.start_web_server)
                        }
                        
                        // Show toast message when web server is started
                        if (isRunning) {
                            try {
                                Toast.makeText(
                                    this@MainActivity,
                                    "Web server started - use http://localhost:8080 in your streaming app",
                                    Toast.LENGTH_LONG
                                ).show()
                            } catch (e: Exception) {
                                Log.e("MainActivity", "Error showing toast: ${e.message}")
                                e.printStackTrace()
                            }
                        }
                    } catch (e: Exception) {
                        Log.e("MainActivity", "Error processing web server status: ${e.message}")
                        e.printStackTrace()
                    }
                }
            } catch (e: Exception) {
                Log.e("MainActivity", "Error collecting web server status: ${e.message}")
                e.printStackTrace()
            }
        }
    }
    
    /**
     * Start the web server service
     */
    private fun startWebServerService() {
        // Check if we need notification permission for foreground service
        if (ServiceHelper.isMissingForegroundServicePermission(this)) {
            Toast.makeText(
                this,
                "Notification permission is required to start the web server",
                Toast.LENGTH_LONG
            ).show()
            requestPermissions()
            return
        }

        // Start the service using the helper
        ServiceHelper.startServiceSafely(
            context = this,
            serviceClass = WebServerService::class.java,
            onStarted = {
                Log.i("MainActivity", "Web server service start requested")
                Toast.makeText(
                    this,
                    "Starting web server...",
                    Toast.LENGTH_SHORT
                ).show()
            },
            onError = { e ->
                Log.e("MainActivity", "Error starting web server service: ${e.message}")
                e.printStackTrace()
                Toast.makeText(
                    this,
                    "Error starting web server: ${e.message}",
                    Toast.LENGTH_LONG
                ).show()
            }
        )
    }
    
    /**
     * Stop the web server service
     */
    private fun stopWebServerService() {
        ServiceHelper.stopServiceSafely(
            context = this,
            serviceClass = WebServerService::class.java,
            onStopped = {
                Log.i("MainActivity", "Web server service stop requested")
            },
            onError = { e ->
                Log.e("MainActivity", "Error stopping web server service: ${e.message}")
                e.printStackTrace()
            }
        )
    }
}
