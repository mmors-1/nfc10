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
import android.graphics.Paint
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

    // Bluetooth printing properties moved to AllClassesPrint
    
    // Global QR detection variable
    private var detectedQR: String? = null
    
    // Class-level variables for QR monitoring
    private var qrMonitoringHandler: Handler? = null
    private var lastDetectedQR: String? = null
    
    // WebView visibility control for openWebView2
    private var webView2Visible = false
    private val webView2VisibilityHandler = Handler(Looper.getMainLooper())
    private var webView2Instance: WebView? = null
    
    // QR monitoring control - stop when Android.qr is active
    private var isAndroidQrActive = false
    
    // Global block to prevent showLogo from changing screen when QR is displayed
    private var GlobalBlock = false
    
    // Global boolean to control HTML content scanning
    private var okToScan = true
//    private val rpm = RedPontisManager()


    // ** MiniScreen **
    // MiniScreen instance for all small screen operations
    private val miniScreen = MiniScreen()
    
    // AllClassesPrint instance for all printing operations
    private val allClassesPrint = AllClassesPrint(context)

    // ** MiniScreen **
    private fun initializeSmallScreen() {
        miniScreen.initializeSmallScreen()
    }
    
    private fun getSmallScreenService(): com.topwise.cloudpos.aidl.smallscreen.AidlSmallScreen? {
        return null // Not used anymore, MiniScreen handles this internally
    }
    
    private fun getSmallScreenServiceDirect(): com.topwise.cloudpos.aidl.smallscreen.AidlSmallScreen? {
        return null // Not used anymore, MiniScreen handles this internally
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

    // ** MiniScreen **
    private fun isThereAMiniScreen(): Boolean {
        return miniScreen.isThereAMiniScreen()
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
    fun printerPDFBitmap(printerName: String, url: String) {
        allClassesPrint.printerPDFBitmap(printerName, url)
    }
    fun printerPDFBitmap2(printerName: String, url: String) {
        allClassesPrint.printerPDFBitmap2(printerName, url)
    }

    fun printerPOS(base64: String, printerWidthMm: Int) {
        allClassesPrint.printerPOS(base64, printerWidthMm)
    }

    fun printerPOS2(base64: String, printerWidthMm: Int) {
        allClassesPrint.printerPOS2(base64, printerWidthMm)
    }

    // sendToPrinterPOS moved to AllClassesPrint


    // sendToPrinterPOS2 moved to AllClassesPrint


    @RequiresPermission(Manifest.permission.BLUETOOTH)
    fun printDocumentBluetooth(printerName: String, base64: String) {
        allClassesPrint.printDocumentBluetooth(printerName, base64)
    }

    suspend fun printerDocumentBluetoothPDFfromBlob(printerName: String, base64: String) {
        allClassesPrint.printerDocumentBluetoothPDFfromBlob(printerName, base64)
    }

    suspend fun printerDocumentBluetoothPDF(printerName: String, url: String) {
        allClassesPrint.printerDocumentBluetoothPDF(printerName, url)
    }


    @RequiresPermission(Manifest.permission.BLUETOOTH)
    suspend fun printerDocumentBluetoothPDF2(printerName: String, url: String) {
        allClassesPrint.printerDocumentBluetoothPDF2(printerName, url)
    }




    // findBT moved to AllClassesPrint
    // openBT moved to AllClassesPrint

    // closeBT moved to AllClassesPrint

    // beginListenForData moved to AllClassesPrint

    fun decodeBase64ToBytes(base64String: String): ByteArray {
        return Base64.decode(base64String, Base64.NO_WRAP)
        //return Base64.getDecoder().decode(base64String)
    }

    fun prepareBitmapForPrinting(bitmap: Bitmap, printerWidthMm: Int = 72): Bitmap {
        return allClassesPrint.prepareBitmapForPrinting(bitmap, printerWidthMm)
    }

    fun base64ToBitmap(base64String: String): Bitmap? {
        return allClassesPrint.base64ToBitmap(base64String)
    }

    fun bitmapToEscPosCommands(bitmap: Bitmap): ByteArray {
        return allClassesPrint.bitmapToEscPosCommands(bitmap)
    }

    // ** MiniScreen **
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

    // ** MiniScreen **
    fun displayQROnMiniScreen(qrBitmap: Bitmap): Boolean {
        return miniScreen.displayQROnMiniScreen(qrBitmap)
    }
    
    // ** MiniScreen **
    fun displayTextOnMiniScreen(
        text: String,
        textSize: com.topwise.cloudpos.aidl.smallscreen.SmallScreenTextSize = com.topwise.cloudpos.aidl.smallscreen.SmallScreenTextSize.TEXT_SIZE_NORMAL,
        displayMode: com.topwise.cloudpos.aidl.smallscreen.SmallScreenDisplayMode = com.topwise.cloudpos.aidl.smallscreen.SmallScreenDisplayMode.TEXT_DISPLAY_MODE_UP_CENTER
    ): Boolean {
        return miniScreen.displayTextOnMiniScreen(text, textSize, displayMode)
    }
    
    // ** MiniScreen **
    fun clearMiniScreen(): Boolean {
        return miniScreen.clearMiniScreen()
    }
    
  
    // ** MiniScreen **
    fun bindSmallScreenService() {
        miniScreen.bindSmallScreenService()
    }
    

    // ** MiniScreen **
    fun unbindSmallScreenService() {
        miniScreen.unbindSmallScreenService()
    }
    
    // ** MiniScreen **
    private fun checkQRok(base64qr: String) {
        try {
            // Basic validation checks
            if (base64qr.length < 10) {
                showToast("JS GOT QR ** BAD ***")
                logerror("QR validation failed: too short (${base64qr.length} chars)")
                return
            }
            
            // Check if it's valid base64 or text content
            if (base64qr.matches(Regex("^[A-Za-z0-9+/]*={0,2}$")) || base64qr.isNotBlank()) {
                //showToast("JS GOT QR OK")
                logi("QR validation passed: ${base64qr.take(20)}...")
            } else {
                showToast("JS GOT QR ** BAD ***")
                logerror("QR validation failed: invalid format")
            }
        } catch (e: Exception) {
            showToast("JS GOT QR ** BAD ***")
            logerror("QR validation error: ${e.message}")
        }
    }
    
    private fun miniQRdisplay(base64qr: String) {
        GlobalBlock = true
        try {
            var qrBitmap: Bitmap? = null
            var processingMethod = "unknown"
            
            // Magic detection: analyze the input format
            val cleanedInput = base64qr.trim()
            
            when {
                // Data URL format: data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAA...
                cleanedInput.startsWith("data:image/") && cleanedInput.contains("base64,") -> {
                    processingMethod = "data URL"
                    try {
                        val base64Data = cleanedInput.substringAfter("base64,")
                        val imageBytes = Base64.decode(base64Data, Base64.DEFAULT)
                        qrBitmap = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
                        logi("miniQRdisplay: Successfully decoded data URL format")
                    } catch (e: Exception) {
                        logi("miniQRdisplay: Data URL decode failed: ${e.message}")
                    }
                }
                
                // Pure base64 image (starts with common image signatures)
                cleanedInput.startsWith("iVBORw0KGgo") || // PNG signature
                cleanedInput.startsWith("/9j/") || // JPEG signature  
                cleanedInput.startsWith("R0lGODlh") || // GIF signature
                cleanedInput.startsWith("UklGR") -> { // WebP signature
                    processingMethod = "pure base64 image"
                    try {
                        val imageBytes = Base64.decode(cleanedInput, Base64.DEFAULT)
                        qrBitmap = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
                        logi("miniQRdisplay: Successfully decoded pure base64 image")
                    } catch (e: Exception) {
                        logi("miniQRdisplay: Pure base64 decode failed: ${e.message}")
                    }
                }
                
                // Base64 with padding or valid base64 pattern
                cleanedInput.matches(Regex("^[A-Za-z0-9+/]*={0,2}$")) && cleanedInput.length > 50 -> {
                    processingMethod = "potential base64 image"
                    try {
                        val imageBytes = Base64.decode(cleanedInput, Base64.DEFAULT)
                        qrBitmap = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
                        if (qrBitmap != null) {
                            logi("miniQRdisplay: Successfully decoded potential base64 image")
                        } else {
                            logi("miniQRdisplay: Base64 decoded but not a valid image, trying text QR")
                        }
                    } catch (e: Exception) {
                        logi("miniQRdisplay: Potential base64 decode failed: ${e.message}")
                    }
                }
                
                // URL format
                cleanedInput.startsWith("http://") || cleanedInput.startsWith("https://") -> {
                    processingMethod = "URL text QR"
                    qrBitmap = CodeUtil.createQRImage(cleanedInput, 256, 256, null)
                    logi("miniQRdisplay: Generated QR from URL")
                }
                
                // JSON format detection
                cleanedInput.startsWith("{") && cleanedInput.endsWith("}") -> {
                    processingMethod = "JSON text QR"
                    qrBitmap = CodeUtil.createQRImage(cleanedInput,256, 256, null)
                    logi("miniQRdisplay: Generated QR from JSON")
                }
                
                // Default: treat as plain text for QR generation
                else -> {
                    processingMethod = "plain text QR"
                    qrBitmap = CodeUtil.createQRImage(cleanedInput, 256, 256, null)
                    logi("miniQRdisplay: Generated QR from plain text")
                }
            }
            
            // Final fallback: if still no bitmap, try the opposite approach
            if (qrBitmap == null) {
                logi("miniQRdisplay: Primary method failed, trying fallback...")
                try {
                    if (processingMethod.contains("text")) {
                        // Was trying text, now try base64
                        val imageBytes = Base64.decode(cleanedInput, Base64.DEFAULT)
                        qrBitmap = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
                        if (qrBitmap != null) {
                            logi("miniQRdisplay: Fallback base64 decode succeeded")
                        }
                    } else {
                        // Was trying base64, now try text
                        qrBitmap = CodeUtil.createQRImage(cleanedInput, 256, 256, null)
                        if (qrBitmap != null) {
                            logi("miniQRdisplay: Fallback text QR generation succeeded")
                        }
                    }
                } catch (e: Exception) {
                    logi("miniQRdisplay: Fallback also failed: ${e.message}")
                }
            }
            
            if (qrBitmap != null) {
                // Use MiniScreen class to display the QR bitmap
                val qrWithMargins = addWhiteMarginLeftAndRight(qrBitmap)
                val success = miniScreen.displayQROnMiniScreen(qrWithMargins)
                
                if (success) {
                    GlobalBlock = true  // Block showLogo from changing screen
                    logi("miniQRdisplay: QR displayed successfully using $processingMethod method, GlobalBlock set to true")
                    //showToast("QR displayed ($processingMethod)")
                } else {
                    logerror("**Error in miniQRdisplay: QR display failed")
                    showToast("***Error displaying QR")
                }
            } else {
                logerror("**Error in miniQRdisplay: All processing methods failed for input: ${cleanedInput.take(50)}...")
                showToast("***Error: QR processing failed")
            }
        } catch (e: Exception) {
            logerror("**Error in miniQRdisplay: ${e.message}")
            showToast("***Error displaying QR: ${e.message}")
        }
    }
    
    // Clock display methods are now handled by MiniScreen class

    private fun showToast(message: String) {
        // Show toast on UI thread
        if (context is MainActivity) {
            context.runOnUiThread {
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun openWebView2(text: String, pattern: String, action: String) {
        // Initialize class-level handler
        //qrMonitoringHandler = Handler(Looper.getMainLooper())
        lastDetectedQR = null
        
        // Always show logo at start
        GlobalBlock = false
        showLogo()
        
     

        // JavaScript interface to receive QR data from web page
        class WebAppInterface {
            @android.webkit.JavascriptInterface
            fun qr(base64qr: String) {
                
                //logi("QR received from JS: ${base64qr.take(10)}")
                showToast("OK (${base64qr.length}): ${base64qr.take(10)}")
                try {
                    if (base64qr.length < 10) {
                        GlobalBlock = false
                        // Resume QR monitoring when JS says no QR
                        isAndroidQrActive = false
                        
                        // Hide QR - show logo
                        lastDetectedQR = null
                        detectedQR = null
                        //showToast("The Computer says no")
                        
                        showLogo()
                        okToScan = false
                    } else if (base64qr.isNotEmpty()) {
                        okToScan = true
                        // Stop all other QR monitoring - Android.qr takes control
                        isAndroidQrActive = true
                        GlobalBlock = true
                        // ALWAYS SHOW QR - NO CONDITIONS
                        lastDetectedQR = base64qr
                        detectedQR = base64qr
                        //showToast("JS GOT QR")
                        
                        checkQRok(base64qr)
                        miniQRdisplay(base64qr)
                        
                        // try {
                        //     eurekaFunction("qr://detected?qrBase64=$base64qr&status=1", action)
                        // } catch (e: Exception) {
                        // }
                    }
                } catch (e: Exception) {
                }
            }
        }

        // Base64 QR detection function (backup method)
        // off
        

        // QR monitoring function (primary method)
        

        // Create WebView on UI thread - ALWAYS RUN
        if (context is MainActivity) {
            context.runOnUiThread {
                val webView = WebView(context).apply {
                    // Store reference for HTML scanning
                    webView2Instance = this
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
                                    // try {
                                    //     eurekaFunction(url, action)
                                    // } catch (e: Exception) {
                                    //     logerror("Error calling eurekaFunction: ${e.message}")
                                    // }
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
                                // if (currentUrl.contains(pattern)) {
                                //     logi("Pattern matched on page start: $currentUrl")
                                    

                                //     try {
                                //         eurekaFunction(currentUrl, action)
                                //     } catch (e: Exception) {
                                //         logerror("Error calling eurekaFunction on page start: ${e.message}")
                                //     }
                                // }
                            }
                        }
                        
                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            logi("openWebView2 page finished loading: $url")
                            // Show WebView when content loads
                            view?.let { showWebView2(it) }
                        }
                        
                        override fun shouldInterceptRequest(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): WebResourceResponse? {
                            request?.let { req ->
                                val url = req.url.toString()
                                
                                // Also check network requests for completeness
                                // if (url.contains(pattern)) {
                                //     logi("Pattern matched in network request: $url")
                                    
                                //     try {
                                //         eurekaFunction(url, action)
                                //     } catch (e: Exception) {
                                //         logerror("Error calling eurekaFunction in network request: ${e.message}")
                                //     }
                                // }
                            }
                            
                            return super.shouldInterceptRequest(view, request)
                        }
                    }
                }
                
                // Get the root view container
                val rootView = context.findViewById<ViewGroup>(android.R.id.content)
                
                // Add WebView as fullscreen overlay (initially hidden)
                webView.visibility = android.view.View.GONE
                rootView.addView(webView)
                
                // Start timer to show WebView
                startWebView2Timer(webView)
                
                // Add JavaScript interface
                webView.addJavascriptInterface(WebAppInterface(), "Android")
                
                // Load the URL
                webView.loadUrl(text)

                   // Start HTML content scanner
                startHtmlContentScanner()
                
                // START QR MONITORING IMMEDIATELY - ALWAYS RUN
               // startQRMonitoring(webView)
                //startBase64QRMonitoring(webView)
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
     * Add white margins to left and right of bitmap (10% of width each side)
     */
    private fun addWhiteMarginLeftAndRight(bitmap: Bitmap): Bitmap {
        val originalWidth = bitmap.width
        val originalHeight = bitmap.height
        
        // Calculate margin size - 10% of original width for each side
        val marginWidth = (originalWidth * 0.1f).toInt()
        
        // Create new bitmap with left and right margins
        val newWidth = originalWidth + (marginWidth * 2)
        val newHeight = originalHeight
        
        val bitmapWithMargins = Bitmap.createBitmap(newWidth, newHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmapWithMargins)
        
        // Fill with white background
        val paint = Paint()
        paint.color = Color.WHITE
        canvas.drawRect(0f, 0f, newWidth.toFloat(), newHeight.toFloat(), paint)
        
        // Draw original bitmap in center horizontally
        canvas.drawBitmap(bitmap, marginWidth.toFloat(), 0f, null)
        
        logi("Added white side margins: ${originalWidth}x${originalHeight} -> ${newWidth}x${newHeight}")
        return bitmapWithMargins
    }
    
    /**
     * Start timer to show WebView2
     * @param webView The WebView to show
     * @param delayMs Delay in milliseconds before showing WebView
     */
    private fun startWebView2Timer(webView: WebView, delayMs: Long = 10000) {
        webView2VisibilityHandler.postDelayed({
            showWebView2(webView)
        }, delayMs)
    }
    
    /**
     * Show logo on small screen for readability
     */
    fun showLogo() {
        if (GlobalBlock) {

            showToast("QR will survive LogoCall with GlobalBlock")
            return
        }
        
        try {
            val javaSmallScreen = SmallScreen(UniversalioApplication.getContext())
            val logoResult = javaSmallScreen.displayLogo()
            //logi("showLogo() result: $logoResult")
          //  showToast("Logo displayed")
        } catch (e: Exception) {
          //  logerror("Error showing logo: ${e.message}")
            showToast("Error showing logo: ${e.message}")
        }
    }

    /**
     * Show WebView2 if not already visible - ALWAYS RUN ON UI THREAD
     */
    private fun showWebView2(webView: WebView) {
        if (!webView2Visible) {
            webView2Visible = true
            if (context is MainActivity) {
                context.runOnUiThread {
                    webView.visibility = android.view.View.VISIBLE
                    logi("openWebView2 WebView made visible")
                }
            }
        }
    }

    /**
     * Function called when a GET operation matching the pattern is detected
     * @param completeCall The complete GET operation URL
     * @param action The action parameter
     */
    // private fun eurekaFunction(completeCall: String, action: String) {
    //     logi("eurekaFunction called - Complete call: $completeCall, Action: $action")
        
    //     try {
    //         // Parse URL to extract parameters
    //         val url = URL(completeCall)
    //         val query = url.query
            
    //         if (query != null) {
    //             // Parse query parameters
    //             val params = query.split("&").associate { param ->
    //                 val parts = param.split("=", limit = 2)
    //                 if (parts.size == 2) {
    //                     parts[0] to URLDecoder.decode(parts[1], "UTF-8")
    //                 } else {
    //                     parts[0] to ""
    //                 }
    //             }
                
    //             // Extract qrBase64 and status parameters
    //             val base64qr = params["qrBase64"] ?: ""
    //             val status = params["status"] ?: ""
                
    //             logi("Extracted qrBase64: ${base64qr.take(50)}...") // Log first 50 chars
    //             logi("Extracted status: $status")
                
    //             // Send to JavaScript
    //             //toJS("pos.got/$completeCall")

    //             // Handle QR display based on status
    //             if (status == "1") {
    //                 // Display QR on mini screen
    //                 try {
    //                     // Use Java implementation to generate and display QR directly from text
    //                     val javaSmallScreen = SmallScreen(UniversalioApplication.getContext())
    //                     val displayResult = javaSmallScreen.generateAndDisplayQR(base64qr)
    //                     logi("Java generateAndDisplayQR result: $displayResult")
    //                 } catch (e: Exception) {
    //                     logerror("Error displaying QR on mini screen: ${e.message}")
    //                 }
    //             } else if (status == "0") {
    //                 // Only clear QR if GlobalBlock allows it
    //                 if (!GlobalBlock) {
    //                     // Hide/clear QR from mini screen and show logo again
    //                     showLogo()
    //                 } else {
    //                     showToast("QR clear blocked by GlobalBlock - QR protected")
    //                 }
    //             }
                
    //             showToast("QR Data: $status")
    //         } else {
    //             logi("No query parameters found in URL")
    //             //toJS("pos.got/$completeCall")
    //             showToast("QR showing: $action")
    //         }
            
    //     } catch (e: Exception) {
    //         logerror("Error parsing URL parameters: ${e.message}")
    //         //toJS("pos.got/$completeCall")
    //         showToast("QR showing: $action")
    //     }
    // }
    
    private fun startUsingSmallDisplay() {
        logi("startUsingSmallDisplay called")
    }
    
    fun setGlobalBlock(value: Boolean) {
        GlobalBlock = value
    }
    
    
    // private fun eurekaFunction(data: String) {
    //     logi("eurekaFunction called with: $data")
    // }
    
    private fun startHtmlContentScanner() {
        val handler = Handler(Looper.getMainLooper())
        val scanRunnable = object : Runnable {
            override fun run() {
                scanHtmlForPagadoCorrectamente()
                handler.postDelayed(this, 500) // Check every 500ms
            }
        }
        handler.post(scanRunnable)
    }
    
    private fun scanHtmlForPagadoCorrectamente() {
        try {
            if (!okToScan) {
                return // Stop scanning if okToScan is false
            }
            
            if (context is MainActivity && webView2Instance != null) {
                webView2Instance?.evaluateJavascript(
                    "(function() { return document.documentElement.outerHTML; })();"
                ) { html ->
                    val decodedHtml = html?.replace("\\", "")?.removeSurrounding("\"") ?: ""
                    if (decodedHtml.contains("confirmado correctamente")) {
                        logi("Found 'confirmado correctamente' in HTML content")
                        GlobalBlock=false
                        showLogo()
                    }
                }
            }
        } catch (e: Exception) {
            logerror("Error scanning HTML content: ${e.message}")
        }
    }

}


// end v8888.8888.8888.8888.vEureka9 phpJS next v3ok!
