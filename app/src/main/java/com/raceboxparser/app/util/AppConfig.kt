package com.raceboxparser.app.util

/**
 * Configuration class that controls app behavior
 */
object AppConfig {
    /**
     * When true, the app will automatically enter demo mode if no Racebox device is found.
     * When false, the app will show a warning message instead.
     * 
     * Set this to false for production releases.
     */
    const val AUTO_ENTER_DEMO_MODE = true
    
    /**
     * Shows additional debug information in the UI and logs
     */
    const val SHOW_DEBUG_INFO = true // Hardcoded to true for simplicity, could use BuildConfig.DEBUG if properly configured
    
    /**
     * Check if the app is running in any kind of debug mode
     * (either explicitly showing debug info or auto-entering demo mode)
     */
    fun isInDebugMode(): Boolean {
        return SHOW_DEBUG_INFO || AUTO_ENTER_DEMO_MODE
    }
}
