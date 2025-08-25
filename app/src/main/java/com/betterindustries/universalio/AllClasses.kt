package com.betterindustries.universalio

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.RemoteException
import android.util.Base64
import android.util.Log
import android.widget.Toast
import androidx.annotation.RequiresPermission
import com.betterindustries.universalio.util.CodeUtil
//import com.ecorepg.sdk.RedPontisManager
import com.topwise.cloudpos.aidl.smallscreen.AidlSmallScreen
import com.topwise.cloudpos.aidl.smallscreen.BitmapAlign
//import com.topwise.cloudpos.aidl.smallscreen.ISmallScreenService
import com.topwise.cloudpos.aidl.smallscreen.SmallScreenDisplayMode
import com.topwise.cloudpos.aidl.smallscreen.SmallScreenTextSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URL
import java.net.URLDecoder
import java.util.UUID
import kotlin.math.roundToInt
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.app.AlertDialog
import android.view.ViewGroup
import android.widget.LinearLayout

inline fun <reified T> T.logi(message: String) = Log.i(T::class.java.simpleName, message)
inline fun <reified T> T.logerror(message: String) = Log.e(T::class.java.simpleName, message)

val CMD_LF: ByteArray = byteArrayOf(0x0A)
val CMD_FULL_CUT: ByteArray = byteArrayOf(0x1D, 0x56, 0x42, 0x00)

class AllClasses(private val context: Context
) {

    private var mBluetoothAdapter: BluetoothAdapter? = null
    private var mmDevice: BluetoothDevice? = null
    private var mmSocket: BluetoothSocket? = null
    private var mmOutputStream: java.io.OutputStream? = null
    private var mmInputStream: java.io.InputStream? = null
    private var stopWorker = false
    private lateinit var workerThread: Thread
    private var readBufferPosition = 0
    private val readBuffer = ByteArray(1024)
//    private val rpm = RedPontisManager()


    // ============================================
    // ** NEW FOR MINI SCREEN **
    // ============================================
    private var smallScreen: com.topwise.cloudpos.aidl.smallscreen.AidlSmallScreen? = null
    private var mSmallScreenSize: IntArray? = null
    private var supportsSmallScreen = false
    private var hasMiniScreen: Boolean? = null  // null = not checked yet, true/false = cached result
    
    // Handler for managing clock display like in SDK sample
    private val clockHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var isClockRunning = false


    // ============================================
    // ** NEW FOR MINI SCREEN **
    // ============================================
    private fun initializeSmallScreen() {
        try {
            logi("Initializing small screen service...")
            
            // Run comprehensive diagnostics first
            performDeviceDiagnostics()
            
            // Check if device supports small screen first
            supportsSmallScreen = checkSmallScreenSupport()
            if (!supportsSmallScreen) {
                logi("Device does not support small screen")
                return
            }
            
            smallScreen = getSmallScreenService()
            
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
    
    private fun getSmallScreenService(): com.topwise.cloudpos.aidl.smallscreen.AidlSmallScreen? {
        return try {
            logi("Using EXACT working DeviceServiceManager from SDK sample")
            
            // Use the WORKING DeviceServiceManager class we just created
            val deviceServiceManager = DeviceServiceManager.getInstance()
            
            // Bind the service first (required for older Android versions)
            val bindResult = deviceServiceManager.bindDeviceService(context)
            logi("Device service bind result: $bindResult")
            
            // Wait a moment for service to connect
            Thread.sleep(500)
            
            // Get small screen using the WORKING method - EXACT copy from SDK sample line 471-481
            val smallScreenService = deviceServiceManager.getSmallScreen()
            if (smallScreenService != null) {
                logi("SUCCESS: Small screen service obtained via working DeviceServiceManager!")
                
                // Test the service
                try {
                    val screenSize = smallScreenService.getSmallScreenSize()
                    logi("Small screen size: ${screenSize?.contentToString()}")
                } catch (testException: Exception) {
                    logerror("Small screen test failed: ${testException.message}")
                }
                
                return smallScreenService
            } else {
                logerror("FAILED: DeviceServiceManager.getSmallScreen() returned null")
                
                // Fallback to direct service binding
                return getSmallScreenServiceDirect()
            }
            
        } catch (e: Exception) {
            logerror("Working DeviceServiceManager failed: ${e.message}")
            
            // Final fallback: Direct service binding
            return getSmallScreenServiceDirect()
        }
    }
    
    private fun getDeviceServiceManager(): com.topwise.cloudpos.aidl.AidlDeviceService? {
        return try {
            logi("Getting device service manager using system service approach")
            
            // Use reflection to get system service (like working sample)
            val serviceManager = Class.forName("android.os.ServiceManager")
            val getServiceMethod = serviceManager.getMethod("getService", String::class.java)
            val binder = getServiceMethod.invoke(null, "topwise_cloudpos_device_service") as? android.os.IBinder
            
            if (binder != null) {
                logi("Got device service binder")
                val deviceService = com.topwise.cloudpos.aidl.AidlDeviceService.Stub.asInterface(binder)
                logi("Device service interface created: ${deviceService != null}")
                deviceService
            } else {
                logerror("Device service binder is null")
                null
            }
        } catch (e: Exception) {
            logerror("Failed to get device service manager: ${e.message}")
            null
        }
    }
    
    private fun getSmallScreenServiceDirect(): com.topwise.cloudpos.aidl.smallscreen.AidlSmallScreen? {
        return try {
            logi("Attempting direct small screen service binding")
            
            // Direct service binding approach
            val intent = android.content.Intent()
            intent.component = android.content.ComponentName(
                "com.topwise.cloudpos.smallscreen",
                "com.topwise.cloudpos.smallscreen.SmallScreenService"
            )
            
            val packageManager = context.packageManager
            val resolveInfo = packageManager.resolveService(intent, 0)
            if (resolveInfo == null) {
                logerror("Small screen service component not found on this device")
                return null
            }
            logi("Small screen service component found: ${resolveInfo.serviceInfo.name}")
            
            var service: com.topwise.cloudpos.aidl.smallscreen.AidlSmallScreen? = null
            val serviceConnection = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                    logi("Direct service connected: $name")
                    service = com.topwise.cloudpos.aidl.smallscreen.AidlSmallScreen.Stub.asInterface(binder)
                    logi("Direct service interface created: ${service != null}")
                }
                
                override fun onServiceDisconnected(name: ComponentName?) {
                    logi("Direct service disconnected: $name")
                    service = null
                }
            }
            
            val bindResult = context.bindService(intent, serviceConnection, android.content.Context.BIND_AUTO_CREATE)
            logi("Direct service bind result: $bindResult")
            
            if (bindResult) {
                // Wait for connection
                for (i in 1..20) {
                    Thread.sleep(100)
                    if (service != null) {
                        logi("Direct service obtained after ${i * 100}ms")
                        break
                    }
                }
                
                if (service != null) {
                    logi("Direct service binding successful")
                } else {
                    logerror("Direct service binding succeeded but service is still null after 2000ms")
                }
                
                return service
            } else {
                logerror("Failed to bind to small screen service directly")
                return null
            }
            
        } catch (e: Exception) {
            logerror("Direct service binding failed: ${e.message}")
            null
        }
    }

    /**
     * Performs comprehensive device diagnostics for small screen support
     */
    private fun performDeviceDiagnostics() {
        logi("=== DEVICE DIAGNOSTICS FOR SMALL SCREEN ===")
        
        try {
            // Check device model and manufacturer
            val deviceModel = android.os.Build.MODEL
            val deviceManufacturer = android.os.Build.MANUFACTURER
            logi("Device: $deviceManufacturer $deviceModel")
            logi("Android version: ${android.os.Build.VERSION.RELEASE}")
            logi("SDK version: ${android.os.Build.VERSION.SDK_INT}")
            
            // Check if this is a POS device
            val isPosDevice = deviceManufacturer.contains("topwise", ignoreCase = true) || 
                             deviceModel.contains("pos", ignoreCase = true) ||
                             deviceModel.contains("t1", ignoreCase = true)
            logi("Detected POS device: $isPosDevice")
            
            // Check for SDK library presence
            try {
                val deviceServiceManagerClass = Class.forName("com.topwise.cloudpos.service.DeviceServiceManager")
                logi("DeviceServiceManager class found: ${deviceServiceManagerClass.name}")
                
                val smallScreenClass = Class.forName("com.topwise.cloudpos.aidl.smallscreen.AidlSmallScreen")
                logi("AidlSmallScreen class found: ${smallScreenClass.name}")
            } catch (classException: Exception) {
                logerror("SDK classes not found: ${classException.message}")
            }
            
            // Check for small screen service package
            try {
                val packageManager = context.packageManager
                val packages = packageManager.getInstalledPackages(0)
                val smallScreenPackages = packages.filter { 
                    it.packageName.contains("smallscreen", ignoreCase = true) ||
                    it.packageName.contains("topwise", ignoreCase = true)
                }
                logi("Found ${smallScreenPackages.size} related packages:")
                smallScreenPackages.forEach { pkg ->
                    logi("  - ${pkg.packageName} (version: ${pkg.versionName})")
                }
            } catch (packageException: Exception) {
                logerror("Error checking packages: ${packageException.message}")
            }
            
        } catch (e: Exception) {
            logerror("Device diagnostics failed: ${e.message}")
        }
        
        logi("=== END DEVICE DIAGNOSTICS ===")
    }

    /**
     * Actually tests small screen support by attempting to display "Hola!" on the secondary display
     * @return true if the device supports small screen and can display text, false otherwise
     */
    // ============================================
    // ** NEW FOR MINI SCREEN **
    // ============================================
    private fun checkSmallScreenSupport(): Boolean {
        // Return cached result if available
        hasMiniScreen?.let { return it }
        
        logi("Testing small screen support by attempting to display 'Hola!'...")
        
        return try {
            // First check basic service availability
            val pm = context.packageManager
            val hasFeature = pm.hasSystemFeature("topwise.hardware.smallscreen") || isThereAMiniScreen()
            
            if (!hasFeature) {
                logi("No small screen service detected")
                hasMiniScreen = false
                return false
            }
            
            // Now actually test by trying to get the service and display text
            val testSmallScreen = getSmallScreenService()
            if (testSmallScreen != null) {
                try {
                    logi("Small screen service obtained, testing display with 'Hola!'...")
                    
                    // Wake the screen first (like in SDK sample)
                    testSmallScreen.wakeSmallScreen()
                    
                    // Try to display "Hola!" on the secondary display
                    val result = testSmallScreen.displayText(
                        "Hola!",
                        com.topwise.cloudpos.aidl.smallscreen.SmallScreenTextSize.TEXT_SIZE_LARGE,
                        com.topwise.cloudpos.aidl.smallscreen.SmallScreenDisplayMode.TEXT_DISPLAY_MODE_UP_CENTER
                    )
                    
                    if (result == 0) {
                        logi("SUCCESS: Small screen test passed! 'Hola!' displayed successfully (result: $result)")
                        hasMiniScreen = true
                        
                        // Get screen size for future use
                        try {
                            val screenSize = testSmallScreen.getSmallScreenSize()
                            logi("Small screen size: ${screenSize?.contentToString()}")
                        } catch (e: Exception) {
                            logi("Could not get screen size: ${e.message}")
                        }
                        
                        return true
                    } else {
                        logerror("Small screen display test failed with result: $result")
                        hasMiniScreen = false
                        return false
                    }
                    
                } catch (e: Exception) {
                    logerror("Error testing small screen display: ${e.message}")
                    hasMiniScreen = false
                    return false
                }
            } else {
                logerror("Could not obtain small screen service for testing")
                hasMiniScreen = false
                return false
            }
            
        } catch (e: Exception) {
            logerror("Small screen support test failed: ${e.message}")
            hasMiniScreen = false
            false
        }
    }

    // ============================================
    // ** NEW FOR MINI SCREEN **
    // ============================================
    private fun isThereAMiniScreen(): Boolean {
        return try {
            val intent = android.content.Intent()
            intent.component = android.content.ComponentName(
                "com.topwise.cloudpos.smallscreen",
                "com.topwise.cloudpos.smallscreen.SmallScreenService"
            )
            val resolveInfo = context.packageManager.resolveService(intent, 0)
            resolveInfo != null
        } catch (e: Exception) {
            // Silent catch - most devices won't have a mini screen
            false
        }
    }

    @RequiresPermission(Manifest.permission.BLUETOOTH)
    fun processMessage(action: String, payload: JSONObject) {
        when (action) {
            "toast" -> {
                val text = payload.getString("text")
                showToast(text)
            }
            "webview2" -> {
                val text = payload.getString("url")
                val pattern = payload.getString("pattern")
                val action = payload.getString("action")
                openWebView2(text,pattern,action)
            }
            "printerBluetooth" ->{
                val printerName = payload.getString("printername")
                val base64 = payload.getString("base64")
//                logi("printerName : $printerName && base64: $base64")
                printDocumentBluetooth(printerName = printerName, base64 = base64)
            }

            "printerPos" -> {
                val base64 = payload.getString("base64")
                val printerWidthMm = try {
                    payload.getString("width").toInt()
                } catch (e: Exception) {
                    47 // Default width in mm
                }
                printerPOS(base64 = base64, printerWidthMm = printerWidthMm)
            }
            "printerPosPDF" -> {
                val base64 = payload.getString("base64")
                val printerWidthMm = try {
                    payload.getString("width").toInt()
                } catch (e: Exception) {
                    47 // Default width in mm
                }
                printerPOS2(base64 = base64, printerWidthMm = printerWidthMm)
            }
            "printerPdf" ->{
                val printerName = payload.getString("printername")
                val url = payload.getString("url")
                printerPDFBitmap(printerName = printerName, url = url)
            }
            "printerPdf2" ->{
                val printerName = payload.getString("printername")
                val url = payload.getString("url")
                printerPDFBitmap2(printerName = printerName, url = url)
            }
        }
    }

//    fun payVisa(amount: String) {
//        val intent = Intent(context, PosScreen::class.java)
//        intent.putExtra("amount", amount) // Enviar la variable 'amount'
//        context.startActivity(intent)
//    }
    fun printerPDFBitmap(printerName : String, url : String){
        CoroutineScope(Dispatchers.IO).launch {
            try {
                printerDocumentBluetoothPDF(printerName = printerName, url = url,)
            } catch (e: Exception) {
                println("Exception: " + e.message)
            }
        }

    }
    fun printerPDFBitmap2(printerName : String, url : String){
        CoroutineScope(Dispatchers.IO).launch {
            try {
                printerDocumentBluetoothPDF2(printerName = printerName, url = url,)
            } catch (e: Exception) {
                println("Exception: " + e.message)
            }
        }

    }

    fun printerPOS(base64: String, printerWidthMm: Int) {

        showToast("Will Print to printerPOS.")
        Log.d("", "About to printerPOS with:")
        Log.d("", base64)

        CoroutineScope(Dispatchers.IO).launch {
            try {
                sendToPrinterPOS(base64, printerWidthMm)
            } catch (e: Exception) {
                println("Exception: " + e.message)
            }
        }

    }

    fun printerPOS2(base64: String, printerWidthMm: Int) {

        showToast("Will Print to printerPOS.")
        Log.d("", "About to printerPOS with:")
        Log.d("", base64)

        CoroutineScope(Dispatchers.IO).launch {
            try {
                sendToPrinterPOS2(base64, printerWidthMm)
            } catch (e: Exception) {
                println("Exception: " + e.message)
            }
        }

    }

    private suspend fun sendToPrinterPOS(base64 : String, printerWidthMm : Int) {
        try {
            // Crear la imagen Bitmap desde el texto
//            val bitmap = Utils.createBitmapFromText(it.text!!, it.widthPOS ?: Utils.widthDefaultPOS)
            val bitmap = base64ToBitmap(base64)
            if (bitmap == null) {
                logerror("Failed to convert base64 to bitmap for printing")
                return
            }
            val resizedBitmap = prepareBitmapForPrinting(bitmap, printerWidthMm)
            val escPosBytes = bitmapToEscPosCommands(resizedBitmap)
            // Aquí se imprime por POS la impresora
//            rpm.launchPrint(context = context, bmp = resizedBitmap)

            try {
                // --- Start of new code ---
                val commandStream = ByteArrayOutputStream()

                // Add 3 line feeds for spacing
                commandStream.write(CMD_LF)
                commandStream.write(CMD_LF)
                commandStream.write(CMD_LF)

                // Add paper cut command
                commandStream.write(CMD_FULL_CUT)

                val commandBytes = commandStream.toByteArray()

                // TODO: Send these commandBytes to the printer using the RedPontisManager instance (rpm).
                // The following line is a placeholder. You need to find the correct method in the
                // RedPontisManager API to send raw bytes or specific feed/cut commands.
                // For example, it might be something like:
                // rpm.sendRawData(commandBytes)
                // or rpm.cutPaper()
                // or rpm.feedLines(3)
                logi("Generated printer commands for feed and cut. Implement sending via rpm.")
                // --- End of new code ---

            } catch (e: Exception) {
                logerror("Error generating/sending post-print commands: ${e.message}")
            }
        } catch (e: Exception) {
            logerror("error locator automatic ${e.message}")
        }
    }


    private suspend fun sendToPrinterPOS2(base64 : String, printerWidthMm : Int) {
        try {
            // Crear la imagen Bitmap desde el texto
//            val bitmap = Utils.createBitmapFromText(it.text!!, it.widthPOS ?: Utils.widthDefaultPOS)

            val base64Pdf = base64
            val bitmap = base64PdfToBitmap(context, base64Pdf)
//            val bitmap = base64ToBitmap(base64)
            val resizedBitmap = prepareBitmapForPrinting(bitmap, printerWidthMm)
            val escPosBytes = bitmapToEscPosCommands(resizedBitmap)
            // Aquí se imprime por POS la impresora
//            rpm.launchPrint(context = context, bmp = resizedBitmap)
        } catch (e: Exception) {
            logerror("error locator automatic ${e.message}")
        }
    }


    @RequiresPermission(Manifest.permission.BLUETOOTH)
    fun printDocumentBluetooth(printerName: String, base64: String) {
        try {
            findBT(printerName)
            if (mmDevice == null) {
                showToast("Printer '$printerName' not found.")
                logerror("Printer '$printerName' not found.")
                return // Exit if printer not found
            }

            openBT()
            if (mmSocket?.isConnected != true) {
                showToast("Failed to connect to printer: '$printerName'")
                logerror("Failed to connect to printer: '$printerName'")
                closeBT() // Ensure resources are released
                return
            }

            val bitmap = base64ToBitmap(base64)
            if (bitmap == null) {
                logerror("Failed to convert base64 to bitmap for printing")
                closeBT()
                return
            }
            val resizedBitmap = prepareBitmapForPrinting(bitmap)
            val escPosBytes = bitmapToEscPosCommands(resizedBitmap)

            // Add a command to actually print the image after sending the bitmap data
            val printCommand = byteArrayOf(0x12) // Form Feed command, might vary per printer
            val combinedOutput = escPosBytes + printCommand

            mmOutputStream?.write(combinedOutput)
            mmOutputStream?.flush() // Ensure all data is sent immediately

            // Optional: Add line feed and cut paper (adjust commands as needed for your printer)
            val lineFeedAndCut = byteArrayOf(0x0A, 0x1B, 0x64, 0x05, 0x10, 0x10, 0x1B, 0x69)
            mmOutputStream?.write(lineFeedAndCut)
            mmOutputStream?.flush()

            showToast("Printing successful!")
            Log.d("", "Printing successful")

        } catch (e: Exception) {
            showToast("Error during printingBlu v2: ${e.message}")
            logerror("Error during printing v2: ${e.message}")
            e.printStackTrace()

        } finally {
            closeBT() // Ensure resources are released in all cases
        }
    }

    suspend fun printerDocumentBluetoothPDFfromBlob(printerName : String, base64 : String){
        val LF: Byte = 0x0A
        val CUT_PAPER_3 = byteArrayOf(0x10, 0x10, 0x1B, 0x69) // CUT_PAPER_3
        val FEED_PAPER_SHORT = byteArrayOf(0x1B, 0x64, 0x05)
        findBT(printerName)
        openBT()

        val base64Pdf = base64

        val bitmap = base64PdfToBitmap(context, base64Pdf)
        val resizedBitmap = prepareBitmapForPrinting(bitmap)
        val escPosBytes = bitmapToEscPosCommands(resizedBitmap)

        mmOutputStream?.write(escPosBytes)
        mmOutputStream?.write(byteArrayOf(LF))
        Thread.sleep(1500)
        mmOutputStream?.write(FEED_PAPER_SHORT)
        mmOutputStream?.write(CUT_PAPER_3)
    }

    suspend fun printerDocumentBluetoothPDF(printerName : String, url : String){
        val LF: Byte = 0x0A
        val CUT_PAPER_3 = byteArrayOf(0x10, 0x10, 0x1B, 0x69) // CUT_PAPER_3
        val FEED_PAPER_SHORT = byteArrayOf(0x1B, 0x64, 0x05)
        findBT(printerName)
        openBT()
        val pdfUrl = url
        val base64Pdf = downloadPdfToBase64(url)

        val bitmap = base64PdfToBitmap(context, base64Pdf)
        val resizedBitmap = prepareBitmapForPrinting(bitmap)
        val escPosBytes = bitmapToEscPosCommands(resizedBitmap)

        mmOutputStream?.write(escPosBytes)
        mmOutputStream?.write(byteArrayOf(LF))
        Thread.sleep(1500)
        mmOutputStream?.write(FEED_PAPER_SHORT)
        mmOutputStream?.write(CUT_PAPER_3)
    }


    @RequiresPermission(Manifest.permission.BLUETOOTH)
    suspend fun printerDocumentBluetoothPDF2(printerName: String, url: String) {
        try {
            findBT(printerName)
            if (mmDevice == null) {
                showToast("Printer '$printerName' not found.")
                logerror("Printer '$printerName' not found.")
                return
            }

            openBT()
            if (mmSocket?.isConnected != true) {
                showToast("Failed to connect to printer.")
                logerror("Failed to connect to printer.")
                return
            }
            showToast("Bluetooth connection established successfully")

            val base64Pdf = downloadPdfToBase64(url)
            if (base64Pdf.isEmpty()) {
                showToast("Failed to download PDF.")
                logerror("Failed to download PDF from $url")
                return
            }

            val bitmap = base64PdfToBitmap(context, base64Pdf)
            val resizedBitmap = prepareBitmapForPrinting(bitmap)
            val escPosBytes = bitmapToEscPosCommands(resizedBitmap)

            // Add a command to actually print the image after sending the bitmap data
            val printCommand = byteArrayOf(0x12) // Form Feed command, might vary per printer
            val combinedOutput = escPosBytes + printCommand

            mmOutputStream?.write(combinedOutput)
            mmOutputStream?.flush()

            // Optional: Add line feed and cut paper (adjust commands as needed for your printer)
            val lineFeedAndCut = byteArrayOf(0x0A, 0x1B, 0x64, 0x05, 0x10, 0x10, 0x1B, 0x69)
            mmOutputStream?.write(lineFeedAndCut)
            mmOutputStream?.flush()

            showToast("Printing successful!")
            Log.d("", "Printing successful")

        } catch (e: Exception) {
            showToast("Error during printing: ${e.message}")
            logerror("Error during printing: ${e.message}")
            e.printStackTrace()

        } finally {
            closeBT()
        }
    }




    @RequiresPermission(Manifest.permission.BLUETOOTH)
    private fun findBT(ipImpresora: String?) {
        mBluetoothAdapter = BluetoothAdapter.getDefaultAdapter()

        if (mBluetoothAdapter == null) {
            Log.w("", "No bluetooth adapter available")
            return
        }
        if (!mBluetoothAdapter!!.isEnabled) {
            val enableBtIntent = Intent(
                BluetoothAdapter.ACTION_REQUEST_ENABLE)
//            (context as Activity).startActivityForResult(enableBtIntent,
//                10001)
        }
//
        val pairedDevices: Set<BluetoothDevice> = mBluetoothAdapter!!.bondedDevices
        var deviceFound = false
        if (pairedDevices.isNotEmpty()) {
            for (device in pairedDevices) {
                Log.d("Bluetooth", "Paired device: ${device.name}")
                if (device.name == ipImpresora) {
//                    showToast("Paired -${device.name}- and dev -${device.address}-")
                    logi("Paired -${device.name}- and dev -${device.address}-")
                    mmDevice = device
                    deviceFound = true
                    Log.d("Bluetooth", "Found device: ${device.name}")
                    break
                }
            }
        } else {
            Log.d("Bluetooth", "No paired devices found")
        }

        if (!deviceFound) {
            mmDevice = null
            Log.w("Bluetooth", "Bluetooth device not found.")
        }
    }
    @RequiresPermission(Manifest.permission.BLUETOOTH)
    @Throws(IOException::class)
    private fun openBT() {
        if (mBluetoothAdapter?.isEnabled == true) {
            try {
                val uuid = UUID.fromString("00001101-0000-1000-8000-00805f9b34fb")
                mmSocket = mmDevice?.createRfcommSocketToServiceRecord(uuid)
                mmSocket?.connect()
                mmOutputStream = mmSocket?.getOutputStream()
                mmInputStream = mmSocket?.getInputStream()
                beginListenForData()
                Log.i("", "Bluetooth Opened")
//                showToast("OPEN BT")
            } catch (e: java.lang.Exception) {
                closeBT()
//                showToast("ERROR EN OPENBT")
                logerror("Error OPENBT: ${e.message}")
            }
        } else {
            Log.w("", "Bluetooth is not enabled.")
        }
    }

    private fun closeBT() {
        try {
            mmDevice = null
            stopWorker = true
            mmOutputStream?.close()
            mmInputStream?.close()
            mmSocket?.close()
            Log.i("", "Bluetooth Closed")
        } catch (e: java.lang.Exception) {
            e.printStackTrace()
        }
    }

    private fun beginListenForData() {
        try {
            val handler = Handler(Looper.getMainLooper())
            val delimiter: Byte = 10
            stopWorker = false
            readBufferPosition = 0
            workerThread = Thread {
                while (!Thread.currentThread().isInterrupted && !stopWorker) {
                    try {
                        val bytesAvailable = mmInputStream?.available() ?: 0
                        if (bytesAvailable > 0) {
                            val packetBytes = ByteArray(bytesAvailable)
                            mmInputStream?.read(packetBytes)
                            for (i in 0 until bytesAvailable) {
                                val b = packetBytes[i]
                                if (b == delimiter) {
                                    val encodedBytes = ByteArray(readBufferPosition)
                                    System.arraycopy(readBuffer, 0, encodedBytes, 0, encodedBytes.size)
                                    val data = String(encodedBytes, charset("US-ASCII"))
                                    readBufferPosition = 0
                                    handler.post { logi( data) }
                                } else {
                                    readBuffer[readBufferPosition++] = b
                                }
                            }
                        }
                    } catch (ex: IOException) {
                        stopWorker = true
                    }
                }
            }
            workerThread.start()
        } catch (e: java.lang.Exception) {
            e.printStackTrace()
        }
    }

    fun decodeBase64ToBytes(base64String: String): ByteArray {
        return Base64.decode(base64String, Base64.NO_WRAP)
        //return Base64.getDecoder().decode(base64String)
    }

    fun base64ToBitmap(base64String: String): Bitmap? {
        return try {
            logi("Converting base64 to bitmap, length: ${base64String.length}")
            
            // Clean base64 string - remove data URL prefix if present
            val cleanBase64 = if (base64String.startsWith("data:image/")) {
                val commaIndex = base64String.indexOf(",")
                if (commaIndex != -1) {
                    base64String.substring(commaIndex + 1)
                } else {
                    base64String
                }
            } else {
                base64String
            }
            
            // Decodificar el string base64 a ByteArray
            val decodedBytes = Base64.decode(cleanBase64, Base64.DEFAULT)
            logi("Decoded bytes length: ${decodedBytes.size}")
            
            // Convertir ByteArray a Bitmap
            val bitmap = BitmapFactory.decodeByteArray(decodedBytes, 0, decodedBytes.size)
            if (bitmap != null) {
                logi("Bitmap created successfully: ${bitmap.width}x${bitmap.height}")
            } else {
                logerror("Failed to create bitmap from decoded bytes")
            }
            bitmap
        } catch (e: Exception) {
            logerror("Error converting base64 to bitmap: ${e.message}")
            null
        }
    }

    fun prepareBitmapForPrinting(bitmap: Bitmap, printerWidthMm: Int = 72): Bitmap {
        // Convertir mm a pixels (asumiendo una densidad de 8 dots/mm para impresoras térmicas)
        val dotsPerMm = 8
        val printerWidthPixels = printerWidthMm * dotsPerMm

        // Calcular nueva altura manteniendo el aspect ratio
        val aspectRatio = bitmap.height.toFloat() / bitmap.width.toFloat()
        val newHeight = (printerWidthPixels * aspectRatio).roundToInt()

        // Redimensionar el bitmap para ajustarse al ancho de la impresora
        return Bitmap.createScaledBitmap(bitmap, printerWidthPixels, newHeight, true)
    }

    fun bitmapToEscPosCommands(bitmap: Bitmap): ByteArray {
        val outputStream = ByteArrayOutputStream()

        // Inicialización de la impresora
        outputStream.write(byteArrayOf(0x1B, 0x40))  // ESC @ - Inicializar impresora

        // Convertir la imagen a blanco y negro
        val threshold = 127
        val width = bitmap.width
        val height = bitmap.height

        // Calcular cuántos bytes necesitamos por línea
        val bytesPerLine = (width + 7) / 8

        // Comando para modo gráfico
        outputStream.write(byteArrayOf(0x1D, 0x76, 0x30, 0x00))

        // Enviar dimensiones de la imagen
        outputStream.write(byteArrayOf(
            (bytesPerLine % 256).toByte(),     // xL
            (bytesPerLine / 256).toByte(),     // xH
            (height % 256).toByte(),           // yL
            (height / 256).toByte()            // yH
        ))

        // Procesar la imagen línea por línea
        for (y in 0 until height) {
            var currentByte = 0
            var bitCount = 0

            for (x in 0 until width) {
                // Obtener el pixel y convertirlo a blanco y negro
                val pixel = bitmap.getPixel(x, y)
                val brightness = (((pixel shr 16) and 0xFF) +
                        ((pixel shr 8) and 0xFF) +
                        (pixel and 0xFF)) / 3

                // Agregar el bit al byte actual
                currentByte = currentByte shl 1
                if (brightness < threshold) {
                    currentByte = currentByte or 0x01
                }

                bitCount++

                // Cuando completamos 8 bits o llegamos al final de la línea
                if (bitCount == 8 || x == width - 1) {
                    // Si no completamos 8 bits, desplazar los bits restantes
                    if (x == width - 1 && bitCount < 8) {
                        currentByte = currentByte shl (8 - bitCount)
                    }

                    outputStream.write(currentByte)
                    currentByte = 0
                    bitCount = 0
                }
            }
        }


        // Avance de línea y corte
//        outputStream.write(byteArrayOf(
//            0x0A,           // LF - Line Feed
//            0x1D, 0x56, 0x41, 0x10  // GS V A n - Corte de papel
//        ))
//        outputStream?.flush()
//        outputStream?.write(byteArrayOf(LF))
//        outputStream?.write(FEED_PAPER_SHORT)
//        outputStream?.write(CUT_PAPER_3)
        return outputStream.toByteArray()
    }

    // ============================================
    // ** NEW FOR MINI SCREEN **
    // ============================================
    fun base64PdfToBitmap(context: Context, base64String: String, pageIndex: Int = 0): Bitmap {
        val decodedBytes = Base64.decode(base64String, Base64.DEFAULT)
        val tempFile = File(context.cacheDir, "mytemp.pdf")
        tempFile.createNewFile()
        FileOutputStream(tempFile).use { it.write(decodedBytes) }

        val fileDescriptor = ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY)
        val pdfRenderer = PdfRenderer(fileDescriptor)

        try {
            val page = pdfRenderer.openPage(pageIndex)

            // Aumentar la resolución multiplicando las dimensiones
            val scale = 2.5f  // Factor de escala
            val width = (page.width * scale).toInt()
            val height = (page.height * scale).toInt()

            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val matrix = Matrix().apply {
                setScale(scale, scale)
            }

            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)

            // Renderizar con la nueva matriz y modo FOR_PRINT
            page.render(bitmap, null, matrix, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
            page.close()

            return bitmap
        } finally {
            pdfRenderer.close()
            fileDescriptor.close()
            tempFile.delete()
        }
    }



    suspend fun downloadPdfToBase64(pdfUrl: String): String {
        return withContext(Dispatchers.IO) {
            try {
                // Abrir conexión y leer el contenido del PDF
                val connection = URL(pdfUrl).openStream()
                val buffer = ByteArray(4096)
                val output = ByteArrayOutputStream()

                var bytesRead: Int
                while (connection.read(buffer).also { bytesRead = it } != -1) {
                    output.write(buffer, 0, bytesRead)
                }

                // Convertir a Base64
                val pdfBytes = output.toByteArray()
                Base64.encodeToString(pdfBytes, Base64.DEFAULT)
            } catch (e: Exception) {
                // Manejo de errores
                e.printStackTrace()
                ""
            }
        }
    }

    // ============================================
    // ** NEW FOR MINI SCREEN **
    // ============================================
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
            
            // Process bitmap using SmallScreenUtil like in SDK sample
            val processedBitmap = if (mSmallScreenSize != null && mSmallScreenSize!!.size >= 2) {
                val screenWidth = mSmallScreenSize!![0]
                val screenHeight = mSmallScreenSize!![1]
                logi("Processing QR bitmap for screen size: ${screenWidth}x${screenHeight}")
                
                // Use SmallScreenUtil like in SDK sample
                var bitmap = com.topwise.cloudpos.aidl.smallscreen.SmallScreenUtil.convertBitmapToStandardFormat(
                    qrBitmap, screenWidth, screenHeight
                )
                bitmap = com.topwise.cloudpos.aidl.smallscreen.SmallScreenUtil.getRotateBitmap(bitmap)
                bitmap
            } else {
                logi("Using original QR bitmap - no screen size available")
                qrBitmap
            }
            
            try {
                val result = smallScreen!!.displayBitmap(
                    processedBitmap,
                    com.topwise.cloudpos.aidl.smallscreen.BitmapAlign.BITMAP_ALIGN_CENTER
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
    
    // ============================================
    // ** NEW FOR MINI SCREEN **
    fun displayTextOnMiniScreen(
        text: String,
        textSize: com.topwise.cloudpos.aidl.smallscreen.SmallScreenTextSize = com.topwise.cloudpos.aidl.smallscreen.SmallScreenTextSize.TEXT_SIZE_NORMAL,
        displayMode: com.topwise.cloudpos.aidl.smallscreen.SmallScreenDisplayMode = com.topwise.cloudpos.aidl.smallscreen.SmallScreenDisplayMode.TEXT_DISPLAY_MODE_UP_CENTER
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
    
    // ============================================
    // ** NEW FOR MINI SCREEN **
    // ============================================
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
                    com.topwise.cloudpos.aidl.smallscreen.SmallScreenTextSize.TEXT_SIZE_NORMAL,
                    com.topwise.cloudpos.aidl.smallscreen.SmallScreenDisplayMode.TEXT_DISPLAY_MODE_UP_NORMAL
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
    
  
    // ** NEW FOR MINI SCREEN **

    fun bindSmallScreenService() {
        // This method is kept for compatibility but now calls initializeSmallScreen
        initializeSmallScreen()
    }
    

    // ** NEW FOR MINI SCREEN **
   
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
    
    private fun stopClockDisplay() {
        isClockRunning = false
        clockHandler.removeCallbacksAndMessages(null)
    }
    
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
                            com.topwise.cloudpos.aidl.smallscreen.SmallScreenTextSize.TEXT_SIZE_LARGE,
                            com.topwise.cloudpos.aidl.smallscreen.SmallScreenDisplayMode.TEXT_DISPLAY_MODE_UP_CENTER
                        )
                        clockHandler.postDelayed(this, 1000) // Update every second
                    } catch (e: Exception) {
                        logerror("Error in clock display: ${e.message}")
                        isClockRunning = false
                    }
                }
            }
        })
    }

    private fun showToast(message: String) {
        // Show toast on UI thread
        if (context is MainActivity) {
            context.runOnUiThread {
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            }
        }
    }

    /**
     * Opens a fullscreen WebView overlay with the specified URL and monitors 
     */
    fun openWebView2(text: String, pattern: String, action: String) {
        logi("=== STARTING WEBVIEW2 WITH QR DETECTION ===")
        logi("Opening WebView2 - Pattern to monitor: $pattern, Action: $action")
        logi("URL to load: $text")
        
        var qrMonitoringHandler: Handler? = null
        var lastDetectedQR: String? = null
        var isMonitoring = false
        

        fun startUsingSmallDisplay() {
            logi("=== ACTIVATING SMALL SCREEN ===")
            
            // Initialize small screen service if not done yet
            if (smallScreen == null) {
                logi("Initializing small screen service...")
                initializeSmallScreen()
            }
            
            if (smallScreen != null) {
                try {
                    // Wake up the small screen (activate it)
                    logi("Waking up small screen...")
                    smallScreen!!.wakeSmallScreen()
                    
                    // Stop any existing clock display
                    stopClockDisplay()
                    
                    // Display initial message to show it's active
                    val result = smallScreen!!.displayText(
                        "QR Ready",
                        com.topwise.cloudpos.aidl.smallscreen.SmallScreenTextSize.TEXT_SIZE_LARGE,
                        com.topwise.cloudpos.aidl.smallscreen.SmallScreenDisplayMode.TEXT_DISPLAY_MODE_UP_CENTER
                    )
                    logi("Small screen activation result: $result")
                    
                    if (result == 0) {
                        logi("Small screen successfully activated and ready for QR display")
                        showToast("Small screen activated")
                    } else {
                        logerror("Failed to activate small screen, result: $result")
                        showToast("Small screen activation failed")
                    }
                    
                } catch (e: Exception) {
                    logerror("Error activating small screen: ${e.message}")
                    showToast("Small screen error: ${e.message}")
                }
            } else {
                logerror("Small screen service not available")
                showToast("Small screen not supported")
            }
        }

        startUsingSmallDisplay()

        // QR monitoring function
        fun startQRMonitoring(webView: WebView) {
            logi("=== startQRMonitoring CALLED ===")
            if (isMonitoring) {
                logi("QR monitoring already running, skipping")
                return
            }
            
            // Double-check handler to prevent multiple instances
            if (qrMonitoringHandler != null) {
                logi("QR monitoring handler already exists, skipping")
                return
            }
            
            isMonitoring = true
            logi("Starting QR monitoring for WebView")

            qrMonitoringHandler = Handler(Looper.getMainLooper())
            val qrMonitoringRunnable = object : Runnable {
                override fun run() {
                    try {
                        // Capture WebView as bitmap
                        val bitmap = Bitmap.createBitmap(
                            webView.width,
                            webView.height,
                            Bitmap.Config.ARGB_8888
                        )
                        val canvas = Canvas(bitmap)
                        webView.draw(canvas)

                        // Detect QR codes in the captured bitmap
                        CoroutineScope(Dispatchers.IO).launch {
                            try {
                                val detectedQR = detectQRFromBitmap(bitmap)

                                withContext(Dispatchers.Main) {
                                  //  logi("QR Detection Result: detectedQR=$detectedQR, lastDetectedQR=$lastDetectedQR")
                                    
                                    if (detectedQR != null && detectedQR.isNotEmpty()) {
                                        // New QR detected
                                        if (lastDetectedQR != detectedQR) {
                                            logi("NEW QR DETECTED: $detectedQR")
                                            lastDetectedQR = detectedQR

                                            // Display QR on mini screen
                                            logi("Calling displayQROnMiniScreen...")
                                            try {
                                                val qrBitmap = base64ToBitmap(detectedQR)
                                                if (qrBitmap != null) {
                                                    val displayResult = displayQROnMiniScreen(qrBitmap)
                                                    logi("displayQROnMiniScreen result: $displayResult")
                                                } else {
                                                    logerror("Failed to convert base64 to bitmap for mini screen")
                                                }
                                            } catch (e: Exception) {
                                                logerror("Error displaying QR on mini screen: ${e.message}")
                                            }

                                            // Call eurekaFunction with detected QR
                                            try {
                                                logi("Calling eurekaFunction with QR data...")
                                                eurekaFunction("qr://detected?qrBase64=$detectedQR&status=1", action)
                                            } catch (e: Exception) {
                                                logerror("Error calling eurekaFunction with QR: ${e.message}")
                                            }
                                        } else {
                                         //   logi("Same QR detected, no action needed")
                                        }
                                    } else {
                                      //  logi("No QR detected in current scan")
                                        // No QR detected - clear mini screen if we had one before
                                        if (lastDetectedQR != null) {
                                            logi("QR DISAPPEARED from WebView")
                                            lastDetectedQR = null
                                            
                                            logi("Calling clearMiniScreen...")
                                            val clearResult = clearMiniScreen()
                                            logi("clearMiniScreen result: $clearResult")

                                            // Call eurekaFunction to indicate QR disappeared
                                            try {
                                             //   logi("Calling eurekaFunction for QR disappearance...")
                                              //  eurekaFunction("qr://disappeared?status=0", action)

                                            } catch (e: Exception) {
                                                logerror("Error calling eurekaFunction for QR disappearance: ${e.message}")
                                            }
                                        }
                                        Unit // Explicit Unit to avoid expression context
                                    }
                                }
                            } catch (e: Exception) {
                                logerror("Error detecting QR from bitmap: ${e.message}")
                            }
                        }

                    } catch (e: Exception) {
                        logerror("Error capturing WebView bitmap: ${e.message}")
                    }

                    // Schedule next scan
                    if (isMonitoring) {
                        qrMonitoringHandler?.postDelayed(this, 1000) // Scan every 1 second
                    }
                }
            }

            // Start monitoring after a short delay to let WebView settle
            qrMonitoringHandler?.postDelayed(qrMonitoringRunnable, 2000)
            logi("QR monitoring started for WebView")
        }


        if (context is MainActivity) {
            context.runOnUiThread {
                // Create fullscreen WebView
                val webView = WebView(context).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    
                    // Configure WebView settings
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        loadWithOverviewMode = true
                        useWideViewPort = true
                    }
                    
                    // Set custom WebViewClient to monitor ALL URL changes
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                            request?.let { req ->
                                val url = req.url.toString()
                                logi("URL loading: $url")
                                
                                // Check if URL matches the pattern
                                if (url.contains(pattern)) {
                                    logi("Pattern matched in URL: $url")
                                    logi("Pattern: $pattern")
                                    
                                    // Call eurekaFunction with the complete URL and action
                                    try {
                                        eurekaFunction(url, action)
                                    } catch (e: Exception) {
                                        logerror("Error calling eurekaFunction: ${e.message}")
                                    }
                                }
                            }
                            
                            // Return false to let WebView handle the URL normally
                            return false
                        }
                        
                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                            super.onPageStarted(view, url, favicon)
                            url?.let { currentUrl ->
                                logi("Page started loading: $currentUrl")
                                
                                // Check pattern on page start as well
                                if (currentUrl.contains(pattern)) {
                                    logi("Pattern matched on page start: $currentUrl")
                                    
                                    try {
                                        eurekaFunction(currentUrl, action)
                                    } catch (e: Exception) {
                                        logerror("Error calling eurekaFunction on page start: ${e.message}")
                                    }
                                }
                            }
                        }
                        
                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): WebResourceResponse? {
                            request?.let { req ->
                                val url = req.url.toString()
                                
                                // Also check network requests for completeness
                                if (url.contains(pattern)) {
                                    logi("Pattern matched in network request: $url")
                                    
                                    try {
                                        eurekaFunction(url, action)
                                    } catch (e: Exception) {
                                        logerror("Error calling eurekaFunction in network request: ${e.message}")
                                    }
                                }
                            }
                            
                            return super.shouldInterceptRequest(view, request)
                        }
                        
                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            logi("=== PAGE FINISHED LOADING ===")
                            logi("Page loaded: $url")
                            logi("isMonitoring: $isMonitoring, view != null: ${view != null}")
                            
                            // Start QR monitoring after page loads
                            if (!isMonitoring && view != null) {
                                logi("Conditions met, calling startQRMonitoring...")
                                startQRMonitoring(view)
                            } else {
                                logi("Skipping QR monitoring - isMonitoring: $isMonitoring, view: $view")
                            }
                        }
                    }
                }
                
                // Get the root view container from MainActivity
                val rootView = context.findViewById<ViewGroup>(android.R.id.content)
                
                // Add WebView as fullscreen overlay
                rootView.addView(webView)
                
                // Start QR monitoring immediately after WebView is added
                logi("Starting QR monitoring immediately after WebView creation")
                startQRMonitoring(webView)
                
                // Add touch listener as backup trigger (with additional safety check)
                webView.setOnTouchListener { _, _ ->
                    if (!isMonitoring && qrMonitoringHandler == null) {
                        logi("Touch detected - starting QR monitoring as backup")
                        startQRMonitoring(webView)
                    }
                    false // Don't consume the touch event
                }
                
                // Load the URL
                webView.loadUrl(text)
                
                logi("WebView2 opened fullscreen with URL: $text, monitoring pattern: $pattern")
                

            }
        }
    }
    
    /**
     * Detects QR codes from a bitmap using ZXing library
     * @param bitmap The bitmap to scan for QR codes
     * @return The QR code content as string, or null if no QR found
     */
     
    private fun detectQRFromBitmap(bitmap: Bitmap): String? {
        return try {
            // Convert bitmap to int array for ZXing
            val width = bitmap.width
            val height = bitmap.height
            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
            
            // Create luminance source
            val source = com.google.zxing.RGBLuminanceSource(width, height, pixels)
            val binaryBitmap = com.google.zxing.BinaryBitmap(com.google.zxing.common.HybridBinarizer(source))
            
            // Configure QR code reader
            val hints = hashMapOf<com.google.zxing.DecodeHintType, Any>()
            hints[com.google.zxing.DecodeHintType.POSSIBLE_FORMATS] = listOf(com.google.zxing.BarcodeFormat.QR_CODE)
            hints[com.google.zxing.DecodeHintType.TRY_HARDER] = true
            
            // Attempt to decode
            val reader = com.google.zxing.MultiFormatReader()
            val result = reader.decode(binaryBitmap, hints)
            
            result.text
        } catch (e: Exception) {
            // No QR code found or error occurred
            null
        }
    }
    
    /**
     * Function called when a GET operation matching the pattern is detected
     * @param completeCall The complete GET operation URL
     * @param action The action parameter
     */
    private fun eurekaFunction(completeCall: String, action: String) {
        logi("eurekaFunction called - Complete call: $completeCall, Action: $action")
        
        try {
            // Parse URL to extract parameters
            val url = URL(completeCall)
            val query = url.query
            
            if (query != null) {
                // Parse query parameters
                val params = query.split("&").associate { param ->
                    val parts = param.split("=", limit = 2)
                    if (parts.size == 2) {
                        parts[0] to URLDecoder.decode(parts[1], "UTF-8")
                    } else {
                        parts[0] to ""
                    }
                }
                
                // Extract qrBase64 and status parameters
                val base64qr = params["qrBase64"] ?: ""
                val status = params["status"] ?: ""
                
                logi("Extracted qrBase64: ${base64qr.take(50)}...") // Log first 50 chars
                logi("Extracted status: $status")
                
                // Send to JavaScript
                //toJS("pos.got/$completeCall")

                // Handle QR display based on status
                if (status == "1") {
                    // Display QR on mini screen
                    try {
                        val qrBitmap = base64ToBitmap(base64qr)
                        if (qrBitmap != null) {
                            displayQROnMiniScreen(qrBitmap)
                        } else {
                            logerror("Failed to convert base64 to bitmap for mini screen")
                        }
                    } catch (e: Exception) {
                        logerror("Error displaying QR on mini screen: ${e.message}")
                    }
                } else if (status == "0") {
                    // Hide/clear QR from mini screen
                    clearMiniScreen()
                }
                
                showToast("QR Data: $status")
            } else {
                logi("No query parameters found in URL")
                //toJS("pos.got/$completeCall")
                showToast("QR showing: $action")
            }
            
        } catch (e: Exception) {
            logerror("Error parsing URL parameters: ${e.message}")
            //toJS("pos.got/$completeCall")
            showToast("QR showing: $action")
        }
    }

}


// end v8888..............  .... .... .... ....
