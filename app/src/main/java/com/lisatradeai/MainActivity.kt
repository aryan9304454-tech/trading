package com.lisatradeai

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.Executors
import kotlin.math.max

class MainActivity : Activity() {
    private val captureRequest = 410
    private val chartImageRequest = 412
    private val imageAnalysisExecutor = Executors.newSingleThreadExecutor()
    private lateinit var webView: WebView
    private var receiverRegistered = false
    @Volatile private var lastChartImageUri: Uri? = null

    private val analysisReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val summary = intent?.getStringExtra(CaptureService.EXTRA_SUMMARY) ?: "No analysis received."
            if (summary.startsWith(CaptureService.OVERLAY_STATUS_PREFIX)) {
                val status = summary.removePrefix(CaptureService.OVERLAY_STATUS_PREFIX)
                webView.evaluateJavascript(
                    "window.LisaDashboard && window.LisaDashboard.onOverlayStatus(${org.json.JSONObject.quote(status)});",
                    null
                )
            } else {
                webView.evaluateJavascript("window.LisaDashboard && window.LisaDashboard.onAnalysis(${org.json.JSONObject.quote(summary)});", null)
            }
        }
    }

    inner class AndroidBridge {
        @JavascriptInterface fun requestOverlayPermission() {
            runOnUiThread {
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle("Allow floating chart overlay")
                        .setMessage("Android requires you to enable “Display over other apps” in Settings. Lisa Trade AI cannot enable it for you. You can still analyze a selected chart image without this permission.")
                        .setNegativeButton("Not now", null)
                        .setPositiveButton("Open Settings") { _, _ -> openOverlayPermissionSettings() }
                        .show()
                } else toast("Floating overlay permission is already enabled.")
            }
        }
        @JavascriptInterface fun hasOverlayPermission(): Boolean = Settings.canDrawOverlays(this@MainActivity)
        @JavascriptInterface fun startCapture() {
            runOnUiThread {
                val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                startActivityForResult(manager.createScreenCaptureIntent(), captureRequest)
            }
        }
        @JavascriptInterface fun stopCapture() {
            runOnUiThread {
                stopService(Intent(this@MainActivity, CaptureService::class.java))
                webView.evaluateJavascript("window.LisaDashboard && window.LisaDashboard.onCaptureState(false);", null)
            }
        }
        @JavascriptInterface fun chooseChartImage() {
            runOnUiThread {
                if (CaptureService.isRunning) {
                    stopService(Intent(this@MainActivity, CaptureService::class.java))
                    webView.evaluateJavascript("window.LisaDashboard && window.LisaDashboard.onCaptureState(false);", null)
                }
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "image/*"
                }
                startActivityForResult(intent, chartImageRequest)
            }
        }
        @JavascriptInterface fun reanalyzeChart() {
            val uri = lastChartImageUri
            if (uri == null) {
                runOnUiThread { showAnalysisMessage("Choose a chart image before recalibrating.") }
            } else {
                analyzeChartImage(uri)
            }
        }
        @JavascriptInterface fun analyzeOnlineMarket(provider: String, symbol: String) {
            runOnUiThread {
                webView.evaluateJavascript(
                    "window.LisaDashboard && window.LisaDashboard.onMarketLoading(${org.json.JSONObject.quote(symbol)});",
                    null
                )
            }
            imageAnalysisExecutor.execute {
                try {
                    val snapshot = MarketDataClient.fetch(provider, symbol)
                    val result = MarketAnalysis.analyzeMarket(snapshot.candles, snapshot.currency)
                    val bars = org.json.JSONArray()
                    snapshot.candles.forEach { candle ->
                        bars.put(
                            org.json.JSONArray()
                                .put(candle.open)
                                .put(candle.high)
                                .put(candle.low)
                                .put(candle.close)
                        )
                    }
                    val summary = MarketAnalysis.formatMarket(result, snapshot)
                    runOnUiThread {
                        webView.evaluateJavascript(
                            "window.LisaDashboard && window.LisaDashboard.onMarketAnalysis(${org.json.JSONObject.quote(summary)}, ${org.json.JSONObject.quote(snapshot.symbol)}, ${org.json.JSONObject.quote(snapshot.provider)}, $bars);",
                            null
                        )
                    }
                } catch (error: IllegalArgumentException) {
                    runOnUiThread {
                        webView.evaluateJavascript(
                            "window.LisaDashboard && window.LisaDashboard.onMarketError(${org.json.JSONObject.quote(error.message ?: "Check the market and ticker inputs.")});",
                            null
                        )
                    }
                } catch (error: IOException) {
                    runOnUiThread {
                        webView.evaluateJavascript(
                            "window.LisaDashboard && window.LisaDashboard.onMarketError(${org.json.JSONObject.quote(error.message ?: "Market data could not be loaded.")});",
                            null
                        )
                    }
                } catch (error: SecurityException) {
                    runOnUiThread {
                        webView.evaluateJavascript(
                            "window.LisaDashboard && window.LisaDashboard.onMarketError(${org.json.JSONObject.quote("Network access was blocked by Android or device policy.")});",
                            null
                        )
                    }
                }
            }
        }
        @JavascriptInterface fun isCaptureActive(): Boolean = CaptureService.isRunning
        @JavascriptInterface fun setPriceAxis(topPrice: Double, bottomPrice: Double, symbol: String) {
            if (topPrice.isFinite() && bottomPrice.isFinite() && topPrice > bottomPrice) {
                MarketAnalysis.setPriceAxis(topPrice, bottomPrice, symbol)
                runOnUiThread { toast("Price axis calibrated.") }
            } else {
                runOnUiThread { toast("Top price must be greater than bottom price.") }
            }
        }
        @JavascriptInterface fun clearPriceAxis() {
            runOnUiThread {
                MarketAnalysis.clearPriceAxis()
                toast("Price axis reset to pixels.")
            }
        }
        private fun toast(s: String) = Toast.makeText(this@MainActivity, s, Toast.LENGTH_SHORT).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 411)
        }
        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = false
            settings.allowFileAccess = true
            settings.allowContentAccess = false
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String?) {
                    super.onPageFinished(view, url)
                    updateOverlayPermissionState()
                }
            }
            addJavascriptInterface(AndroidBridge(), "LisaAndroid")
            loadUrl("file:///android_asset/index.html")
        }
        setContentView(webView)
    }

    override fun onResume() {
        super.onResume()
        if (::webView.isInitialized) webView.post {
            updateOverlayPermissionState()
            webView.evaluateJavascript(
                "window.LisaDashboard && window.LisaDashboard.onCaptureState(${CaptureService.isRunning});",
                null
            )
            if (CaptureService.isRunning) {
                CaptureService.latestSummary?.let { summary ->
                    webView.evaluateJavascript(
                        "window.LisaDashboard && window.LisaDashboard.onAnalysis(${org.json.JSONObject.quote(summary)});",
                        null
                    )
                }
            }
        }
    }

    private fun updateOverlayPermissionState() {
        if (::webView.isInitialized && !isFinishing && !isDestroyed) {
            webView.evaluateJavascript(
                "window.LisaDashboard && window.LisaDashboard.onOverlayPermissionState(${Settings.canDrawOverlays(this)});",
                null
            )
        }
    }

    private fun openOverlayPermissionSettings() {
        try {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        } catch (_: ActivityNotFoundException) {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
            } catch (_: ActivityNotFoundException) {
                webView.evaluateJavascript("window.LisaDashboard && window.LisaDashboard.onOverlayPermissionUnavailable();", null)
            } catch (_: SecurityException) {
                webView.evaluateJavascript("window.LisaDashboard && window.LisaDashboard.onOverlayPermissionUnavailable();", null)
            }
        } catch (_: SecurityException) {
            webView.evaluateJavascript("window.LisaDashboard && window.LisaDashboard.onOverlayPermissionUnavailable();", null)
        }
    }

    override fun onStart() {
        super.onStart()
        if (!receiverRegistered) {
            val filter = IntentFilter(CaptureService.ACTION_ANALYSIS)
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(analysisReceiver, filter, RECEIVER_NOT_EXPORTED)
            else registerLegacyReceiver(filter)
            receiverRegistered = true
        }
    }

    @Suppress("DEPRECATION")
    private fun registerLegacyReceiver(filter: IntentFilter) { registerReceiver(analysisReceiver, filter) }

    override fun onStop() {
        if (receiverRegistered) {
            try { unregisterReceiver(analysisReceiver) } catch (_: Exception) {}
            receiverRegistered = false
        }
        super.onStop()
    }

    @Deprecated("Activity result compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == chartImageRequest) {
            val uri = if (resultCode == RESULT_OK) data?.data else null
            if (uri == null) {
                showAnalysisMessage("No chart image was selected. Nothing was read.")
                return
            }
            lastChartImageUri = uri
            analyzeChartImage(uri)
            return
        }
        if (requestCode != captureRequest) return
        if (resultCode == RESULT_OK && data != null) {
            lastChartImageUri = null
            val service = Intent(this, CaptureService::class.java).apply {
                putExtra(CaptureService.EXTRA_RESULT_CODE, resultCode)
                putExtra(CaptureService.EXTRA_RESULT_DATA, data)
            }
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(service) else startService(service)
            webView.evaluateJavascript("window.LisaDashboard && window.LisaDashboard.onCaptureState(true);", null)
        } else {
            webView.evaluateJavascript("window.LisaDashboard && window.LisaDashboard.onCaptureState(false);", null)
        }
    }

    private fun analyzeChartImage(uri: Uri) {
        runOnUiThread {
            webView.evaluateJavascript("window.LisaDashboard && window.LisaDashboard.onImageAnalysisStarted();", null)
        }
        imageAnalysisExecutor.execute {
            var bitmap: Bitmap? = null
            try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, bounds)
                } ?: throw IOException("Could not open the selected image.")
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                    throw IOException("The selected file is not a readable image.")
                }

                var sampleSize = 1
                while (max(bounds.outWidth, bounds.outHeight).toLong() / sampleSize > 2048) {
                    sampleSize *= 2
                }
                val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                val selectedBitmap = contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, options)
                } ?: throw IOException("Could not decode the selected image.")
                bitmap = selectedBitmap

                val result = MarketAnalysis.analyze(MarketAnalysis.detectCandles(selectedBitmap))
                val imageBytes = ByteArrayOutputStream()
                val encodedImage = if (selectedBitmap.compress(Bitmap.CompressFormat.JPEG, 82, imageBytes)) {
                    Base64.encodeToString(imageBytes.toByteArray(), Base64.NO_WRAP)
                } else null
                if (lastChartImageUri != uri) return@execute
                runOnUiThread {
                    val summary = if (encodedImage == null) {
                        "${MarketAnalysis.format(result)}\nChart preview could not be encoded."
                    } else {
                        MarketAnalysis.format(result)
                    }
                    showAnalysisMessage(summary, encodedImage)
                }
            } catch (_: SecurityException) {
                runOnUiThread { showAnalysisMessage("Android did not grant access to that image. Choose it again.") }
            } catch (error: IOException) {
                runOnUiThread { showAnalysisMessage(error.message ?: "The selected chart image could not be read.") }
            } finally {
                bitmap?.recycle()
            }
        }
    }

    private fun showAnalysisMessage(message: String, chartImage: String? = null) {
        webView.evaluateJavascript(
            "window.LisaDashboard && window.LisaDashboard.onAnalysis(${org.json.JSONObject.quote(message)}, ${chartImage?.let { org.json.JSONObject.quote(it) } ?: "null"});",
            null
        )
    }

    override fun onDestroy() {
        webView.removeJavascriptInterface("LisaAndroid")
        webView.destroy()
        imageAnalysisExecutor.shutdown()
        super.onDestroy()
    }
}
