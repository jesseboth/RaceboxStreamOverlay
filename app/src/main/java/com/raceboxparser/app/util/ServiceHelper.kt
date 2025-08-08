package com.raceboxparser.app.util

import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Helper class for managing services
 */
object ServiceHelper {
    private const val TAG = "ServiceHelper"
    
    /**
     * Start a foreground service safely (in a coroutine)
     * This prevents ANR issues when starting a service
     *
     * @param context The context to use
     * @param serviceClass The service class to start
     * @param onStarted Optional callback when the service is started
     * @param onError Optional callback when an error occurs
     */
    fun startServiceSafely(
        context: Context,
        serviceClass: Class<*>,
        onStarted: (() -> Unit)? = null,
        onError: ((Exception) -> Unit)? = null
    ) {
        CoroutineScope(Dispatchers.Main).launch {
            try {
                Log.d(TAG, "Starting service: ${serviceClass.simpleName}")
                
                // Create the intent
                val intent = Intent(context, serviceClass)
                
                // Start the service in the main thread (required for foreground services)
                ContextCompat.startForegroundService(context, intent)
                
                // Call the onStarted callback if provided
                onStarted?.invoke()
                
                Log.d(TAG, "Service started successfully: ${serviceClass.simpleName}")
            } catch (e: Exception) {
                Log.e(TAG, "Error starting service: ${e.message}")
                e.printStackTrace()
                
                // Call the onError callback if provided
                onError?.invoke(e)
            }
        }
    }
    
    /**
     * Stop a service safely (in a coroutine)
     *
     * @param context The context to use
     * @param serviceClass The service class to stop
     * @param onStopped Optional callback when the service is stopped
     * @param onError Optional callback when an error occurs
     */
    fun stopServiceSafely(
        context: Context,
        serviceClass: Class<*>,
        onStopped: (() -> Unit)? = null,
        onError: ((Exception) -> Unit)? = null
    ) {
        CoroutineScope(Dispatchers.Main).launch {
            try {
                Log.d(TAG, "Stopping service: ${serviceClass.simpleName}")
                
                // Create the intent
                val intent = Intent(context, serviceClass)
                
                // Stop the service
                context.stopService(intent)
                
                // Call the onStopped callback if provided
                onStopped?.invoke()
                
                Log.d(TAG, "Service stopped successfully: ${serviceClass.simpleName}")
            } catch (e: Exception) {
                Log.e(TAG, "Error stopping service: ${e.message}")
                e.printStackTrace()
                
                // Call the onError callback if provided
                onError?.invoke(e)
            }
        }
    }
    
    /**
     * Check if a required permission is missing for foreground services
     * This is relevant for Android 13+ (API 33+) which requires POST_NOTIFICATIONS permission
     *
     * @param context The context to use
     * @return True if a required permission is missing, false otherwise
     */
    fun isMissingForegroundServicePermission(context: Context): Boolean {
        // Android 13+ (API 33+) requires POST_NOTIFICATIONS permission for foreground services
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return !PermissionHelper.hasPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS
            )
        }
        
        return false
    }
}
