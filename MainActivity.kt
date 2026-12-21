package com.lisatradeai

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast

class MainActivity : Activity() {
    private val captureRequest = 410
    private lateinit var webView: WebView
    private var receiverRegistered = false

    private val analysisReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val summary = intent?.getStringExtra(CaptureService.EXTRA_SUMMARY) ?: "No analysis received."
            webView.evaluateJavascript("window.LisaDashboard && window.LisaDashboard.onAnalysis(${org.json.JSONObject.quote(summary)});", null)
        }
    }

    inner class AndroidBridge {
        @JavascriptInterface fun requestOverlayPermission() {
            runOnUiThread {
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                } else toast("Floating overlay permission is already enabled.")
            }
        }
        @JavascriptInterface fun startCapture() {
            runOnUiThread {
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    toast("Please enable floating overlay permission first.")
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                    return@runOnUiThread
                }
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
        @JavascriptInterface fun isCaptureActive(): Boolean = CaptureService.isRunning
        @JavascriptInterface fun setPriceAxis(topPrice: Double, bottomPrice: Double, symbol: String) {
            runOnUiThread {
                if (topPrice > bottomPrice) {
                    MarketAnalysis.setPriceAxis(topPrice, bottomPrice, symbol)
                    toast("Price axis calibrated.")
                } else {
                    toast("Top price must be greater than bottom price.")
                }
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
            webViewClient = WebViewClient()
            addJavascriptInterface(AndroidBridge(), "LisaAndroid")
            loadUrl("file:///android_asset/index.html")
        }
        setContentView(webView)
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
        if (requestCode != captureRequest) return
        if (resultCode == RESULT_OK && data != null) {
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

    override fun onDestroy() {
        webView.removeJavascriptInterface("LisaAndroid")
        webView.destroy()
        super.onDestroy()
    }
}
