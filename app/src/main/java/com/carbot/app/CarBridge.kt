package com.carbot.app

import android.content.Context
import android.content.Intent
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
    }

    private val main = Handler(Looper.getMainLooper())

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

        @JavascriptInterface
        fun openTarget(key: String) {
            main.post {
                val browser = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER)
                val target = when (key) {
                    "waze" -> appIntent("com.waze")
                    "maps" -> appIntent("com.google.android.apps.maps")
                    "chrome" -> appIntent("com.android.chrome") ?: browser
                    "search" -> appIntent("com.google.android.googlequicksearchbox") ?: browser
                    "browser" -> browser
                    "spotify" -> appIntent("com.spotify.music")
                    "youtube" -> appIntent("com.google.android.youtube")
                    "music" -> appIntent("org.videolan.vlc") ?: collectMusicIntents().firstOrNull()
                    else -> null
                } ?: return@post
                runCatching { launch(target) }
            }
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
            main.post { launch(target) }
            return true
        }
}
