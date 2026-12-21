package com.pushr.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.webkit.WebViewAssetLoader

/** Pushr: the web UI in assets/www shown full screen, with a few native services behind it. */
class MainActivity : ComponentActivity() {
    private val bg = 0xFF0F100D.toInt()
    private val host = "appassets.androidplatform.net"
    private lateinit var web: WebView
    private var pendingWebPermission: PermissionRequest? = null
    private var pendingCsv: String? = null

    private val cameraPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val req = pendingWebPermission
            pendingWebPermission = null
            if (req != null) {
                if (granted) req.grant(arrayOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE)) else req.deny()
            }
        }

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) Store.setReminderHour(this, -1)
            Notify.schedule(this)
            web.evaluateJavascript("window.onReminderChanged&&onReminderChanged()", null)
        }

    private val createCsv =
        registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
            val csv = pendingCsv
            pendingCsv = null
            if (uri != null && csv != null) {
                val ok = runCatching {
                    contentResolver.openOutputStream(uri)!!.use { it.write(csv.toByteArray()) }
                }.isSuccess
                Toast.makeText(this, if (ok) "History saved" else "Could not save the file", Toast.LENGTH_SHORT).show()
            }
        }

    /** Called from the page on a background thread. */
    inner class Bridge {
        @JavascriptInterface
        fun saveToday(total: Int) = Store.setToday(this@MainActivity, total)

        @JavascriptInterface
        fun getReminderHour(): Int = Store.reminderHour(this@MainActivity)

        @JavascriptInterface
        fun setReminderHour(hour: Int) = runOnUiThread {
            val h = if (hour in 0..23) hour else -1
            Store.setReminderHour(this@MainActivity, h)
            if (h >= 0 && Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                Notify.schedule(this@MainActivity)
            }
        }

        @JavascriptInterface
        fun keepScreenOn(on: Boolean) = runOnUiThread {
            if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }

        @JavascriptInterface
        fun exportCsv(csv: String) = runOnUiThread {
            pendingCsv = csv
            try {
                createCsv.launch("pushr-history.csv")
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(this@MainActivity, "No file app available", Toast.LENGTH_SHORT).show()
            }
        }

        @JavascriptInterface
        fun appVersion(): String = packageManager.getPackageInfo(packageName, 0).versionName ?: ""
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(bg), SystemBarStyle.dark(bg))
        super.onCreate(savedInstanceState)

        Notify.schedule(this)

        // Serves assets/ over https://appassets.androidplatform.net so the camera API gets a secure origin.
        val assetsHandler = WebViewAssetLoader.AssetsPathHandler(this)
        val loader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/") { path ->
                assetsHandler.handle(path)?.also {
                    // Module scripts and WebAssembly are rejected unless the type is exact.
                    if (path.endsWith(".mjs") || path.endsWith(".js")) it.mimeType = "text/javascript"
                    if (path.endsWith(".wasm")) it.mimeType = "application/wasm"
                }
            }
            .build()

        web = WebView(this)
        web.setBackgroundColor(bg)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.mediaPlaybackRequiresUserGesture = false
        web.settings.allowFileAccess = false
        web.settings.allowContentAccess = false
        web.addJavascriptInterface(Bridge(), "PushrBridge")

        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView, request: WebResourceRequest
            ): WebResourceResponse? = loader.shouldInterceptRequest(request.url)

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (request.url.host == host) return false
                if (request.url.scheme == "https" || request.url.scheme == "mailto") {
                    runCatching { startActivity(Intent(Intent.ACTION_VIEW, request.url)) }
                }
                return true
            }

            // If Android kills the renderer, rebuild the screen instead of crashing the app.
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                recreate()
                return true
            }
        }

        web.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) {
                runOnUiThread {
                    if (request.origin.host != host ||
                        !request.resources.contains(PermissionRequest.RESOURCE_VIDEO_CAPTURE)
                    ) {
                        request.deny()
                    } else if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.CAMERA)
                        == PackageManager.PERMISSION_GRANTED
                    ) {
                        request.grant(arrayOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE))
                    } else {
                        pendingWebPermission = request
                        cameraPermission.launch(Manifest.permission.CAMERA)
                    }
                }
            }
        }

        // Android 15+ draws edge to edge: keep the page clear of the system bars and keyboard.
        val root = FrameLayout(this)
        root.setBackgroundColor(bg)
        root.addView(web, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val b = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or
                    WindowInsetsCompat.Type.displayCutout() or
                    WindowInsetsCompat.Type.ime()
            )
            v.setPadding(b.left, b.top, b.right, b.bottom)
            WindowInsetsCompat.CONSUMED
        }
        setContentView(root)

        if (savedInstanceState == null || web.restoreState(savedInstanceState) == null) {
            web.loadUrl("https://$host/assets/www/index.html")
        }

        // Back closes a dialog or a running workout (saving it), then returns to Today, then leaves.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                web.evaluateJavascript("window.handleBack?handleBack():false") { r -> if (r != "true") finish() }
            }
        })
    }

    override fun onResume() {
        super.onResume()
        web.onResume()
    }

    override fun onPause() {
        web.onPause()
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }

    override fun onDestroy() {
        web.destroy()
        super.onDestroy()
    }
}
