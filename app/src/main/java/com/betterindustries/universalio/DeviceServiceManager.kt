package com.betterindustries.universalio

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.RemoteException
import android.util.Log
import com.topwise.cloudpos.aidl.AidlDeviceService
import com.topwise.cloudpos.aidl.smallscreen.AidlSmallScreen
import java.lang.reflect.Method

/**
 * EXACT copy of working DeviceServiceManager from SDK sample
 * This is the CRITICAL class that makes small screen work!
 */
class DeviceServiceManager private constructor() {
    
    companion object {
        private const val TAG = "DeviceServiceManager"
        private const val DEVICE_SERVICE_PACKAGE_NAME = "com.android.topwise.topusdkservice"
        private const val DEVICE_SERVICE_CLASS_NAME = "com.android.topwise.topusdkservice.service.DeviceService"
        private const val ACTION_DEVICE_SERVICE = "topwise_cloudpos_device_service"
        
        @Volatile
        private var instance: DeviceServiceManager? = null
        
        fun getInstance(): DeviceServiceManager {
            Log.d(TAG, "getInstance()")
            return instance ?: synchronized(this) {
                instance ?: DeviceServiceManager().also { instance = it }
            }
        }
    }
    
    private var mContext: Context? = null
    private var mDeviceService: AidlDeviceService? = null
    
    fun bindDeviceService(context: Context): Boolean {
        Log.i(TAG, "bindDeviceService")
        // Always capture an application Context for later reflection use
        this.mContext = context.applicationContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            // On O+ the SDK sample retrieves services via ServiceManager directly.
            // Try to initialize mDeviceService here and report success.
            return try {
                // CRITICAL: Add delay before getting device service like EmvDemo
                Thread.sleep(500)
                val ok = getDeviceService()
                Log.i(TAG, "bindDeviceService (O+ path), mDeviceService initialized = $ok")
                if (ok) {
                    Log.i(TAG, "SUCCESS: Device service acquired via ServiceManager reflection")
                } else {
                    Log.e(TAG, "FAILED: Device service is null after ServiceManager reflection")
                }
                ok
            } catch (e: Exception) {
                Log.e(TAG, "bindDeviceService O+ init failed: ${e.message}")
                e.printStackTrace()
                false
            }
        }
        
        val intent = Intent().apply {
            action = ACTION_DEVICE_SERVICE
            setClassName(DEVICE_SERVICE_PACKAGE_NAME, DEVICE_SERVICE_CLASS_NAME)
        }
        
        return try {
            val bindResult = mContext!!.bindService(intent, mConnection, Context.BIND_AUTO_CREATE)
            Log.i(TAG, "bindResult = $bindResult")
            bindResult
        } catch (e: Exception) {
            Log.e(TAG, "bindDeviceService failed: ${e.message}")
            e.printStackTrace()
            false
        }
    }
    
    fun unBindDeviceService() {
        Log.i(TAG, "unBindDeviceService")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            return
        }
        try {
            mContext?.unbindService(mConnection)
        } catch (e: Exception) {
            Log.i(TAG, "unbind DeviceService service failed : $e")
        }
    }
    
    private val mConnection = object : ServiceConnection {
        override fun onServiceConnected(componentName: ComponentName?, service: IBinder?) {
            mDeviceService = AidlDeviceService.Stub.asInterface(service)
            Log.d(TAG, "gz mDeviceService$mDeviceService")
            Log.i(TAG, "onServiceConnected  :  $mDeviceService")
        }
        
        override fun onServiceDisconnected(componentName: ComponentName?) {
            Log.i(TAG, "onServiceDisconnected  :  $mDeviceService")
            mDeviceService = null
        }
    }
    
    fun getDeviceService(): Boolean {
        if (mDeviceService == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val binder = getService(ACTION_DEVICE_SERVICE)
            if (binder != null) {
                mDeviceService = AidlDeviceService.Stub.asInterface(binder)
                Log.i(TAG, "SUCCESS: AidlDeviceService created from binder")
            } else {
                Log.e(TAG, "FAILED: Cannot create AidlDeviceService - binder is null")
            }
        }
        val success = mDeviceService != null
        Log.d(TAG, "getDeviceService() returning $success")
        return success
    }
    
    private fun getService(serviceName: String): IBinder? {
        var binder: IBinder? = null
        try {
            // CRITICAL: Use EmvDemo's exact pattern - simpler and more reliable
            val cl = mContext?.classLoader ?: UniversalioApplication.getContext()?.classLoader
            val serviceManager = cl?.loadClass("android.os.ServiceManager")
            val paramTypes = arrayOf<Class<*>>(String::class.java)
            val get = serviceManager?.getMethod("getService", *paramTypes)
            val params = arrayOf<Any>(serviceName)
            binder = get?.invoke(serviceManager, *params) as? IBinder
            Log.d(TAG, "getService($serviceName) = $binder")
            
            if (binder != null) {
                Log.i(TAG, "SUCCESS: ServiceManager.getService() returned valid binder for $serviceName")
            } else {
                Log.e(TAG, "FAILED: ServiceManager.getService() returned null for $serviceName")
            }
        } catch (e: Exception) {
            Log.e(TAG, "getService failed: ${e.message}")
            e.printStackTrace()
        }
        return binder
    }
    
    /**
     * THE CRITICAL METHOD - EXACT copy from working SDK sample line 471-481
     * This is what makes small screen work!
     */
    fun getSmallScreen(): AidlSmallScreen? {
        return try {
            Log.d(TAG, "getSmallScreen() - ensuring device service is available")
            if (!getDeviceService()) {
                Log.e(TAG, "Cannot get small screen - device service unavailable")
                return null
            }
            
            Log.d(TAG, "Device service OK, calling getSmallScreenManager()")
            val smallScreenBinder = mDeviceService!!.getSmallScreenManager()
            if (smallScreenBinder != null) {
                val smallScreen = AidlSmallScreen.Stub.asInterface(smallScreenBinder)
                Log.i(TAG, "SUCCESS: Small screen service acquired: $smallScreen")
                smallScreen
            } else {
                Log.e(TAG, "FAILED: getSmallScreenManager() returned null binder")
                null
            }
        } catch (e: RemoteException) {
            Log.e(TAG, "getSmallScreen RemoteException: ${e.message}")
            e.printStackTrace()
            null
        } catch (e: Exception) {
            Log.e(TAG, "getSmallScreen Exception: ${e.message}")
            e.printStackTrace()
            null
        }
    }
}
