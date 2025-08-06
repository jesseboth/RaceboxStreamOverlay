package com.raceboxparser.app.model

/**
 * Data class representing a Bluetooth device
 */
data class BluetoothDeviceInfo(
    val name: String,
    val address: String
)

/**
 * Data class representing the current Racebox data
 */
data class RaceboxData(
    val speed: Float = 0f,         // Speed in km/h
    val gForceX: Float = 0f,       // Lateral G-force (left/right)
    val gForceY: Float = 0f,       // Longitudinal G-force (forward/backward)
    val gForceZ: Float = 0f,       // Vertical G-force (up/down)
    val timestamp: Long = System.currentTimeMillis()
)

/**
 * Data class representing the connection status
 */
enum class ConnectionStatus {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    ERROR
}

/**
 * Data class representing the service status
 */
data class ServiceStatus(
    val connectionStatus: ConnectionStatus = ConnectionStatus.DISCONNECTED,
    val errorMessage: String? = null,
    val serverPort: Int = 8080,
    val isRunning: Boolean = false
)
