# Preserve @JavascriptInterface bridge methods used by the local WebView dashboard
-keepattributes JavascriptInterface
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
