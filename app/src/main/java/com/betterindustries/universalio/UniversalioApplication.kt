package com.betterindustries.universalio

import android.app.Application
import android.content.Context
import android.util.Log

class UniversalioApplication : Application() {
    companion object {
        private lateinit var context: Context
        fun getContext(): Context {
            return context
        }
    }

    override fun onCreate() {
        super.onCreate()
        context = this
        Log.i("UniversalioApplication", "onCreate: binding device service")
        
        // CRITICAL: Add delay like EmvDemo pattern to ensure proper initialization
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            val bindResult = DeviceServiceManager.getInstance().bindDeviceService(this)
            Log.i("UniversalioApplication", "Device service bind result: $bindResult")
            
            // Additional delay to ensure service is fully connected
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                Log.i("UniversalioApplication", "Service should be ready now")
            }, 2000)
        }, 1000)
    }

    override fun onTerminate() {
        super.onTerminate()
        DeviceServiceManager.getInstance().unBindDeviceService()
    }
}
