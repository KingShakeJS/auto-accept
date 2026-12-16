package com.example.x5autoaccept

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.Ringtone
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlin.concurrent.thread
import java.util.concurrent.atomic.AtomicBoolean

object SoundAlertHelper {

    private val playing = AtomicBoolean(false)
    @Volatile
    private var playId: Long = 0L
    @Volatile
    private var activeRingtone: Ringtone? = null
    @Volatile
    private var activePlayer: MediaPlayer? = null
    @Volatile
    private var activeTone: ToneGenerator? = null
    @Volatile
    private var activeVibrator: Vibrator? = null

    fun playAcceptSound(context: Context) {
        val appContext = context.applicationContext
        stopSound()
        val id = System.nanoTime()
        playId = id
        playing.set(true)
        thread(name = "X5SoundAlert", isDaemon = true) {
            try {
                vibrateAccept(appContext)
                playSoundInternal(appContext, id)
            } finally {
                if (playId == id) {
                    playing.set(false)
                }
            }
        }
    }

    fun stopSound() {
        playId = System.nanoTime()
        playing.set(false)
        runCatching { activeRingtone?.takeIf { it.isPlaying }?.stop() }
        activeRingtone = null
        runCatching { activePlayer?.setOnCompletionListener(null) }
        runCatching { activePlayer?.takeIf { it.isPlaying }?.stop() }
        runCatching { activePlayer?.release() }
        activePlayer = null
        runCatching { activeTone?.release() }
        activeTone = null
        runCatching { activeVibrator?.cancel() }
        activeVibrator = null
    }

    private fun vibrateAccept(context: Context, pulse: Boolean = false) {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            manager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        } ?: return
        activeVibrator = vibrator

        val pattern = if (pulse) longArrayOf(0L, 180L, 80L, 180L) else longArrayOf(0L, 200L, 100L, 250L)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(pattern, -1)
        }
    }

    private fun isPlaying(id: Long): Boolean = playing.get() && playId == id

    private fun playSoundInternal(context: Context, id: Long) {
        val soundType = AppPrefs.getSoundType(context)
        if (soundType == AppPrefs.SOUND_TYPE_CUSTOM_URI) {
            val customUri = AppPrefs.getCustomSoundUri(context)
            if (!customUri.isNullOrBlank() && playCustomSound(context, customUri, id)) {
                return
            }
        }
        playBuiltInSound(context, soundType, id)
    }

    private fun playCustomSound(context: Context, uriString: String, id: Long): Boolean {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return false
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val ringtone = runCatching { RingtoneManager.getRingtone(context, uri) }.getOrNull()
        if (ringtone != null) {
            return runCatching {
                activeRingtone = ringtone
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    ringtone.isLooping = false
                }
                ringtone.audioAttributes = attrs
                val startedAt = System.currentTimeMillis()
                while (isPlaying(id) && System.currentTimeMillis() - startedAt < 10_000L) {
                    if (!ringtone.isPlaying) {
                        ringtone.play()
                    }
                    Thread.sleep(250L)
                }
                runCatching { if (ringtone.isPlaying) ringtone.stop() }
                if (activeRingtone === ringtone) {
                    activeRingtone = null
                }
                true
            }.getOrElse {
                runCatching { if (ringtone.isPlaying) ringtone.stop() }
                if (activeRingtone === ringtone) {
                    activeRingtone = null
                }
                false
            }
        }

        val player = MediaPlayer()
        return runCatching {
            activePlayer = player
            player.setAudioAttributes(attrs)
            player.setDataSource(context, uri)
            player.isLooping = true
            player.prepare()
            player.start()
            val startedAt = System.currentTimeMillis()
            val durationMs = player.duration.takeIf { it > 0 } ?: 10_000
            val maxMs = if (durationMs < 4_000) 10_000L else minOf(12_000L, durationMs.toLong() + 500L)
            while (isPlaying(id) && System.currentTimeMillis() - startedAt < maxMs) {
                Thread.sleep(200L)
            }
            runCatching { if (player.isPlaying) player.stop() }
            runCatching { player.release() }
            if (activePlayer === player) {
                activePlayer = null
            }
            true
        }.getOrElse {
            runCatching { player.release() }
            if (activePlayer === player) {
                activePlayer = null
            }
            false
        }
    }

    private fun playBuiltInSound(context: Context, soundType: String, id: Long) {
        val toneGen = runCatching { ToneGenerator(AudioManager.STREAM_ALARM, 100) }.getOrNull() ?: return
        activeTone = toneGen
        try {
            val tones = intArrayOf(
                ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD,
                ToneGenerator.TONE_DTMF_9,
                ToneGenerator.TONE_DTMF_5,
                ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD
            )
            val startedAt = System.currentTimeMillis()
            var index = 0
            var nextVibeAt = 0L
            while (isPlaying(id) && System.currentTimeMillis() - startedAt < 10_000L) {
                val now = System.currentTimeMillis()
                if (now >= nextVibeAt) {
                    vibrateAccept(context, pulse = true)
                    nextVibeAt = now + 1500L
                }
                toneGen.startTone(tones[index % tones.size], 320)
                Thread.sleep(400L)
                index++
            }
        } finally {
            runCatching { toneGen.release() }
            if (activeTone === toneGen) {
                activeTone = null
            }
        }
    }
}
