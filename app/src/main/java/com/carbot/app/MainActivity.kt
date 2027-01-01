package com.carbot.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import org.json.JSONObject
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient

class MainActivity : Activity() {
    private lateinit var webView: WebView
    private var volumeMonitor: VolumeMonitor? = null

    private val voice by lazy {
        VoiceListener(
            this,
            { text -> webView.evaluateJavascript("handleVoice(${JSONObject.quote(text)})", null) },
            { ok -> webView.evaluateJavascript("setMicStatus($ok)", null) },
            { rms -> webView.evaluateJavascript("onAudioLevel($rms)", null) }
        )
    }
    private val motion by lazy { MotionSensor(this) { webView.evaluateJavascript(it, null) } }
    private val prefs by lazy { getSharedPreferences("carbot", MODE_PRIVATE) }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        if (!VoiceListener.enabled) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            voice.start(300)
        } else {
            setMic(false)
            webView.evaluateJavascript("setMic(false)", null)
        }
    }

    override fun onPause() {
        voice.stop()
        motion.stop()
        volumeMonitor?.stop()
        volumeMonitor = null
        super.onPause()
    }

    override fun onDestroy() {
        voice.stop()
        volumeMonitor?.stop()
        volumeMonitor = null
        super.onDestroy()
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemBars()
        fullScreen = wantsFull(intent)
        if (fullScreen) stopService(Intent(this, OverlayService::class.java))
        requestNeededPermissions()
        VoiceListener.enabled = prefs.getBoolean("mic", true)

        webView = WebView(this).apply {
            setBackgroundColor(Color.BLACK)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.setGeolocationEnabled(true)
            settings.mediaPlaybackRequiresUserGesture = false
            webChromeClient = object : WebChromeClient() {
                override fun onPermissionRequest(request: PermissionRequest) {
                    val origin = request.origin?.toString().orEmpty()
                    if (origin.startsWith("file:///android_asset/") || origin == "file://") {
                        request.grant(request.resources)
                    } else {
                        request.deny()
                    }
                }

                override fun onGeolocationPermissionsShowPrompt(
                    origin: String,
                    callback: GeolocationPermissions.Callback
                ) {
                    val allowed = origin.startsWith("file://")
                    callback.invoke(origin, allowed, false)
                }
            }
            addJavascriptInterface(
                CarBridge(this@MainActivity, ::launchWithBubble, ::setMic)
                    .also { it.reply = { code -> webView.evaluateJavascript(code, null) } },
                "CarBotNative"
            )
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) =
                    !request.url.toString().startsWith("file:///android_asset/")

                override fun onPageFinished(view: WebView, url: String) {
                    view.evaluateJavascript("setMic(${VoiceListener.enabled})", null)
                }
            }
            loadUrl("file:///android_asset/carbot.html")
        }
        setContentView(webView)
    }

    override fun onResume() {
        super.onResume()
        motion.start()
        volumeMonitor = VolumeMonitor(
            this,
            { webView.evaluateJavascript("onMediaVolumeChanged()", null) },
            { direction -> webView.evaluateJavascript("onMediaVolumeChange('$direction')", null) }
        ).also { it.start() }
        if (VoiceListener.enabled) voice.start(300)
        webView.evaluateJavascript("setMic(${VoiceListener.enabled})", null)
        hideSystemBars()
        if (fullScreen) stopService(Intent(this, OverlayService::class.java))
    }

    private var fullScreen = false

    private fun wantsFull(i: Intent) =
        i.getBooleanExtra("full", false) || i.hasCategory(Intent.CATEGORY_HOME)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        fullScreen = wantsFull(intent)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && !fullScreen && Settings.canDrawOverlays(this)) {
            startForegroundService(Intent(this, OverlayService::class.java))
            finish()
        }
    }

    fun showKeyDialog() {
        val input = android.widget.EditText(this).apply {
            hint = "מפתח Gemini API (ריק = מחיקה)"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        android.app.AlertDialog.Builder(this)
            .setTitle("הגדרות חכמות")
            .setView(input)
            .setNegativeButton("ביטול", null)
            .setPositiveButton("שמור") { _, _ ->
                val key = input.text.toString()
                Gemini.saveKey(this, key)
                Gemini.ask(this, "שלום") { result ->
                    val error = JSONObject(result).opt("error")
                    val message = if (error == null) "המפתח עובד" else "שגיאה $error"
                    runOnUiThread {
                        android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_LONG).show()
                    }
                }
            }
            .show()
    }

    private fun hideSystemBars() {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                or View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        )
    }

    private fun requestNeededPermissions() {
        var perms = arrayOf(
            Manifest.permission.CALL_PHONE,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.ANSWER_PHONE_CALLS,
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (android.os.Build.VERSION.SDK_INT >= 31) perms += Manifest.permission.BLUETOOTH_CONNECT
        val missing = perms.filter {
            checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            requestPermissions(missing.toTypedArray(), 101)
        }
        if (!Settings.canDrawOverlays(this)) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        }
    }

    private fun launchWithBubble(intent: Intent) {
        // no bubble when returning to Car Bot itself
        if (intent.component?.packageName != packageName && Settings.canDrawOverlays(this)) {
            startForegroundService(Intent(this, OverlayService::class.java))
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(intent)
    }

    private fun setMic(on: Boolean) {
        VoiceListener.enabled = on
        prefs.edit().putBoolean("mic", on).apply()
        if (!on) {
            voice.stop()
        } else if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            voice.start()
        } else {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 102)
        }
    }
}
