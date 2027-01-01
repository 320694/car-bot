package com.carbot.app

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface

class CarBridge(
    private val context: Context,
    private val launch: (Intent) -> Unit,
    private val onMic: (Boolean) -> Unit
) {
    companion object {
        private var musicIdx = 0
        private var current = "bubble"
        private var previous: String? = null

        // shared by the bubble and the full screen
        fun remember(state: String) {
            if (state != current) {
                previous = current
                current = state
            }
        }
    }

    private val main = Handler(Looper.getMainLooper())


    var reply: (String) -> Unit = {}

    @JavascriptInterface
    fun askSmart(text: String): Boolean = Gemini.ask(context, text) { result ->
        main.post { reply("onSmart(${org.json.JSONObject.quote(result)})") }
    }

    @JavascriptInterface
    fun micOn(): Boolean = VoiceListener.enabled

    @JavascriptInterface
    fun settings() {
        main.post { (context as? MainActivity)?.showKeyDialog() }
    }

    @JavascriptInterface
    fun phone(action: String, arg: String): Boolean =
        PhoneActions(context, launch).run(action, arg)

    @JavascriptInterface
    fun goBack(): Boolean {
        val target = previous ?: return false
        when {
            target == "bubble" && current != "home" -> {
                // leave the other app: show the home screen under the bubble
                remember(target)
                main.post {
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
            }
            target == "bubble" -> startBubble()
            target.startsWith("name:") -> return openAppByName(target.removePrefix("name:"))
            else -> return openTarget(target)
        }
        return true
    }

    @JavascriptInterface
    fun startBubble() {
        remember("bubble")
        main.post {
            if (!Settings.canDrawOverlays(context)) return@post
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(Intent(context, OverlayService::class.java))
            } else {
                context.startService(Intent(context, OverlayService::class.java))
            }
            if (context is android.app.Activity) context.finish()
        }
    }

    @JavascriptInterface
    fun startListening() {
        main.post { onMic(true) }
    }

    @JavascriptInterface
    fun stopListening() {
        main.post { onMic(false) }
    }

        private fun collectMusicIntents(): List<Intent> {
            val list = mutableListOf<Intent>()
            val seen = mutableSetOf<String>()
            listOf("org.videolan.vlc", "com.spotify.music").forEach { pkg ->
                context.packageManager.getLaunchIntentForPackage(pkg)?.let {
                    if (seen.add(pkg)) list.add(it)
                }
            }
            val musicQuery = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MUSIC)
            context.packageManager.queryIntentActivities(musicQuery, 0).forEach { info ->
                val pkg = info.activityInfo.packageName
                if (seen.add(pkg)) {
                    context.packageManager.getLaunchIntentForPackage(pkg)?.let { list.add(it) }
                }
            }
            return list
        }

        private fun appIntent(pkg: String): Intent? =
            context.packageManager.getLaunchIntentForPackage(pkg)

        // Finds an installed app by package name, then by the name under its icon
        private fun findApp(vararg names: String): Intent? {
            names.forEach { name -> appIntent(name)?.let { return it } }
            val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val apps = context.packageManager.queryIntentActivities(query, 0)
            names.forEach { name ->
                apps.firstOrNull {
                    it.loadLabel(context.packageManager).toString().contains(name, ignoreCase = true)
                }?.let { return appIntent(it.activityInfo.packageName) }
            }
            return null
        }

        @JavascriptInterface
        fun openTarget(key: String): Boolean {
                val target = when (key) {
                    "home" -> Intent(context, MainActivity::class.java)
                        .putExtra("full", true)
                        .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                    "settings" -> Intent(Settings.ACTION_SETTINGS)
                    "location" -> Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                    "data" -> Intent(
                        if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_INTERNET_CONNECTIVITY
                        else Settings.ACTION_DATA_ROAMING_SETTINGS
                    )
                    "waze" -> findApp("com.waze", "Waze")
                    "maps" -> findApp("com.google.android.apps.maps")
                    "osmand" -> findApp("net.osmand.plus", "net.osmand", "OsmAnd")
                    "chrome" -> findApp("com.android.chrome", "Chrome")
                    "fennec" -> findApp("org.mozilla.fennec_fdroid", "Fennec")
                    "google" -> findApp("com.google.android.googlequicksearchbox")
                    "translate" -> findApp("com.google.android.apps.translate")
                    "files" -> findApp(
                        "com.google.android.documentsui", "com.android.documentsui",
                        "com.google.android.apps.nbu.files", "קבצים", "Files"
                    )
                    "play" -> findApp("com.android.vending")
                    "fdroid" -> findApp("org.fdroid.fdroid", "F-Droid")
                    "aurora" -> findApp("com.aurora.store", "Aurora")
                    "pango" -> findApp("פנגו", "Pango")
                    "cello" -> findApp("סלופארק", "Cellopark")
                    "tiktok" -> findApp("com.zhiliaoapp.musically", "com.ss.android.ugc.trill", "TikTok")
                    "youtube" -> findApp("com.google.android.youtube")
                    "newpipe" -> findApp("org.schabi.newpipe", "NewPipe")
                    "simpmusic" -> findApp("com.maxrave.simpmusic", "SimpMusic")
                    "spotify" -> findApp("com.spotify.music")
                    "music" -> findApp("org.videolan.vlc") ?: collectMusicIntents().firstOrNull()
                    else -> null
                } ?: return false
            remember(key)
            main.post { runCatching { launch(target) } }
            return true
        }

        @JavascriptInterface
        fun openApp(pkg: String) {
            main.post {
                val target = context.packageManager.getLaunchIntentForPackage(pkg)
                    ?: collectMusicIntents().firstOrNull()
                    ?: return@post
                launch(target)
            }
        }

        @JavascriptInterface
        fun nextMusicPlayer() {
            main.post {
                val players = collectMusicIntents()
                if (players.isEmpty()) return@post
                CarBridge.musicIdx = (CarBridge.musicIdx + 1) % players.size
                launch(players[CarBridge.musicIdx])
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
            val apps = context.packageManager.queryIntentActivities(launcherIntent, 0)
            val best = apps.firstOrNull { info ->
                val label = info.loadLabel(context.packageManager).toString().lowercase()
                val pkg = info.activityInfo.packageName.lowercase()
                label == clean || label == needle || pkg == needle
            } ?: apps.firstOrNull { info ->
                val label = info.loadLabel(context.packageManager).toString().lowercase()
                val pkg = info.activityInfo.packageName.lowercase()
                label.contains(clean) || label.contains(needle) || pkg.contains(needle)
            } ?: return false

            val targetPkg = best.activityInfo.packageName
            val target = context.packageManager.getLaunchIntentForPackage(targetPkg) ?: return false
            remember("name:$rawQuery")
            main.post { launch(target) }
            return true
        }
}
