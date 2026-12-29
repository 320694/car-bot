MainActivity · KT
package com.carbot.app
 
import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import org.json.JSONObject
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import android.webkit.GeolocationPermissions
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
 
class MainActivity : Activity() {
    private lateinit var webView: WebView
    private var musicIdx = 0
 
    private var recognizer: SpeechRecognizer? = null
    private var wantListening = false
    private var resumed = false
    private val handler = Handler(Looper.getMainLooper())
    private val restart = Runnable { listen() }
 
    private fun js(code: String) = webView.evaluateJavascript(code, null)
 
    private fun stopWithMessage(message: String) {
        wantListening = false
        releaseRecognizer()
        js("onNativeSpeechStopped(${JSONObject.quote(message)})")
    }
 
    private fun releaseRecognizer() {
        handler.removeCallbacks(restart)
        recognizer?.destroy()
        recognizer = null
    }
 
    private fun scheduleListen(delayMs: Long) {
        handler.removeCallbacks(restart)
        handler.postDelayed(restart, delayMs)
    }
 
    private fun listen() {
        if (!wantListening || !resumed) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            stopWithMessage("אין במכשיר שירות זיהוי דיבור")
            return
        }
        releaseRecognizer()
        recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onResults(results: Bundle?) {
                    val text = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                    if (text != null) js("handleVoice(${JSONObject.quote(text)})")
                    scheduleListen(300)
                }
 
                override fun onError(error: Int) {
                    when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> scheduleListen(300)
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> scheduleListen(1000)
                        else -> stopWithMessage("שגיאת זיהוי דיבור מספר $error")
                    }
                }
 
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            startListening(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "he-IL")
                    .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
            )
        }
    }
 
    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        if (!wantListening) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            scheduleListen(300)
        } else {
            stopWithMessage("אין הרשאת מיקרופון")
        }
    }
 
    override fun onPause() {
        resumed = false
        releaseRecognizer()
        super.onPause()
    }
 
    override fun onDestroy() {
        releaseRecognizer()
        super.onDestroy()
    }
 
    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemBars()
        stopService(Intent(this, OverlayService::class.java))
        requestNeededPermissions()
 
        webView = WebView(this).apply {
            setBackgroundColor(Color.BLACK)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.setGeolocationEnabled(true)
            settings.mediaPlaybackRequiresUserGesture = false
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView,
                    request: WebResourceRequest
                ): Boolean {
                    return !request.url.toString().startsWith("file:///android_asset/")
                }
            }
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
            addJavascriptInterface(CarBridge(), "CarBotNative")
            loadUrl("file:///android_asset/carbot.html")
        }
        setContentView(webView)
    }
 
    override fun onResume() {
        super.onResume()
        resumed = true
        if (wantListening) scheduleListen(300)
        hideSystemBars()
        stopService(Intent(this, OverlayService::class.java))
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
        val perms = arrayOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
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
 
    inner class CarBridge {
        private fun launchWithBubble(intent: Intent) {
            if (Settings.canDrawOverlays(this@MainActivity)) {
                val svc = Intent(this@MainActivity, OverlayService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    startForegroundService(svc)
                } else {
                    startService(svc)
                }
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
        }
 
        private fun collectMusicIntents(): List<Intent> {
            val list = mutableListOf<Intent>()
            val seen = mutableSetOf<String>()
            listOf("org.videolan.vlc", "com.spotify.music").forEach { pkg ->
                packageManager.getLaunchIntentForPackage(pkg)?.let {
                    if (seen.add(pkg)) list.add(it)
                }
            }
            val musicQuery = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MUSIC)
            packageManager.queryIntentActivities(musicQuery, 0).forEach { info ->
                val pkg = info.activityInfo.packageName
                if (seen.add(pkg)) {
                    packageManager.getLaunchIntentForPackage(pkg)?.let { list.add(it) }
                }
            }
            return list
        }
 
        @JavascriptInterface
        fun startListening() {
            runOnUiThread {
                wantListening = true
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                    listen()
                } else {
                    requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 102)
                }
            }
        }
 
        @JavascriptInterface
        fun stopListening() {
            runOnUiThread {
                wantListening = false
                releaseRecognizer()
            }
        }
 
        @JavascriptInterface
        fun openApp(pkg: String) {
            runOnUiThread {
                val launch = packageManager.getLaunchIntentForPackage(pkg)
                    ?: collectMusicIntents().firstOrNull()
                    ?: return@runOnUiThread
                launchWithBubble(launch)
            }
        }
 
        @JavascriptInterface
        fun nextMusicPlayer() {
            runOnUiThread {
                val players = collectMusicIntents()
                if (players.isEmpty()) return@runOnUiThread
                musicIdx = (musicIdx + 1) % players.size
                launchWithBubble(players[musicIdx])
            }
        }
 
        @JavascriptInterface
        fun openAppByName(rawQuery: String): Boolean {
            val clean = rawQuery.trim().lowercase()
                .removePrefix("את ")
                .removePrefix("אפליקציית ")
                .removePrefix("אפליקציה ")
                .trim()
            if (clean.isEmpty()) return false
 
            val aliases = mapOf(
                "וויז" to "waze",
                "ווייז" to "waze",
                "ספוטיפיי" to "spotify",
                "יוטיוב" to "youtube",
                "יוטוב" to "youtube",
                "וואטסאפ" to "whatsapp",
                "ווטסאפ" to "whatsapp",
                "טלגרם" to "telegram",
                "כרום" to "chrome",
                "דפדפן" to "chrome",
                "מפות" to "maps",
                "גוגל מפות" to "maps",
                "הגדרות" to "settings",
                "רדיו" to "radio",
                "בלוטוס" to "bluetooth"
            )
            val needle = aliases[clean] ?: clean
 
            val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val apps = packageManager.queryIntentActivities(launcherIntent, 0)
            val best = apps.firstOrNull { info ->
                val label = info.loadLabel(packageManager).toString().lowercase()
                val pkg = info.activityInfo.packageName.lowercase()
                label == clean || label == needle || pkg == needle
            } ?: apps.firstOrNull { info ->
                val label = info.loadLabel(packageManager).toString().lowercase()
                val pkg = info.activityInfo.packageName.lowercase()
                label.contains(clean) || label.contains(needle) || pkg.contains(needle)
            } ?: return false
 
            val targetPkg = best.activityInfo.packageName
            val launch = packageManager.getLaunchIntentForPackage(targetPkg) ?: return false
            runOnUiThread { launchWithBubble(launch) }
            return true
        }
    }
}
 
