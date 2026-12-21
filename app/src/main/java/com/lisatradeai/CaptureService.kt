package com.lisatradeai

import android.app.*
import android.content.pm.ServiceInfo
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.os.Handler
import android.os.HandlerThread
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import java.nio.ByteBuffer

class CaptureService : Service() {
    companion object {
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
        const val ACTION_ANALYSIS = "com.lisatradeai.ANALYSIS"
        const val EXTRA_SUMMARY = "summary"
        const val OVERLAY_STATUS_PREFIX = "OVERLAY_STATUS:"
        private const val CHANNEL = "lisa_capture"
        private const val NOTIFICATION_ID = 77
        @Volatile var isRunning: Boolean = false
            private set
        @Volatile var latestSummary: String? = null
            private set
    }
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var overlay: AnalysisOverlay? = null
    private var windowManager: WindowManager? = null
    private var lastAnalysisAt = 0L
    private var analysisThread: HandlerThread? = null

    override fun onCreate() { super.onCreate(); createNotificationChannel() }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "STOP") { stopSelf(); return START_NOT_STICKY }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIFICATION_ID, notification())
        }
        isRunning = true
        val code = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED) ?: return START_NOT_STICKY
        val data = readProjectionIntent(intent)
        if (data == null) { stopSelf(); return START_NOT_STICKY }
        val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projection = mgr.getMediaProjection(code, data)
        projection?.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { stopSelf() }
        }, null)
        startCapture()
        showOverlay()
        return START_NOT_STICKY
    }

    @Suppress("DEPRECATION")
    private fun readProjectionIntent(intent: Intent): Intent? {
        return if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        else intent.getParcelableExtra(EXTRA_RESULT_DATA)
    }

    private fun startCapture() {
        val dm = resources.displayMetrics
        val width = dm.widthPixels
        val height = dm.heightPixels
        reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        analysisThread = HandlerThread("LisaLocalChartAnalysis").also { it.start() }
        reader?.setOnImageAvailableListener({ r ->
            val now = System.currentTimeMillis()
            if (now - lastAnalysisAt < 1800) {
                r.acquireLatestImage()?.close()
                return@setOnImageAvailableListener
            }
            val image = r.acquireLatestImage() ?: return@setOnImageAvailableListener
            try {
                val plane = image.planes[0]
                val buffer = plane.buffer
                val pixelStride = plane.pixelStride
                val rowStride = plane.rowStride
                val rowPadding = rowStride - pixelStride * width
                val bitmap = Bitmap.createBitmap(width + rowPadding / pixelStride, height, Bitmap.Config.ARGB_8888)
                buffer.rewind()
                bitmap.copyPixelsFromBuffer(buffer)
                val cropped = Bitmap.createBitmap(bitmap, 0, 0, width, height)
                val result = MarketAnalysis.analyze(MarketAnalysis.detectCandles(cropped))
                overlay?.update(result)
                publishSummary(MarketAnalysis.format(result))
                bitmap.recycle()
                cropped.recycle()
                lastAnalysisAt = now
            } catch (_: Exception) {
                publishSummary("Frame received; chart pixels could not be analyzed.")
            } finally { image.close() }
        }, Handler(analysisThread!!.looper))
        virtualDisplay = projection?.createVirtualDisplay(
            "LisaTradeAI-Capture", width, height, dm.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader?.surface, null, null
        )
    }

    private fun showOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            publishOverlayStatus("Floating overlay is unavailable or blocked. Screen analysis continues; return to Lisa Trade AI to view results.")
            return
        }
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        overlay = AnalysisOverlay(this, windowManager!!)
        val type = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                   else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = 0; y = 0 }
        try {
            windowManager?.addView(overlay, params)
        } catch (_: SecurityException) {
            overlay = null
            publishOverlayStatus("Android blocked the floating overlay. Screen analysis continues; return to Lisa Trade AI to view results.")
        } catch (_: WindowManager.BadTokenException) {
            overlay = null
            publishOverlayStatus("Android could not display the floating overlay. Screen analysis continues in the app.")
        }
    }

    private fun publishSummary(summary: String) {
        latestSummary = summary
        sendBroadcast(Intent(ACTION_ANALYSIS).setPackage(packageName).putExtra(EXTRA_SUMMARY, summary))
    }

    private fun publishOverlayStatus(status: String) {
        sendBroadcast(
            Intent(ACTION_ANALYSIS)
                .setPackage(packageName)
                .putExtra(EXTRA_SUMMARY, "$OVERLAY_STATUS_PREFIX$status")
        )
    }

    private fun notification(): Notification {
        val stop = PendingIntent.getBroadcast(this, 1, Intent(this, StopCaptureReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL) else Notification.Builder(this)
        return builder.setContentTitle("Lisa Trade AI screen analysis")
            .setContentText("Capture is active on this device. Tap Stop to end.")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .addAction(Notification.Action.Builder(android.R.drawable.ic_media_pause, "Stop", stop).build())
            .setOngoing(true).build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL, "Lisa screen analysis", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        isRunning = false
        overlay?.let { try { windowManager?.removeView(it) } catch (_: Exception) {} }
        virtualDisplay?.release()
        reader?.close()
        analysisThread?.quitSafely()
        projection?.stop()
        super.onDestroy()
    }
    override fun onBind(intent: Intent?): IBinder? = null
}
