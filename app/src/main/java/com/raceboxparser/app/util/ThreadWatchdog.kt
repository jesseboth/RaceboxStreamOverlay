package com.raceboxparser.app.util

import android.util.Log
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Watchdog utility to monitor and restart threads that stop generating data
 */
object ThreadWatchdog {
    private const val TAG = "ThreadWatchdog"
    
    // Map of thread name to last update timestamp
    private val lastUpdateTimes = ConcurrentHashMap<String, AtomicLong>()
    
    // Watchdog thread
    private var watchdogThread: Thread? = null
    
    // Flag to control the watchdog thread
    private var isRunning = false
    
    /**
     * Start the watchdog monitor
     */
    @Synchronized
    fun start() {
        if (isRunning) {
            Log.d(TAG, "Watchdog already running")
            return
        }
        
        Log.i(TAG, "Starting thread watchdog")
        isRunning = true
        
        watchdogThread = Thread {
            Log.d(TAG, "Watchdog thread started")
            try {
                while (isRunning) {
                    try {
                        checkThreads()
                        Thread.sleep(5000) // Check every 5 seconds
                    } catch (e: InterruptedException) {
                        Log.d(TAG, "Watchdog thread interrupted")
                        break
                    } catch (e: Exception) {
                        Log.e(TAG, "Error in watchdog thread: ${e.message}")
                        e.printStackTrace()
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Critical error in watchdog thread: ${e.message}")
                e.printStackTrace()
            } finally {
                Log.d(TAG, "Watchdog thread stopped")
            }
        }.apply {
            isDaemon = true
            name = "ThreadWatchdog"
            priority = Thread.MAX_PRIORITY
            start()
        }
    }
    
    /**
     * Stop the watchdog monitor
     */
    @Synchronized
    fun stop() {
        if (!isRunning) {
            return
        }
        
        Log.i(TAG, "Stopping thread watchdog")
        isRunning = false
        
        try {
            watchdogThread?.interrupt()
            watchdogThread = null
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping watchdog thread: ${e.message}")
            e.printStackTrace()
        }
        
        lastUpdateTimes.clear()
    }
    
    /**
     * Register a thread for monitoring
     * @param threadName The name of the thread to monitor
     * @param restartAction The action to run if the thread stops updating
     */
    fun registerThread(threadName: String, restartAction: () -> Unit) {
        Log.i(TAG, "Registering thread for monitoring: $threadName")
        lastUpdateTimes[threadName] = AtomicLong(System.currentTimeMillis())
        
        // Store the restart action
        restartActions[threadName] = restartAction
        
        // Start the watchdog if it's not already running
        if (!isRunning) {
            start()
        }
    }
    
    /**
     * Unregister a thread from monitoring
     * @param threadName The name of the thread to unregister
     */
    fun unregisterThread(threadName: String) {
        Log.i(TAG, "Unregistering thread from monitoring: $threadName")
        lastUpdateTimes.remove(threadName)
        restartActions.remove(threadName)
        
        // Stop the watchdog if there are no more threads to monitor
        if (lastUpdateTimes.isEmpty()) {
            stop()
        }
    }
    
    /**
     * Update the timestamp for a thread to indicate it's still running
     * @param threadName The name of the thread
     */
    fun updateThreadTimestamp(threadName: String) {
        lastUpdateTimes[threadName]?.set(System.currentTimeMillis())
    }
    
    // Map of thread name to restart action
    private val restartActions = ConcurrentHashMap<String, () -> Unit>()
    
    /**
     * Check all registered threads and restart any that have stopped updating
     */
    private fun checkThreads() {
        val now = System.currentTimeMillis()
        val deadThreads = mutableListOf<String>()
        
        // Check each thread
        lastUpdateTimes.forEach { (threadName, lastUpdate) ->
            val elapsed = now - lastUpdate.get()
            
            // If more than 10 seconds since last update, consider the thread dead
            if (elapsed > 10000) {
                Log.w(TAG, "Thread $threadName has not updated in ${elapsed}ms, restarting")
                deadThreads.add(threadName)
                
                // Run the restart action
                try {
                    restartActions[threadName]?.invoke()
                    
                    // Reset the timestamp
                    lastUpdate.set(now)
                    
                    Log.i(TAG, "Restarted thread $threadName")
                } catch (e: Exception) {
                    Log.e(TAG, "Error restarting thread $threadName: ${e.message}")
                    e.printStackTrace()
                }
            }
        }
    }
}
