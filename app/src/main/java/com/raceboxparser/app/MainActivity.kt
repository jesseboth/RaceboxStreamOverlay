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
import android.widget.Button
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
import com.raceboxparser.app.ui.DeviceAdapter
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
    private lateinit var devicesRecyclerView: RecyclerView
    
    // Device adapter
    private lateinit var deviceAdapter: DeviceAdapter
    
    // Service connection
    private var raceboxService: RaceboxService? = null
    private var bound = false
    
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
    
    // Service connection
    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val binder = service as RaceboxService.LocalBinder
            raceboxService = binder.getService()
            bound = true
            
            // Observe service status
            observeServiceStatus()
            
            // Observe Racebox data
            observeRaceboxData()
        }
        
        override fun onServiceDisconnected(name: ComponentName?) {
            raceboxService = null
            bound = false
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
    }
    
    override fun onStart() {
        super.onStart()
        
        // Bind to the service
        Intent(this, RaceboxService::class.java).also { intent ->
            bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
        }
    }
    
    override fun onStop() {
        super.onStop()
        
        // Unbind from the service
        if (bound) {
            unbindService(serviceConnection)
            bound = false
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
        // Scan button
        scanButton.setOnClickListener {
            if (checkPermissions()) {
                scanForDevices()
            } else {
                requestPermissions()
            }
        }
        
        // Service button
        serviceButton.setOnClickListener {
            if (raceboxService?.serviceStatus?.value?.isRunning == true) {
                stopService()
            } else {
                startService()
            }
        }
    }
    
    /**
     * Observe service status
     */
    private fun observeServiceStatus() {
        lifecycleScope.launch {
            raceboxService?.serviceStatus?.collectLatest { status ->
                // Update status text
                val statusText = when (status.connectionStatus) {
                    ConnectionStatus.CONNECTED -> getString(R.string.status_connected)
                    ConnectionStatus.CONNECTING -> getString(R.string.status_connecting)
                    ConnectionStatus.DISCONNECTED -> getString(R.string.status_disconnected)
                    ConnectionStatus.ERROR -> getString(R.string.status_error, status.errorMessage ?: "Unknown error")
                }
                statusTextView.text = statusText
                
                // Update server URL
                serverUrlTextView.text = getString(R.string.server_url, status.serverPort)
                
                // Update service button
                serviceButton.text = if (status.isRunning) {
                    getString(R.string.stop_service)
                } else {
                    getString(R.string.start_service)
                }
            }
        }
    }
    
    /**
     * Observe Racebox data
     */
    private fun observeRaceboxData() {
        lifecycleScope.launch {
            raceboxService?.raceboxData?.collectLatest { data ->
                // Update speed
                speedTextView.text = getString(R.string.current_speed, data.speed)
                
                // Update G-force
                gforceXTextView.text = getString(R.string.current_gforce_x, data.gForceX)
                gforceYTextView.text = getString(R.string.current_gforce_y, data.gForceY)
                gforceZTextView.text = getString(R.string.current_gforce_z, data.gForceZ)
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
        val intent = Intent(this, RaceboxService::class.java)
        ContextCompat.startForegroundService(this, intent)
    }
    
    /**
     * Stop the service
     */
    private fun stopService() {
        val intent = Intent(this, RaceboxService::class.java)
        stopService(intent)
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
        
        return permissions
    }
}
