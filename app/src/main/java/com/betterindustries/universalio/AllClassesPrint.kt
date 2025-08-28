package com.betterindustries.universalio

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.util.Log
import androidx.annotation.RequiresPermission
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URL
import java.util.*

/**
 * AllClassesPrint class handles all printing operations
 * Extracted from AllClasses for better code organization
 */
class AllClassesPrint(private val context: Context) {
    
    // Bluetooth printing properties
    private var mBluetoothAdapter: BluetoothAdapter? = null
    private var mmDevice: BluetoothDevice? = null
    private var mmSocket: BluetoothSocket? = null
    private var mmOutputStream: java.io.OutputStream? = null
    private var mmInputStream: java.io.InputStream? = null
    private var stopWorker = false
    private lateinit var workerThread: Thread
    private var readBufferPosition = 0
    private val readBuffer = ByteArray(1024)
    
    // ESC/POS Commands
    companion object {
        private val CMD_LF = byteArrayOf(0x0A)
        private val CMD_FULL_CUT = byteArrayOf(0x1D, 0x56, 0x00)
    }
    
    /**
     * Print PDF from URL to Bluetooth printer
     */
    fun printerPDFBitmap(printerName: String, url: String) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                printerDocumentBluetoothPDF(printerName = printerName, url = url)
            } catch (e: Exception) {
                println("Exception: " + e.message)
            }
        }
    }
    
    /**
     * Print PDF from URL to Bluetooth printer (alternative method)
     */
    fun printerPDFBitmap2(printerName: String, url: String) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                printerDocumentBluetoothPDF2(printerName = printerName, url = url)
            } catch (e: Exception) {
                println("Exception: " + e.message)
            }
        }
    }
    
    /**
     * Print base64 image to POS printer
     */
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
    
    /**
     * Print base64 image to POS printer (alternative method)
     */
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
    
    /**
     * Send base64 image to POS printer
     */
    private suspend fun sendToPrinterPOS(base64: String, printerWidthMm: Int) {
        try {
            val bitmap = base64ToBitmap(base64)
            if (bitmap == null) {
                logerror("Failed to convert base64 to bitmap for printing")
                return
            }
            val resizedBitmap = prepareBitmapForPrinting(bitmap, printerWidthMm)
            val escPosBytes = bitmapToEscPosCommands(resizedBitmap)
            
            try {
                val commandStream = ByteArrayOutputStream()
                
                // Add 3 line feeds for spacing
                commandStream.write(CMD_LF)
                commandStream.write(CMD_LF)
                commandStream.write(CMD_LF)
                
                // Add paper cut command
                commandStream.write(CMD_FULL_CUT)
                
                val commandBytes = commandStream.toByteArray()
                
                logi("Generated printer commands for feed and cut. Implement sending via rpm.")
                
            } catch (e: Exception) {
                logerror("Error generating/sending post-print commands: ${e.message}")
            }
        } catch (e: Exception) {
            logerror("error locator automatic ${e.message}")
        }
    }
    
    /**
     * Send base64 image to POS printer (alternative method)
     */
    private suspend fun sendToPrinterPOS2(base64: String, printerWidthMm: Int) {
        try {
            val bitmap = base64ToBitmap(base64)
            if (bitmap == null) {
                logerror("Failed to convert base64 to bitmap for printing")
                return
            }
            val resizedBitmap = prepareBitmapForPrinting(bitmap, printerWidthMm)
            val escPosBytes = bitmapToEscPosCommands(resizedBitmap)
            
        } catch (e: Exception) {
            logerror("error locator automatic ${e.message}")
        }
    }
    
    /**
     * Print document via Bluetooth
     */
    @RequiresPermission(Manifest.permission.BLUETOOTH)
    fun printDocumentBluetooth(printerName: String, base64: String) {
        try {
            findBT(printerName)
            if (mmDevice == null) {
                showToast("Printer '$printerName' not found.")
                logerror("Printer '$printerName' not found.")
                return
            }
            
            openBT()
            if (mmSocket?.isConnected != true) {
                showToast("Failed to connect to printer: '$printerName'")
                logerror("Failed to connect to printer: '$printerName'")
                closeBT()
                return
            }
            
            val bitmap = base64ToBitmap(base64)
            if (bitmap == null) {
                showToast("Failed to decode base64 image.")
                logerror("Failed to decode base64 image.")
                closeBT()
                return
            }
            
            val resizedBitmap = prepareBitmapForPrinting(bitmap)
            val escPosBytes = bitmapToEscPosCommands(resizedBitmap)
            
            val printCommand = byteArrayOf(0x12)
            val combinedOutput = escPosBytes + printCommand
            
            mmOutputStream?.write(combinedOutput)
            mmOutputStream?.flush()
            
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
    
    /**
     * Print document from PDF blob via Bluetooth
     */
    suspend fun printerDocumentBluetoothPDFfromBlob(printerName: String, base64: String) {
        val LF: Byte = 0x0A
        val CUT_PAPER_3 = byteArrayOf(0x10, 0x10, 0x1B, 0x69)
        val FEED_PAPER_SHORT = byteArrayOf(0x1B, 0x64, 0x05)
        
        val bitmap = base64ToBitmap(base64) ?: return
        val resizedBitmap = prepareBitmapForPrinting(bitmap)
        val escPosBytes = bitmapToEscPosCommands(resizedBitmap)
        
        mmOutputStream?.write(escPosBytes)
        mmOutputStream?.write(byteArrayOf(LF))
        Thread.sleep(1500)
        mmOutputStream?.write(FEED_PAPER_SHORT)
        mmOutputStream?.write(CUT_PAPER_3)
    }
    
    /**
     * Print document from PDF URL via Bluetooth
     */
    suspend fun printerDocumentBluetoothPDF(printerName: String, url: String) {
        val LF: Byte = 0x0A
        val CUT_PAPER_3 = byteArrayOf(0x10, 0x10, 0x1B, 0x69)
        val FEED_PAPER_SHORT = byteArrayOf(0x1B, 0x64, 0x05)
        
        val pdfUrl = url
        val bitmap = urlToBitmap(pdfUrl) ?: return
        val resizedBitmap = prepareBitmapForPrinting(bitmap)
        val escPosBytes = bitmapToEscPosCommands(resizedBitmap)
        
        mmOutputStream?.write(escPosBytes)
        mmOutputStream?.write(byteArrayOf(LF))
        Thread.sleep(1500)
        mmOutputStream?.write(FEED_PAPER_SHORT)
        mmOutputStream?.write(CUT_PAPER_3)
    }
    
    /**
     * Print document from PDF URL via Bluetooth (alternative method)
     */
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
            
            val pdfUrl = url
            val bitmap = urlToBitmap(pdfUrl)
            if (bitmap == null) {
                showToast("Failed to load image from URL.")
                logerror("Failed to load image from URL.")
                return
            }
            
            val resizedBitmap = prepareBitmapForPrinting(bitmap)
            val escPosBytes = bitmapToEscPosCommands(resizedBitmap)
            
            val printCommand = byteArrayOf(0x12)
            val combinedOutput = escPosBytes + printCommand
            
            mmOutputStream?.write(combinedOutput)
            mmOutputStream?.flush()
            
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
    
    /**
     * Find Bluetooth printer device
     */
    @RequiresPermission(Manifest.permission.BLUETOOTH)
    private fun findBT(ipImpresora: String?) {
        mBluetoothAdapter = BluetoothAdapter.getDefaultAdapter()
        
        if (mBluetoothAdapter == null) {
            Log.w("", "No bluetooth adapter available")
            return
        }
        if (!mBluetoothAdapter!!.isEnabled) {
            val enableBtIntent = Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)
        }
        
        val pairedDevices: Set<BluetoothDevice> = mBluetoothAdapter!!.bondedDevices
        var deviceFound = false
        if (pairedDevices.isNotEmpty()) {
            for (device in pairedDevices) {
                Log.d("Bluetooth", "Checking device: ${device.name}")
                if (device.name == ipImpresora) {
                    logi("Paired -${device.name}- and dev -${device.address}-")
                    mmDevice = device
                    deviceFound = true
                    Log.d("Bluetooth", "Found device: ${device.name}")
                    break
                }
            }
        } else {
            Log.w("Bluetooth", "No paired devices found.")
        }
        
        if (!deviceFound) {
            mmDevice = null
            Log.w("Bluetooth", "Bluetooth device not found.")
        }
    }
    
    /**
     * Open Bluetooth connection
     */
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
            } catch (e: Exception) {
                Log.e("", "Error opening Bluetooth connection: ${e.message}")
                e.printStackTrace()
            }
        }
    }
    
    /**
     * Close Bluetooth connection
     */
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
    
    /**
     * Begin listening for data from Bluetooth device
     */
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
                                    handler.post { Log.d("", "Received data: $data") }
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
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
    
    /**
     * Prepare bitmap for printing by resizing and converting to monochrome
     */
    fun prepareBitmapForPrinting(bitmap: Bitmap, printerWidthMm: Int = 72): Bitmap {
        val dotsPerMm = 8
        val printerWidthPixels = printerWidthMm * dotsPerMm
        
        val aspectRatio = bitmap.height.toFloat() / bitmap.width.toFloat()
        val newHeight = (printerWidthPixels * aspectRatio).toInt()
        
        val resizedBitmap = Bitmap.createScaledBitmap(bitmap, printerWidthPixels, newHeight, true)
        
        val monochromeBitmap = Bitmap.createBitmap(
            resizedBitmap.width,
            resizedBitmap.height,
            Bitmap.Config.ARGB_8888
        )
        val canvas = Canvas(monochromeBitmap)
        val paint = Paint()
        
        for (x in 0 until resizedBitmap.width) {
            for (y in 0 until resizedBitmap.height) {
                val pixel = resizedBitmap.getPixel(x, y)
                val red = (pixel shr 16) and 0xff
                val green = (pixel shr 8) and 0xff
                val blue = pixel and 0xff
                val gray = (0.299 * red + 0.587 * green + 0.114 * blue).toInt()
                
                val newPixel = if (gray > 128) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
                monochromeBitmap.setPixel(x, y, newPixel)
            }
        }
        
        return monochromeBitmap
    }
    
    /**
     * Convert bitmap to ESC/POS commands
     */
    fun bitmapToEscPosCommands(bitmap: Bitmap): ByteArray {
        val width = bitmap.width
        val height = bitmap.height
        val commands = ByteArrayOutputStream()
        
        val widthBytes = (width + 7) / 8
        
        commands.write(0x1B)
        commands.write(0x2A)
        commands.write(33)
        commands.write(widthBytes and 0xFF)
        commands.write((widthBytes shr 8) and 0xFF)
        
        for (y in 0 until height) {
            for (x in 0 until widthBytes) {
                var slice: Byte = 0
                for (bit in 0 until 8) {
                    val pixelX = x * 8 + bit
                    if (pixelX < width) {
                        val pixel = bitmap.getPixel(pixelX, y)
                        val gray = (pixel shr 16) and 0xff
                        if (gray < 128) {
                            slice = (slice.toInt() or (1 shl (7 - bit))).toByte()
                        }
                    }
                }
                commands.write(slice.toInt())
            }
            commands.write(0x0A)
        }
        
        return commands.toByteArray()
    }
    
    /**
     * Convert base64 string to bitmap
     */
    fun base64ToBitmap(base64String: String): Bitmap? {
        return try {
            val decodedBytes = Base64.decode(base64String, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(decodedBytes, 0, decodedBytes.size)
        } catch (e: Exception) {
            logerror("Error converting base64 to bitmap: ${e.message}")
            null
        }
    }
    
    /**
     * Convert URL to bitmap
     */
    private fun urlToBitmap(url: String): Bitmap? {
        return try {
            val inputStream = URL(url).openConnection().getInputStream()
            BitmapFactory.decodeStream(inputStream)
        } catch (e: Exception) {
            logerror("Error loading bitmap from URL: ${e.message}")
            null
        }
    }
    
    // Utility functions
    private fun showToast(message: String) {
        if (context is MainActivity) {
            context.runOnUiThread {
                android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }
    
    private fun logi(message: String) {
        android.util.Log.i("AllClassesPrint", message)
    }
    
    private fun logerror(message: String) {
        android.util.Log.e("AllClassesPrint", message)
    }
}
