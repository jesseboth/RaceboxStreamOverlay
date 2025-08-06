package com.raceboxparser.app.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.raceboxparser.app.R
import com.raceboxparser.app.model.BluetoothDeviceInfo

/**
 * Adapter for displaying Bluetooth devices in a RecyclerView
 */
class DeviceAdapter(
    private val onDeviceClick: (BluetoothDeviceInfo) -> Unit
) : RecyclerView.Adapter<DeviceAdapter.DeviceViewHolder>() {
    
    private val devices = mutableListOf<BluetoothDeviceInfo>()
    
    /**
     * Update the list of devices
     */
    fun updateDevices(newDevices: List<BluetoothDeviceInfo>) {
        devices.clear()
        devices.addAll(newDevices)
        notifyDataSetChanged()
    }
    
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): DeviceViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_device, parent, false)
        return DeviceViewHolder(view, onDeviceClick)
    }
    
    override fun onBindViewHolder(holder: DeviceViewHolder, position: Int) {
        holder.bind(devices[position])
    }
    
    override fun getItemCount(): Int = devices.size
    
    /**
     * ViewHolder for device items
     */
    class DeviceViewHolder(
        itemView: View,
        private val onDeviceClick: (BluetoothDeviceInfo) -> Unit
    ) : RecyclerView.ViewHolder(itemView) {
        
        private val nameTextView: TextView = itemView.findViewById(R.id.deviceNameTextView)
        private val addressTextView: TextView = itemView.findViewById(R.id.deviceAddressTextView)
        
        fun bind(device: BluetoothDeviceInfo) {
            nameTextView.text = device.name
            addressTextView.text = device.address
            
            itemView.setOnClickListener {
                onDeviceClick(device)
            }
        }
    }
}
