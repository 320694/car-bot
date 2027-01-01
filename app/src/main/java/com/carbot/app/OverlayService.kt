package com.carbot.app

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.Manifest
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import org.json.JSONObject
import android.content.Intent
import android.graphics.Color
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

class OverlayService : Service() {
    private lateinit var wm: WindowManager
    private var container: FrameLayout? = null
    private var closeTarget: View? = null
    private var webView: WebView? = null
    private var voice: VoiceListener? = null
    private var motion: MotionSensor? = null
    private var noteBuilder: Notification.Builder? = null
    private var volumeMonitor: VolumeMonitor? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        VoiceListener.enabled = getSharedPreferences("carbot", MODE_PRIVATE)
            .getBoolean("mic", true)
        startForegroundNotice()
        showBubble()
        voice = VoiceListener(
            this,
            { text -> webView?.evaluateJavascript("handleVoice(${JSONObject.quote(text)})", null) },
            { _ -> },
            { rms -> webView?.evaluateJavascript("onAudioLevel($rms)", null) }
        ).also { if (VoiceListener.enabled) it.start(800) }
        motion = MotionSensor(this) { webView?.evaluateJavascript(it, null) }.also { it.start() }
        volumeMonitor = VolumeMonitor(
            this,
            { webView?.evaluateJavascript("onMediaVolumeChanged()", null) },
            { direction -> webView?.evaluateJavascript("onMediaVolumeChange('$direction')", null) }
        ).also { it.start() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_NOT_STICKY

    private fun turnMicOff() {
        VoiceListener.enabled = false
        getSharedPreferences("carbot", MODE_PRIVATE).edit().putBoolean("mic", false).apply()
        voice?.stop()
        noteBuilder?.let {
            getSystemService(NotificationManager::class.java)
                .notify(1, it.setContentText("פעיל מעל המסך").build())
        }
    }

    private fun turnMicOn() {
        VoiceListener.enabled = true
        getSharedPreferences("carbot", MODE_PRIVATE).edit().putBoolean("mic", true).apply()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            voice?.start()
        }
        noteBuilder?.let {
            getSystemService(NotificationManager::class.java)
                .notify(1, it.setContentText("מאזין לפקודות קוליות").build())
        }
    }

    private fun startForegroundNotice() {
        val channelId = "carbot_overlay"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(channelId, "Car Bot", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, channelId)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        noteBuilder = builder
        val note = builder
            .setContentTitle("Car Bot")
            .setContentText(if (VoiceListener.enabled) "מאזין לפקודות קוליות" else "פעיל מעל המסך")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .build()
        val micGranted =
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        var types = 0
        if (Build.VERSION.SDK_INT >= 34) types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        if (Build.VERSION.SDK_INT >= 30 && micGranted) types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        if (Build.VERSION.SDK_INT >= 30 &&
            checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        ) types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        if (Build.VERSION.SDK_INT >= 30 && types != 0) {
            startForeground(1, note, types)
        } else {
            startForeground(1, note)
        }
    }

    private fun showCloseTarget(type: Int) {
        if (closeTarget != null) return

        val density = resources.displayMetrics.density
        val target = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(
                (16 * density).toInt(),
                (6 * density).toInt(),
                (16 * density).toInt(),
                (6 * density).toInt()
            )
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 20 * density
                setColor(Color.argb(220, 24, 24, 24))
            }
        }
        target.addView(
            TextView(this).apply {
                text = "X"
                textSize = 26f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.rgb(205, 45, 55))
                }
                contentDescription = "סגירת הבועה"
            },
            LinearLayout.LayoutParams((54 * density).toInt(), (54 * density).toInt())
        )
        target.addView(
            TextView(this).apply {
                text = "שחרר כדי לסגור"
                textSize = 14f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
            }
        )

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            (108 * density).toInt(),
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        }
        wm.addView(target, params)
        closeTarget = target
    }

    private fun hideCloseTarget() {
        closeTarget?.let { wm.removeView(it) }
        closeTarget = null
    }

    @SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
    private fun showBubble() {
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val sizePx = (130 * resources.displayMetrics.density).toInt()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 24
            y = 120
        }

        val frame = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setOval(0, 0, view.width, view.height)
                }
            }
        }

        val wv = WebView(this).apply {
            setBackgroundColor(Color.BLACK)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView,
                    request: WebResourceRequest
                ): Boolean {
                    return !request.url.toString().startsWith("file:///android_asset/")
                }
            }
            addJavascriptInterface(
                CarBridge(
                    this@OverlayService,
                    { target -> startActivity(target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) },
                    { on -> if (on) turnMicOn() else turnMicOff() }
                ).also { it.reply = { code -> webView?.evaluateJavascript(code, null) } },
                "CarBotNative"
            )
            loadUrl("file:///android_asset/carbot.html?bubble=1")
        }
        frame.addView(wv, FrameLayout.LayoutParams(sizePx, sizePx))

        val touchCatcher = View(this)
        var startX = 0
        var startY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false
        var lastTapAt = 0L
        var pendingTap: Runnable? = null
        var following = false
        // holding still makes the eyes follow the finger; moving first drags the bubble
        val hold = Runnable { following = true }
        fun look(ev: MotionEvent) {
            val x = (ev.x - sizePx / 2f) / (sizePx / 2f)
            val y = (ev.y - sizePx / 2f) / (sizePx / 2f)
            webView?.evaluateJavascript("lookAt($x,$y)", null)
        }
        touchCatcher.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x
                    startY = params.y
                    touchX = ev.rawX
                    touchY = ev.rawY
                    moved = false
                    following = false
                    touchCatcher.postDelayed(hold, 450)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (following) {
                        look(ev)
                        return@setOnTouchListener true
                    }
                    val dx = (touchX - ev.rawX).toInt()
                    val dy = (ev.rawY - touchY).toInt()
                    if (abs(dx) > 20 || abs(dy) > 20) {
                        moved = true
                        touchCatcher.removeCallbacks(hold)
                        showCloseTarget(type)
                    }
                    params.x = startX + dx
                    params.y = startY + dy
                    wm.updateViewLayout(frame, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    touchCatcher.removeCallbacks(hold)
                    webView?.evaluateJavascript("lookEnd()", null)
                    val density = resources.displayMetrics.density
                    val display = resources.displayMetrics
                    val inCloseTarget = moved &&
                        ev.rawY >= display.heightPixels - (108 * density) &&
                        abs(ev.rawX - display.widthPixels / 2f) <= 100 * density
                    hideCloseTarget()
                    if (inCloseTarget) {
                        pendingTap?.let { touchCatcher.removeCallbacks(it) }
                        pendingTap = null
                        stopSelf()
                        return@setOnTouchListener true
                    }
                    if (!moved && !following) {
                        val now = android.os.SystemClock.elapsedRealtime()
                        if (now - lastTapAt in 1..360) {
                            pendingTap?.let { touchCatcher.removeCallbacks(it) }
                            pendingTap = null
                            lastTapAt = 0L
                            val open = Intent(this, MainActivity::class.java).apply {
                                putExtra("full", true)
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                            }
                            CarBridge.remember("home")
                            startActivity(open)
                            stopSelf()
                        } else {
                            lastTapAt = now
                            val tap = Runnable { webView?.evaluateJavascript("nextTap()", null); pendingTap = null }
                            pendingTap = tap
                            touchCatcher.postDelayed(tap, 370)
                        }
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    touchCatcher.removeCallbacks(hold)
                    webView?.evaluateJavascript("lookEnd()", null)
                    hideCloseTarget()
                    true
                }
                else -> false
            }
        }
        frame.addView(touchCatcher, FrameLayout.LayoutParams(sizePx, sizePx))

        wm.addView(frame, params)
        container = frame
        webView = wv
    }

    override fun onDestroy() {
        hideCloseTarget()
        motion?.stop()
        motion = null
        voice?.stop()
        voice = null
        volumeMonitor?.stop()
        volumeMonitor = null
        container?.let { runCatching { wm.removeView(it) } }
        webView?.destroy()
        container = null
        webView = null
        super.onDestroy()
    }
}
