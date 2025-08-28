package com.betterindustries.universalio

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import com.topwise.cloudpos.aidl.smallscreen.AidlSmallScreen
import com.topwise.cloudpos.aidl.smallscreen.SmallScreenTextSize
import com.topwise.cloudpos.aidl.smallscreen.SmallScreenDisplayMode
import com.topwise.cloudpos.aidl.smallscreen.BitmapAlign
import com.topwise.cloudpos.aidl.smallscreen.SmallScreenUtil

/**
 * MiniScreen class handles all small screen operations
 * Extracted from AllClasses for better code organization
 */
class MiniScreen {
    
    // Small screen service and properties
    private var smallScreen: AidlSmallScreen? = null
    private var mSmallScreenSize: IntArray? = null
    private var supportsSmallScreen = false
    
    // Clock display properties
    private val clockHandler = Handler(Looper.getMainLooper())
    private var isClockRunning = false
    
    /**
     * Initialize small screen service
     */
    fun initializeSmallScreen() {
        try {
            logi("Initializing small screen service...")
            
            smallScreen = getSmallScreenServiceInternal()
            
            if (smallScreen != null) {
                logi("Small screen service initialized successfully")
                supportsSmallScreen = true
                
                // Get screen size for future use
                try {
                    mSmallScreenSize = smallScreen!!.getSmallScreenSize()
                    logi("Small screen size: ${mSmallScreenSize?.contentToString()}")
                } catch (e: Exception) {
                    logerror("Error getting small screen size: ${e.message}")
                }
            } else {
                logerror("Failed to get small screen service")
                supportsSmallScreen = false
            }
        } catch (e: Exception) {
            logerror("Error initializing small screen: ${e.message}")
            supportsSmallScreen = false
        }
    }
    
    /**
     * Get small screen service using DeviceServiceManager
     */
    private fun getSmallScreenServiceInternal(): AidlSmallScreen? {
        return try {
            logi("Using EXACT working DeviceServiceManager from SDK sample")
            
            // Use the WORKING DeviceServiceManager class we just created
            val deviceServiceManager = DeviceServiceManager.getInstance()
            
            // Bind the service first (required for older Android versions)
            deviceServiceManager.bindDeviceService(UniversalioApplication.getContext())
            
            // Small delay to ensure binding completes
            try {
                Thread.sleep(100)
            } catch (e: InterruptedException) {
                // Ignore
            }
            
            // Get small screen service using the working method
            val service = deviceServiceManager.getSmallScreen()
            
            if (service != null) {
                logi("Successfully obtained small screen service via DeviceServiceManager")
                service
            } else {
                logerror("DeviceServiceManager returned null for small screen service")
                
                // Try direct method as fallback
                getSmallScreenServiceDirect()
            }
        } catch (e: Exception) {
            logerror("Error getting small screen service via DeviceServiceManager: ${e.message}")
            
            // Try direct method as fallback
            getSmallScreenServiceDirect()
        }
    }
    
    /**
     * Direct small screen service binding as fallback
     */
    private fun getSmallScreenServiceDirect(): AidlSmallScreen? {
        return try {
            logi("Attempting direct small screen service binding")
            
            val context = UniversalioApplication.getContext()
            val intent = android.content.Intent()
            intent.component = android.content.ComponentName(
                "com.topwise.cloudpos.service",
                "com.topwise.cloudpos.service.CloudposService"
            )
            
            // Check if service exists
            val resolveInfo = context.packageManager.resolveService(intent, 0)
            if (resolveInfo == null) {
                logerror("CloudposService not found on this device")
                return null
            }
            
            logi("CloudposService found, attempting to bind...")
            
            // This is a simplified approach - in practice you'd need proper service binding
            // For now, return null and rely on DeviceServiceManager
            null
        } catch (e: Exception) {
            logerror("Error in direct small screen service binding: ${e.message}")
            null
        }
    }
    
    /**
     * Check if device has mini screen capability
     */
    fun isThereAMiniScreen(): Boolean {
        return try {
            val intent = android.content.Intent()
            intent.component = android.content.ComponentName(
                "com.topwise.cloudpos.service",
                "com.topwise.cloudpos.service.CloudposService"
            )
            
            val context = UniversalioApplication.getContext()
            val resolveInfo = context.packageManager.resolveService(intent, 0)
            val hasService = resolveInfo != null
            
            logi("Mini screen service availability: $hasService")
            hasService
        } catch (e: Exception) {
            logerror("Error checking mini screen availability: ${e.message}")
            false
        }
    }
    
    /**
     * Display QR code on mini screen
     */
    fun displayQROnMiniScreen(qrBitmap: Bitmap): Boolean {
        if (!supportsSmallScreen) {
            logi("Device does not support small screen, skipping QR display")
            return false
        }
        
        // Initialize if not done yet
        if (smallScreen == null) {
            initializeSmallScreen()
        }
        
        if (smallScreen == null) {
            logerror("Small screen service not available")
            return false
        }
        
        return try {
            logi("Attempting to display QR on mini screen")
            
            // Stop clock display like in SDK sample
            stopClockDisplay()
            
            // Get screen size if not available
            if (mSmallScreenSize == null) {
                try {
                    mSmallScreenSize = smallScreen!!.getSmallScreenSize()
                } catch (e: Exception) {
                    logerror("Error getting screen size: ${e.message}")
                }
            }
            
            // First rotate the QR bitmap to match final orientation
            // val rotatedQR = rotateQR(qrBitmap)
            val rotatedQR = qrBitmap

            // val qrWithMargins = addWhiteMarginsToQR(rotatedQR, 0.15f)
            val qrWithMargins = qrBitmap

            // Process bitmap using SmallScreenUtil like in SDK sample
            val processedBitmap = if (mSmallScreenSize != null && mSmallScreenSize!!.size >= 2) {
                val screenWidth = mSmallScreenSize!![0]
                val screenHeight = (mSmallScreenSize!![1] * 0.8).toInt()
                logi("Processing QR bitmap for screen size: ${screenWidth}x${screenHeight}")
                
                // Ensure QR remains square by using the smaller dimension
                // val targetSize = Math.min(screenWidth, screenHeight)
                // Use SmallScreenUtil like in SDK sample - use actual screen dimensions
                var bitmap = SmallScreenUtil.convertBitmapToStandardFormat(
                    qrWithMargins, screenWidth, screenHeight
                )
            //    bitmap = rotateQR(bitmap)
                bitmap
            } else {
                //logi("Using original QR bitmap - no screen size available")
                qrBitmap
            }
            
            try {
                val result = smallScreen!!.displayBitmap(
                    processedBitmap,
                    BitmapAlign.BITMAP_ALIGN_CENTER
                )
                logi("Display QR result: $result")
                return result == 0 // 0 means success according to SDK
            } catch (e: Exception) {
                logerror("Error calling displayBitmap: ${e.message}")
                return false
            }
        } catch (e: Exception) {
            logerror("Error displaying QR code: ${e.message}")
            false
        }
    }
    
    /**
     * Display text on mini screen
     */
    fun displayTextOnMiniScreen(
        text: String,
        textSize: SmallScreenTextSize = SmallScreenTextSize.TEXT_SIZE_NORMAL,
        displayMode: SmallScreenDisplayMode = SmallScreenDisplayMode.TEXT_DISPLAY_MODE_UP_CENTER
    ): Boolean {
        if (!supportsSmallScreen) {
            logi("Device does not support small screen, skipping text display")
            return false
        }
        
        // Initialize if not done yet
        if (smallScreen == null) {
            initializeSmallScreen()
        }
        
        if (smallScreen == null) {
            logerror("Small screen service not available")
            return false
        }
        
        return try {
            logi("Attempting to display text on mini screen: $text")
            
            // Stop clock display like in SDK sample
            stopClockDisplay()
            
            try {
                val result = smallScreen!!.displayText(text, textSize, displayMode)
                logi("Display text result: $result")
                return result == 0 // 0 means success according to SDK
            } catch (e: Exception) {
                logerror("Error calling displayText: ${e.message}")
                return false
            }
        } catch (e: Exception) {
            logerror("Error displaying text on mini screen: ${e.message}")
            false
        }
    }
    
    /**
     * Clear mini screen
     */
    fun clearMiniScreen(): Boolean {
        if (!supportsSmallScreen) {
            return true
        }
        
        // Initialize if not done yet
        if (smallScreen == null) {
            initializeSmallScreen()
        }
        
        if (smallScreen == null) {
            logerror("Small screen service not available")
            return false
        }
        
        return try {
            logi("Attempting to clear mini screen")
            
            // Stop any ongoing displays
            stopClockDisplay()
            
            try {
                val result = smallScreen!!.displayText(
                    "", 
                    SmallScreenTextSize.TEXT_SIZE_NORMAL,
                    SmallScreenDisplayMode.TEXT_DISPLAY_MODE_UP_NORMAL
                )
                logi("Clear screen result: $result")
                
                // Start clock display like in SDK sample after clearing
                startClockDisplay()
                
                return result == 0
            } catch (e: Exception) {
                logerror("Error calling displayText to clear: ${e.message}")
                return false
            }
        } catch (e: Exception) {
            logerror("Error in clearMiniScreen: ${e.message}")
            false
        }
    }
    
    /**
     * Bind small screen service (compatibility method)
     */
    fun bindSmallScreenService() {
        // This method is kept for compatibility but now calls initializeSmallScreen
        initializeSmallScreen()
    }
    
    /**
     * Unbind small screen service
     */
    fun unbindSmallScreenService() {
        try {
            stopClockDisplay()
            smallScreen = null
            mSmallScreenSize = null
            logi("Small screen service unbound")
        } catch (e: Exception) {
            logerror("Error unbinding small screen service: ${e.message}")
        }
    }
    
    /**
     * Stop clock display
     */
    private fun stopClockDisplay() {
        isClockRunning = false
        clockHandler.removeCallbacksAndMessages(null)
    }
    
    /**
     * Start clock display
     */
    private fun startClockDisplay() {
        if (!supportsSmallScreen || smallScreen == null) return
        
        isClockRunning = true
        clockHandler.post(object : Runnable {
            override fun run() {
                if (isClockRunning && smallScreen != null) {
                    try {
                        // Display current time like in SDK sample
                        val timeText = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date())
                        smallScreen!!.displayText(
                            timeText,
                            SmallScreenTextSize.TEXT_SIZE_LARGE,
                            SmallScreenDisplayMode.TEXT_DISPLAY_MODE_UP_CENTER
                        )
                        clockHandler.postDelayed(this, 1000) // Update every second
                    } catch (e: Exception) {
                        logerror("Error in clock display: ${e.message}")
                    }
                }
            }
        })
    }
    
    /**
     * Rotate QR bitmap to match display orientation
     */
    private fun rotateQR(bitmap: Bitmap): Bitmap {
        // return SmallScreenUtil.getRotateBitmap(bitmap)
        return bitmap
    }
    
    /**
     * Add white margins around QR code to prevent stretching
     */
    // private fun addWhiteMarginsToQR(qrBitmap: Bitmap, marginPercent: Float): Bitmap {
    //     val originalWidth = qrBitmap.width
    //     val originalHeight = qrBitmap.height
        
    //     // Calculate margin size - ONLY left and right margins
    //     val marginWidth = (originalWidth * marginPercent).toInt()
        
    //     // Create new bitmap with ONLY left and right margins
    //     val newWidth = originalWidth + (marginWidth * 2)
    //     val newHeight = originalHeight // Keep exact original height
        
    //     val bitmapWithMargins = Bitmap.createBitmap(newWidth, newHeight, Bitmap.Config.ARGB_8888)
    //     val canvas = Canvas(bitmapWithMargins)
        
    //     // Fill with white background
    //     val paint = Paint()
    //     paint.color = Color.WHITE
    //     canvas.drawRect(0f, 0f, newWidth.toFloat(), newHeight.toFloat(), paint)
        
    //     // Draw original QR in center horizontally, at exact top (y=0)
    //     canvas.drawBitmap(qrBitmap, marginWidth.toFloat(), 0f, null)
        
    //     logi("Added white side margins to QR: ${originalWidth}x${originalHeight} -> ${newWidth}x${newHeight}")
    //     return bitmapWithMargins
    // }
    
    // Utility logging functions
    private fun logi(message: String) {
        android.util.Log.i("MiniScreen", message)
    }
    
    private fun logerror(message: String) {
        android.util.Log.e("MiniScreen", message)
    }
}
