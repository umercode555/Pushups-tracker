# Methods the web UI calls through window.PushrBridge.
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
