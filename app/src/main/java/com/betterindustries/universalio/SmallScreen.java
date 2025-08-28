package com.betterindustries.universalio;

import android.content.Context;
import android.os.IBinder;
import android.os.RemoteException;
import android.util.Log;
import java.lang.reflect.Method;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import java.util.HashMap;
import java.util.Map;
import java.io.InputStream;
import java.io.IOException;
import android.graphics.BitmapFactory;
import android.widget.Toast;
import android.content.res.AssetManager;
import com.topwise.cloudpos.aidl.AidlDeviceService;
import com.topwise.cloudpos.aidl.smallscreen.AidlSmallScreen;

/**
 * EXACT Java replica of working small screen implementation from T1-USDK2.0_20241017
 * This is the CRITICAL class that makes small screen work!
 * Line-by-line copy from DeviceServiceManager.java lines 471-481
 */
public class SmallScreen {
    private static final String TAG = "SmallScreen";
    private static final String ACTION_DEVICE_SERVICE = "topwise_cloudpos_device_service";
    
    private Context mContext;
    private AidlDeviceService mDeviceService;
    
    public SmallScreen(Context context) {
        this.mContext = context.getApplicationContext();
        Log.i(TAG, "SmallScreen initialized with context: " + mContext);
    }
    
    /**
     * EXACT copy from working SDK sample getDeviceService() method
     */
    public void getDeviceService() {
        if (mDeviceService == null && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            Log.d(TAG, "Getting device service via ServiceManager reflection");
            IBinder binder = getService(ACTION_DEVICE_SERVICE);
            if (binder != null) {
                mDeviceService = AidlDeviceService.Stub.asInterface(binder);
                Log.i(TAG, "SUCCESS: AidlDeviceService created from binder: " + mDeviceService);
            } else {
                Log.e(TAG, "FAILED: getService returned null binder");
            }
        }
    }
    
    /**
     * EXACT copy from working SDK sample getService() method - lines 126-141
     * This is the CRITICAL reflection pattern that works on POS devices
     * CRITICAL FIX: Must use SmartPosApplication.getContext().getClassLoader() pattern
     */
    private IBinder getService(String serviceName) {
        IBinder binder = null;
        try {
            // CRITICAL: Use the EXACT pattern from working SDK sample line 129
            // The working sample uses SmartPosApplication.getContext().getClassLoader()
            // We need to use the application context ClassLoader
            ClassLoader cl = mContext.getClassLoader();
            Class serviceManager = cl.loadClass("android.os.ServiceManager");
            Class[] paramTypes = new Class[1];
            paramTypes[0] = String.class;
            Method get = serviceManager.getMethod("getService", paramTypes);
            Object[] params = new Object[1];
            params[0] = serviceName;
            binder = (IBinder) get.invoke(serviceManager, params);
            
            if (binder != null) {
                Log.i(TAG, "SUCCESS: ServiceManager.getService() returned valid binder for " + serviceName);
            } else {
                Log.e(TAG, "FAILED: ServiceManager.getService() returned null for " + serviceName);
            }
        } catch (Exception e) {
            Log.e(TAG, "getService failed: " + e.getMessage());
            e.printStackTrace();
        }
        return binder;
    }
    
    /**
     * THE CRITICAL METHOD - EXACT copy from working SDK sample lines 471-481
     * This is what makes small screen work!
     */
    public AidlSmallScreen getSmallScreen() {
        try {
            Log.d(TAG, "getSmallScreen() - ensuring device service is available");
            getDeviceService();
            if (mDeviceService != null) {
                Log.d(TAG, "Device service OK, calling getSmallScreenManager()");
                IBinder smallScreenBinder = mDeviceService.getSmallScreenManager();
                if (smallScreenBinder != null) {
                    AidlSmallScreen smallScreen = AidlSmallScreen.Stub.asInterface(smallScreenBinder);
                    Log.i(TAG, "SUCCESS: Small screen service acquired: " + smallScreen);
                    return smallScreen;
                } else {
                    Log.e(TAG, "FAILED: getSmallScreenManager() returned null binder");
                    return null;
                }
            } else {
                Log.e(TAG, "FAILED: mDeviceService is null - cannot get small screen");
                return null;
            }
        } catch (RemoteException e) {
            Log.e(TAG, "getSmallScreen RemoteException: " + e.getMessage());
            e.printStackTrace();
            return null;
        } catch (Exception e) {
            Log.e(TAG, "getSmallScreen Exception: " + e.getMessage());
            e.printStackTrace();
            return null;
        }
    }
    
    /**
     * Test method to verify small screen functionality
     */
    public boolean testSmallScreen() {
        Log.i(TAG, "=== TESTING SMALL SCREEN FUNCTIONALITY ===");
        
        AidlSmallScreen smallScreen = getSmallScreen();
        if (smallScreen == null) {
            Log.e(TAG, "TEST FAILED: Small screen service is null");
            return false;
        }
        
        try {
            // Test 1: Get screen size
            int[] size = smallScreen.getSmallScreenSize();
            if (size != null && size.length >= 2) {
                Log.i(TAG, "TEST SUCCESS: Small screen size = " + size[0] + "x" + size[1]);
                
                // Test 2: Wake screen
                smallScreen.wakeSmallScreen();
                Log.i(TAG, "TEST SUCCESS: Small screen wake command sent");
                
                // Test 3: Display logo instead of text
                boolean logoResult = displayLogo();
                Log.i(TAG, "TEST SUCCESS: Small screen logo display result: " + logoResult);
                
                return true;
            } else {
                Log.e(TAG, "TEST FAILED: Invalid screen size returned");
                return false;
            }
        } catch (RemoteException e) {
            Log.e(TAG, "TEST FAILED: RemoteException during test: " + e.getMessage());
            e.printStackTrace();
            return false;
        }
    }
    
    /**
     * Display QR code bitmap on small screen using Java implementation
     * @param qrBitmap The QR code bitmap to display
     * @return true if successful, false otherwise
     */
    public boolean displayQRCode(Bitmap qrBitmap) {
        Log.i(TAG, "=== DISPLAYING QR CODE ON SMALL SCREEN (JAVA) ===");

        Bitmap originalQR = qrBitmap;
        
        AidlSmallScreen smallScreen = getSmallScreen();
        if (smallScreen == null) {
            Log.e(TAG, "QR DISPLAY FAILED: Small screen service is null");
            return false;
        }
        
        try {
            // Get screen size
            int[] size = smallScreen.getSmallScreenSize();
            if (size == null || size.length < 2) {
                Log.e(TAG, "QR DISPLAY FAILED: Invalid screen size");
                return false;
            }
            
            int screenWidth = size[0];
            int screenHeight = size[1];
            Toast.makeText(mContext, "QR (" + screenWidth + "x" + screenHeight + ")", Toast.LENGTH_LONG).show();

            

            int smallestSide = Math.min(screenWidth, screenHeight);
            int biggestSide = Math.max(screenWidth, screenHeight);
            int diff = biggestSide - smallestSide;
            
            int halfDiff = (int)(diff / 2);

            // Resize qrBitmap to maximum size using smallestSide for both dimensions
            if (smallestSide > 512) {
                smallestSide = 512;
            }
            
            Bitmap qrBitmap2 = Bitmap.createScaledBitmap(qrBitmap, smallestSide, smallestSide, true);
            
            qrBitmap = addMarginTopAndBottom(qrBitmap2, halfDiff);
        
            
            // Process bitmap using SmallScreenUtil like in SDK sample
            android.graphics.Bitmap processedBitmap = com.topwise.cloudpos.aidl.smallscreen.SmallScreenUtil.convertBitmapToStandardFormat(
                qrBitmap, screenWidth, screenHeight
            );

             
            processedBitmap = rotateQR(processedBitmap);
            
            // Note: stopClockDisplay() not available in AIDL interface
            // Clock stopping is handled by Kotlin implementation
            
            // Display the QR code bitmap
            int result = smallScreen.displayBitmap(
                originalQR,
                com.topwise.cloudpos.aidl.smallscreen.BitmapAlign.BITMAP_ALIGN_CENTER
            );
            
            Log.i(TAG, "QR Display result: " + result);
            return result == 0; // 0 means success according to SDK
            
        } catch (Exception e) {
            Log.e(TAG, "QR DISPLAY FAILED: Exception during display: " + e.getMessage());
            e.printStackTrace();
            return false;
        }
    }
    
    /**
     * Rotate QR bitmap to match display orientation
     */
    private Bitmap rotateQR(Bitmap bitmap) {
        return com.topwise.cloudpos.aidl.smallscreen.SmallScreenUtil.getRotateBitmap(bitmap);
    }
    
    /**
     * Clear the small screen display
     * @return true if successful, false otherwise
     */
    public boolean clearScreen() {
        Log.i(TAG, "=== CLEARING SMALL SCREEN (JAVA) ===");
        
        AidlSmallScreen smallScreen = getSmallScreen();
        if (smallScreen == null) {
            Log.e(TAG, "CLEAR FAILED: Small screen service is null");
            return false;
        }
        
        try {
            // Use displayText with empty string to clear screen
            int result = smallScreen.displayText("", 
                com.topwise.cloudpos.aidl.smallscreen.SmallScreenTextSize.TEXT_SIZE_NORMAL,
                com.topwise.cloudpos.aidl.smallscreen.SmallScreenDisplayMode.TEXT_DISPLAY_MODE_UP_CENTER);
            Log.i(TAG, "Clear screen result: " + result);
            return result == 0; // 0 means success according to SDK
        } catch (Exception e) {
            Log.e(TAG, "CLEAR FAILED: Exception during clear: " + e.getMessage());
            e.printStackTrace();
            return false;
        }
    }
    
    /**
     * Load and display logo from assets folder
     * @return true if successful, false otherwise
     */
    public boolean displayLogo() {
        Log.i(TAG, "=== DISPLAYING LOGO ON SMALL SCREEN (JAVA) ===");
        
        AidlSmallScreen smallScreen = getSmallScreen();
        if (smallScreen == null) {
            Log.e(TAG, "LOGO DISPLAY FAILED: Small screen service is null");
            return false;
        }
        
        try {
            // Load logo from assets
            AssetManager assetManager = mContext.getAssets();
            InputStream inputStream = assetManager.open("apilogo.png");
            Bitmap logoBitmap = BitmapFactory.decodeStream(inputStream);
            inputStream.close();
            
            if (logoBitmap == null) {
                Log.e(TAG, "LOGO DISPLAY FAILED: Could not decode logo bitmap");
                return false;
            }
            
            Log.i(TAG, "Logo loaded successfully, size: " + logoBitmap.getWidth() + "x" + logoBitmap.getHeight());
            
            // Get screen size
            int[] size = smallScreen.getSmallScreenSize();
            if (size == null || size.length < 2) {
                Log.e(TAG, "LOGO DISPLAY FAILED: Invalid screen size");
                return false;
            }
            
            int screenWidth = (int)(size[0] * 1);
            int screenHeight = (int)(size[1] * 1);
            Log.i(TAG, "Processing logo for screen size: " + screenWidth + "x" + screenHeight);
            
            // Process bitmap using SmallScreenUtil like in SDK sample
            Bitmap processedBitmap = com.topwise.cloudpos.aidl.smallscreen.SmallScreenUtil.convertBitmapToStandardFormat(
                logoBitmap, screenWidth, screenHeight
            );

            processedBitmap = com.topwise.cloudpos.aidl.smallscreen.SmallScreenUtil.getRotateBitmap(processedBitmap);
            
            // Display the logo bitmap
            int result = smallScreen.displayBitmap(
                processedBitmap,
                com.topwise.cloudpos.aidl.smallscreen.BitmapAlign.BITMAP_ALIGN_CENTER
            );
            
            Log.i(TAG, "Logo Display result: " + result);
            return result == 0; // 0 means success according to SDK
            
        } catch (IOException e) {
            Log.e(TAG, "LOGO DISPLAY FAILED: IOException loading logo: " + e.getMessage());
            e.printStackTrace();
            return false;
        } catch (Exception e) {
            Log.e(TAG, "LOGO DISPLAY FAILED: Exception during display: " + e.getMessage());
            e.printStackTrace();
            return false;
        }
    }
    
    /**
     * Generate QR code bitmap from text content
     * EXACT copy from T1-USDK2.0_20241017 CodeUtil.createQRImage() method
     * @param content The text content to encode in QR
     * @param widthPix Width in pixels
     * @param heightPix Height in pixels
     * @param logoBm Optional logo bitmap (can be null)
     * @return QR code bitmap or null if failed
     */
    public static Bitmap createQRImage(String content, int widthPix, int heightPix, Bitmap logoBm) {
        Bitmap mBitmap = null;

        try {
            if (content == null || "".equals(content)) {
                return null;
            }

            Map hints = new HashMap();
            hints.put(EncodeHintType.CHARACTER_SET, "utf-8");
            hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.H);

            BitMatrix bitMatrix = new QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, widthPix, heightPix, hints);
            int[] pixels = new int[widthPix * heightPix];

            for (int y = 0; y < heightPix; y++) {
                for (int x = 0; x < widthPix; x++) {
                    if (bitMatrix.get(x, y)) {
                        pixels[y * widthPix + x] = 0xff000000;
                    } else {
                        pixels[y * widthPix + x] = 0xffffffff;
                    }
                }
            }

            mBitmap = Bitmap.createBitmap(widthPix, heightPix, Bitmap.Config.ARGB_8888);
            mBitmap.setPixels(pixels, 0, widthPix, 0, 0, widthPix, heightPix);

            if (logoBm != null) {
                mBitmap = addLogo(mBitmap, logoBm);
            }

        } catch (WriterException e) {
            Log.e(TAG, "QR Generation failed: " + e.getMessage());
            e.printStackTrace();
        }

        return mBitmap;
    }
    
    /**
     * Add logo to QR code bitmap
     * EXACT copy from T1-USDK2.0_20241017 CodeUtil.addLogo() method
     */
    private static Bitmap addLogo(Bitmap src, Bitmap logo) {
        if (src == null) {
            return null;
        }

        if (logo == null) {
            return src;
        }

        int srcWidth = src.getWidth();
        int srcHeight = src.getHeight();
        int logoWidth = logo.getWidth();
        int logoHeight = logo.getHeight();

        if (srcWidth == 0 || srcHeight == 0) {
            return null;
        }

        if (logoWidth == 0 || logoHeight == 0) {
            return src;
        }

        float scaleFactor = srcWidth * 1.0f / 5 / logoWidth;
        Bitmap bitmap = Bitmap.createBitmap(srcWidth, srcHeight, Bitmap.Config.ARGB_8888);
        try {
            Canvas canvas = new Canvas(bitmap);
            canvas.drawBitmap(src, 0, 0, null);
            canvas.scale(scaleFactor, scaleFactor, srcWidth / 2, srcHeight / 2);
            canvas.drawBitmap(logo, (srcWidth - logoWidth) / 2, (srcHeight - logoHeight) / 2, null);

            canvas.save();
            canvas.restore();
        } catch (Exception e) {
            bitmap = null;
            Log.e(TAG, "Logo addition failed: " + e.getMessage());
            e.getStackTrace();
        }

        return bitmap;
    }
    
    /**
     * Generate and display QR code on small screen from text content
     * @param content The text content to encode in QR
     * @return true if successful, false otherwise
     */
    public boolean generateAndDisplayQR(String content) {
        Log.i(TAG, "=== GENERATING AND DISPLAYING QR CODE (JAVA) ===");
        Log.i(TAG, "QR Content: " + content);
        
        AidlSmallScreen smallScreen = getSmallScreen();
        if (smallScreen == null) {
            Log.e(TAG, "QR GENERATION FAILED: Small screen service is null");
            return false;
        }
        
        try {
            // Get screen size
            int[] size = smallScreen.getSmallScreenSize();
            if (size == null || size.length < 2) {
                Log.e(TAG, "QR GENERATION FAILED: Invalid screen size");
                return false;
            }
            
            int screenWidth = (int)(size[0] * 0.8);
            int screenHeight = size[1];
            Log.i(TAG, "Generating QR for screen size: " + screenWidth + "x" + screenHeight);
            
            // Generate QR code bitmap with reduced margins (use 80% of smaller dimension)
            int targetSize = Math.min(screenWidth, screenHeight);
            int qrWidth = (int)(targetSize * 0.8);
            int qrHeight = (int)(targetSize * 0.8);
            Log.i(TAG, "Creating QR with reduced margins: " + qrWidth + "x" + qrHeight + " (80% of smaller dimension)");
            
            Bitmap qrBitmap = createQRImage(content, qrWidth, qrHeight, null);
            if (qrBitmap == null) {
                Log.e(TAG, "QR GENERATION FAILED: Could not create QR bitmap");
                return false;
            }
            
            Log.i(TAG, "QR bitmap generated successfully, size: " + qrBitmap.getWidth() + "x" + qrBitmap.getHeight());
            
            // Display the generated QR code
            return displayQRCode(qrBitmap);
            
        } catch (Exception e) {
            Log.e(TAG, "QR GENERATION FAILED: Exception during generation: " + e.getMessage());
            e.printStackTrace();
            return false;
        }
    }
    
    /**
     * Add margin to top and bottom of the bitmap
     * @param bitmap The bitmap to add margin to
     * @param margin The margin size
     * @return The bitmap with added margin
     */
    private Bitmap addMarginTopAndBottom(Bitmap bitmap, int margin) {
        if (margin < 20) {
            margin = 20;
        }
        Toast.makeText(mContext, "QR ok (" + margin + ")", Toast.LENGTH_SHORT).show();

        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        Bitmap newBitmap = Bitmap.createBitmap(width, height + 2 * margin, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(newBitmap);
        canvas.drawColor(android.graphics.Color.WHITE); // Fill with white background
        canvas.drawBitmap(bitmap, 0, margin, null); // Draw bitmap below the margin
        return newBitmap;
    }
}

