package com.raceboxparser.app.util

import android.content.Context
import android.os.PowerManager
import android.util.Log

/**
 * Utility class to manage wake locks to prevent the device from going to sleep
 * and keep services running reliably
 */
object WakeLockManager {
    private const val TAG = "WakeLockManager"
    private const val WAKE_LOCK_TAG = "RaceboxStreamOverlay:DemoModeLock"
    
    // Store wake locks by name
    private val wakeLocks = mutableMapOf<String, PowerManager.WakeLock>()
    
    /**
     * Acquire a partial wake lock to keep the CPU running
     * @param context The application context
     * @param name A unique name for this wake lock
     * @return true if the wake lock was acquired successfully
     */
    fun acquireWakeLock(context: Context, name: String): Boolean {
        try {
            // If we already have this wake lock, release it first
            if (wakeLocks.containsKey(name)) {
                releaseWakeLock(name)
            }
            
            // Get the power manager
            val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
            
            // Create a new wake lock
            val wakeLock = powerManager.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "$WAKE_LOCK_TAG:$name"
            )
            
            // Acquire the wake lock indefinitely
            wakeLock.acquire(30*60*1000L) // 30 minutes max
            
            // Store the wake lock
            wakeLocks[name] = wakeLock
            
            Log.i(TAG, "Wake lock acquired: $name")
            return true
            
        } catch (e: Exception) {
            Log.e(TAG, "Error acquiring wake lock: ${e.message}")
            e.printStackTrace()
            return false
        }
    }
    
    /**
     * Release a wake lock by name
     * @param name The name of the wake lock to release
     */
    fun releaseWakeLock(name: String) {
        try {
            val wakeLock = wakeLocks[name]
            if (wakeLock != null && wakeLock.isHeld) {
                wakeLock.release()
                wakeLocks.remove(name)
                Log.i(TAG, "Wake lock released: $name")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error releasing wake lock: ${e.message}")
            e.printStackTrace()
        }
    }
    
    /**
     * Release all wake locks
     */
    fun releaseAllWakeLocks() {
        try {
            val lockNames = wakeLocks.keys.toList()
            for (name in lockNames) {
                releaseWakeLock(name)
            }
            Log.i(TAG, "All wake locks released")
        } catch (e: Exception) {
            Log.e(TAG, "Error releasing all wake locks: ${e.message}")
            e.printStackTrace()
        }
    }
    
    /**
     * Check if a wake lock is held
     * @param name The name of the wake lock to check
     * @return true if the wake lock is held
     */
    fun isWakeLockHeld(name: String): Boolean {
        return try {
            val wakeLock = wakeLocks[name]
            wakeLock != null && wakeLock.isHeld
        } catch (e: Exception) {
            Log.e(TAG, "Error checking wake lock: ${e.message}")
            e.printStackTrace()
            false
        }
    }
}
