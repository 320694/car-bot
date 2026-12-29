package com.carbot.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Build

class VolumeMonitor(
    context: Context,
    private val onVolumeChanged: () -> Unit,
    private val onThresholdCrossing: (String) -> Unit
) {
    private val appContext = context.applicationContext
    private val audio = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var previousVolume = 0
    private var wasHigh = false
    private var listening = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != VOLUME_CHANGED_ACTION) return
            if (intent.getIntExtra(EXTRA_VOLUME_STREAM_TYPE, -1) != AudioManager.STREAM_MUSIC) return

            val currentVolume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
            if (currentVolume == previousVolume) return

            val maxVolume = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            if (maxVolume <= 0) return

            val highThreshold = (maxVolume * HIGH_VOLUME_RATIO).toInt().coerceAtLeast(1)
            val lowThreshold = (maxVolume * LOW_VOLUME_RATIO).toInt()
            onVolumeChanged()

            if (currentVolume >= highThreshold && !wasHigh) {
                wasHigh = true
                onThresholdCrossing("loud")
            } else if (currentVolume <= lowThreshold && wasHigh) {
                wasHigh = false
                onThresholdCrossing("low")
            }
            previousVolume = currentVolume
        }
    }

    fun start() {
        if (listening) return
        previousVolume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val maxVolume = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        wasHigh = maxVolume > 0 && previousVolume >= (maxVolume * HIGH_VOLUME_RATIO).toInt().coerceAtLeast(1)
        val filter = IntentFilter(VOLUME_CHANGED_ACTION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            appContext.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            appContext.registerReceiver(receiver, filter)
        }
        listening = true
    }

    fun stop() {
        if (!listening) return
        listening = false
        appContext.unregisterReceiver(receiver)
    }

    private companion object {
        const val VOLUME_CHANGED_ACTION = "android.media.VOLUME_CHANGED_ACTION"
        const val EXTRA_VOLUME_STREAM_TYPE = "android.media.EXTRA_VOLUME_STREAM_TYPE"
        const val HIGH_VOLUME_RATIO = 0.72f
        const val LOW_VOLUME_RATIO = 0.28f
    }
}
