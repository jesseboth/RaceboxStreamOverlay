package com.raceboxparser.app.util

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

/**
 * Helper class for permission management
 */
object PermissionHelper {
    
    /**
     * Check if we have a specific permission
     */
    fun hasPermission(context: Context, permission: String): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            permission
        ) == PackageManager.PERMISSION_GRANTED
    }
    
    /**
     * Check if we have all required permissions for Bluetooth and foreground services
     */
    fun hasAllRequiredPermissions(context: Context): Boolean {
        val permissions = getRequiredPermissions()
        return permissions.all { permission ->
            hasPermission(context, permission)
        }
    }
    
    /**
     * Get all required permissions based on Android version
     */
    fun getRequiredPermissions(): List<String> {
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
     * Request permissions from the user
     */
    fun requestPermissions(activity: Activity, requestCode: Int) {
        val permissions = getRequiredPermissions().toTypedArray()
        ActivityCompat.requestPermissions(activity, permissions, requestCode)
    }
    
    /**
     * Handle the result of a permission request
     */
    fun handlePermissionResult(
        context: Context,
        permissions: Array<String>,
        grantResults: IntArray,
        onAllGranted: () -> Unit
    ) {
        val allGranted = grantResults.all { it == PackageManager.PERMISSION_GRANTED }
        
        if (allGranted) {
            onAllGranted()
        } else {
            // Check if we should show rationale for any permissions
            val shouldShowRationale = permissions.any { permission ->
                ActivityCompat.shouldShowRequestPermissionRationale(
                    context as Activity,
                    permission
                )
            }
            
            if (shouldShowRationale) {
                Toast.makeText(
                    context,
                    "Permissions are required for the app to work properly",
                    Toast.LENGTH_LONG
                ).show()
            } else {
                // User denied and checked "Don't ask again", offer to go to settings
                Toast.makeText(
                    context,
                    "Please enable required permissions in app settings",
                    Toast.LENGTH_LONG
                ).show()
                
                // Open app settings
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                val uri = Uri.fromParts("package", context.packageName, null)
                intent.data = uri
                context.startActivity(intent)
            }
        }
    }
    
    /**
     * Start app settings to allow user to enable permissions
     */
    fun openAppSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
        val uri = Uri.fromParts("package", context.packageName, null)
        intent.data = uri
        context.startActivity(intent)
    }
}
