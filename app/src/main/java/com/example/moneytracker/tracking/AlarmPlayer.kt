// Copyright (c) 2026 gret521x-coder. All rights reserved.
// Proprietary — see LICENSE at the repository root.
package com.example.moneytracker.tracking

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import android.os.CountDownTimer
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import androidx.core.app.NotificationCompat
import com.example.moneytracker.AlarmActivity
import com.example.moneytracker.R
import com.example.moneytracker.sync.FamilySync
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Remote wake-up alarm player. Started by whoever is alive when the alarm
 * arrives (the app in foreground, or the tracker service in background).
 * Blasts the siren from 80% up to MAX alarm volume + vibration until the
 * sleeper taps I'M AWAKE (or a 3-minute timeout), then restores volume.
 *
 * Eater of Dreams mode (dedicated waker tablet): dual-stream blast (alarm +
 * media, both maxed) + 200% loudness boost past the max-volume ceiling,
 * no mercy ramp, plus a voice shouting the sleeper's name. Can be forced
 * remotely per alarm (sender's Max violence switch) even when OFF locally.
 */
object AlarmPlayer {
    private const val NOTIF_ID = 4242
    private const val TIMEOUT_MS = 180_000L
    private const val BOOST_GAIN_MB = 1000 // ~200% loudness on Eater streams

    private var player: MediaPlayer? = null
    private var player2: MediaPlayer? = null
    private var boost1: LoudnessEnhancer? = null
    private var boost2: LoudnessEnhancer? = null
    private var rampTimer: CountDownTimer? = null
    private var timeoutTimer: CountDownTimer? = null
    private var shoutTimer: CountDownTimer? = null
    private var tts: TextToSpeech? = null
    private var playingId: String? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var savedVolume = -1
    private var savedMusicVolume = -1
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private const val VOL_PREFS = "alarm_vol"
    private const val KEY_VOL_SAVED = "saved_vol"
    private const val KEY_VOL_MUSIC = "saved_vol_music"
    private const val KEY_VOL_DIRTY = "dirty"

    private fun volPrefs(ctx: Context) =
        ctx.getSharedPreferences(VOL_PREFS, Context.MODE_PRIVATE)

    /** Restore a volume left at max by a force-kill mid-alarm. */
    fun recoverUnrestoredVolume(ctx: Context) {
        val appCtx = ctx.applicationContext
        val p = volPrefs(appCtx)
        if (!p.getBoolean(KEY_VOL_DIRTY, false)) return
        val saved = p.getInt(KEY_VOL_SAVED, -1)
        val savedMusic = p.getInt(KEY_VOL_MUSIC, -1)
        if (saved >= 0 || savedMusic >= 0) {
            runCatching {
                val audio = appCtx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                if (saved >= 0) audio.setStreamVolume(AudioManager.STREAM_ALARM, saved, 0)
                if (savedMusic >= 0) audio.setStreamVolume(AudioManager.STREAM_MUSIC, savedMusic, 0)
            }
        }
        p.edit().putBoolean(KEY_VOL_DIRTY, false).apply()
    }

    private fun vibratorOf(ctx: Context): Vibrator {
        return if (Build.VERSION.SDK_INT >= 31) {
            (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            ctx.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
    }

    /** ~200% loudness boost past the max-volume ceiling. Null when unsupported. */
    private fun attachBoost(sessionId: Int): LoudnessEnhancer? = runCatching {
        LoudnessEnhancer(sessionId).apply {
            setTargetGain(BOOST_GAIN_MB)
            enabled = true
        }
    }.getOrNull()

    @Synchronized
    fun start(context: Context, alarmId: String, fromName: String, sound: String, forceEater: Boolean = false) {
        if (playingId == alarmId) return
        val appCtx = context.applicationContext
        recoverUnrestoredVolume(appCtx)
        stop(appCtx, silent = true)
        playingId = alarmId
        runCatching {
            // Screen-off armor: a sleeping CPU pauses MediaPlayer + timers.
            // PARTIAL_WAKE_LOCK keeps the blast alive; 4-min fail-safe.
            runCatching {
                val pm = appCtx.getSystemService(Context.POWER_SERVICE) as PowerManager
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MoneyTracker:alarm")
                    .apply { acquire(TIMEOUT_MS + 60_000L) }
            }
            val eater = forceEater || FamilySync.isEaterOn()
            val audio = appCtx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            savedVolume = audio.getStreamVolume(AudioManager.STREAM_ALARM)
            savedMusicVolume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
            volPrefs(appCtx).edit()
                .putInt(KEY_VOL_SAVED, savedVolume)
                .putInt(KEY_VOL_MUSIC, savedMusicVolume)
                .putBoolean(KEY_VOL_DIRTY, true)
                .apply()
            audio.setStreamVolume(
                AudioManager.STREAM_ALARM,
                audio.getStreamMaxVolume(AudioManager.STREAM_ALARM),
                0
            )
            // Music maxed too: the siren always dual-blasts (alarm + media),
            // so one muted or ROM-blocked stream can't silence the wake-up.
            audio.setStreamVolume(
                AudioManager.STREAM_MUSIC,
                audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),
                0
            )
            // Kick TikTok/YouTube off the speaker before we blast.
            runCatching {
                @Suppress("DEPRECATION")
                audio.requestAudioFocus(
                    null,
                    AudioManager.STREAM_ALARM,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE
                )
            }
            // wakeup_baby.wav: 9s infant-cry demo clip, downsampled to 22kHz mono.
            // Source: giulbia/baby_cry_detection (prediction_simulation/signal_9s.wav),
            // an academic baby-cry detection repo. Personal non-commercial family use.
            // Unknown strings fall back to siren, so old versions stay compatible.
            val res = when (sound) {
                "beeps" -> R.raw.wakeup_beeps
                "baby" -> R.raw.wakeup_baby
                else -> R.raw.wakeup_siren
            }
            // Manual setup (not MediaPlayer.create): the siren MUST play on the
            // ALARM stream, otherwise the max-volume ramp targets the wrong
            // stream and silent mode / DND would mute the wake-up.
            val mp = MediaPlayer()
            val afd = appCtx.resources.openRawResourceFd(res)
                ?: throw IllegalStateException("no sound")
            mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            mp.setWakeMode(appCtx, PowerManager.PARTIAL_WAKE_LOCK)
            mp.isLooping = true
            mp.prepare()
            runCatching { afd.close() }
            val startVol = if (eater) 1f else 0.8f
            mp.setVolume(startVol, startVol)
            mp.start()
            player = mp
            // Second siren on the MEDIA stream, always: whichever stream the
            // ROM actually lets through, the sleeper hears it.
            runCatching {
                val mp2 = MediaPlayer()
                    val afd2 = appCtx.resources.openRawResourceFd(res)
                        ?: throw IllegalStateException("no sound 2")
                    mp2.setDataSource(afd2.fileDescriptor, afd2.startOffset, afd2.length)
                    mp2.setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    mp2.setWakeMode(appCtx, PowerManager.PARTIAL_WAKE_LOCK)
                    mp2.isLooping = true
                    mp2.prepare()
                    runCatching { afd2.close() }
                    mp2.setVolume(startVol, startVol)
                    mp2.start()
                    player2 = mp2
                    if (eater) boost2 = attachBoost(mp2.audioSessionId)
                }
                // Belt + suspenders: a start() that silently no-ops gets a retry.
                runCatching { if (!mp.isPlaying) mp.start() }
                runCatching {
                    val p2 = player2
                    if (p2 != null && !p2.isPlaying) p2.start()
                }
                if (eater) {
                    // 200% loudness boost past the max-volume ceiling.
                    boost1 = attachBoost(mp.audioSessionId)
                    runCatching {
                        tts = TextToSpeech(appCtx) { status ->
                            if (status == TextToSpeech.SUCCESS) {
                                runCatching { tts?.language = java.util.Locale.US }
                            }
                        }
                        val victim = FamilySync.ownerName().substringBefore(" ")
                            .takeIf { it.isNotBlank() } ?: "sleepyhead"
                        val shout = { runCatching {
                            tts?.speak("Wake up $victim!", TextToSpeech.QUEUE_FLUSH, null, "shout")
                        } }
                        shout()
                        shoutTimer = object : CountDownTimer(TIMEOUT_MS, 20_000L) {
                            override fun onTick(millisUntilFinished: Long) { shout() }
                            override fun onFinish() {}
                        }.also { it.start() }
                    }
                } else {
                    // Ramp 80% -> 100% of max over 30s, both streams.
                    rampTimer = object : CountDownTimer(30_000L, 3_000L) {
                        var tick = 0
                        override fun onTick(millisUntilFinished: Long) {
                            tick++
                            val v = (0.8f + 0.02f * tick).coerceAtMost(1f)
                            runCatching { mp.setVolume(v, v) }
                            runCatching { player2?.setVolume(v, v) }
                        }

                        override fun onFinish() {
                            runCatching { mp.setVolume(1f, 1f) }
                            runCatching { player2?.setVolume(1f, 1f) }
                        }
                    }.also { it.start() }
                }
            runCatching {
                vibratorOf(appCtx).vibrate(
                    VibrationEffect.createWaveform(longArrayOf(0, 1000, 500), 0)
                )
            }
            val manager = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(
                NotificationChannel("alarms", "Wake-up alarms", NotificationManager.IMPORTANCE_HIGH)
            )
            val intent = Intent(appCtx, AlarmActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra("id", alarmId)
                putExtra("from", fromName)
            }
            val pending = PendingIntent.getActivity(
                appCtx, 7, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(appCtx, "alarms")
                .setContentTitle(if (forceEater) "🔥 MAX blast from $fromName" else "⏰ Wake up! Alarm from $fromName")
                .setContentText("Tap to open the dismiss screen.")
                .setSmallIcon(com.example.moneytracker.R.drawable.ic_notif_pin)
                .setContentIntent(pending)
                // Wakes the screen + launches I'M AWAKE even from screen-off.
                .setFullScreenIntent(pending, true)
                .setOngoing(true)
                .setAutoCancel(false)
                .build()
            manager.notify(NOTIF_ID, notification)
            timeoutTimer = object : CountDownTimer(TIMEOUT_MS, TIMEOUT_MS) {
                override fun onTick(millisUntilFinished: Long) {}
                override fun onFinish() {
                    val id = playingId
                    stop(appCtx)
                    if (id != null) FamilySync.markAlarmDone(id)
                }
            }.also { it.start() }
        }.onFailure {
            stop(appCtx, silent = true)
        }
    }

    @Synchronized
    fun stop(context: Context, silent: Boolean = false, ackId: String? = null) {
        val appCtx = context.applicationContext
        runCatching { rampTimer?.cancel() }
        runCatching { timeoutTimer?.cancel() }
        runCatching { shoutTimer?.cancel() }
        rampTimer = null
        timeoutTimer = null
        shoutTimer = null
        runCatching {
            boost1?.enabled = false
            boost1?.release()
        }
        boost1 = null
        runCatching {
            player?.stop()
            player?.release()
        }
        player = null
        runCatching {
            boost2?.enabled = false
            boost2?.release()
        }
        boost2 = null
        runCatching {
            player2?.stop()
            player2?.release()
        }
        player2 = null
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
        playingId = null
        runCatching { vibratorOf(appCtx).cancel() }
        runCatching {
            @Suppress("DEPRECATION")
            (appCtx.getSystemService(Context.AUDIO_SERVICE) as AudioManager)
                .abandonAudioFocus(null)
        }
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
        if (savedVolume >= 0 || savedMusicVolume >= 0) {
            runCatching {
                val audio = appCtx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                if (savedVolume >= 0) audio.setStreamVolume(AudioManager.STREAM_ALARM, savedVolume, 0)
                if (savedMusicVolume >= 0) {
                    audio.setStreamVolume(AudioManager.STREAM_MUSIC, savedMusicVolume, 0)
                }
            }
            savedVolume = -1
            savedMusicVolume = -1
        }
        runCatching {
            volPrefs(appCtx).edit().putBoolean(KEY_VOL_DIRTY, false).apply()
        }
        runCatching {
            val manager = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.cancel(NOTIF_ID)
        }
        if (!silent && ackId != null) {
            scope.launch { FamilySync.acknowledgeAlarm(ackId) }
        }
    }

    fun isPlaying(): Boolean = player != null

    /** One-line audio readout for the in-app siren test. */
    fun debugAudioState(ctx: Context): String {
        return runCatching {
            val appCtx = ctx.applicationContext
            val audio = appCtx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val ringer = when (audio.ringerMode) {
                AudioManager.RINGER_MODE_SILENT -> "silent"
                AudioManager.RINGER_MODE_VIBRATE -> "vibrate"
                else -> "normal"
            }
            val dnd = runCatching {
                val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                when (nm.currentInterruptionFilter) {
                    NotificationManager.INTERRUPTION_FILTER_ALL -> "off"
                    NotificationManager.INTERRUPTION_FILTER_ALARMS -> "alarms-only"
                    NotificationManager.INTERRUPTION_FILTER_PRIORITY -> "priority"
                    NotificationManager.INTERRUPTION_FILTER_NONE -> "total"
                    else -> "?"
                }
            }.getOrDefault("?")
            val aMax = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            val aVol = audio.getStreamVolume(AudioManager.STREAM_ALARM)
            val mMax = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val mVol = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
            val outDev = runCatching {
                if (Build.VERSION.SDK_INT < 23) "?"
                else audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).mapNotNull {
                    when (it.type) {
                        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "speaker"
                        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "earpiece"
                        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "BT"
                        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "BT-sco"
                        AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "wired"
                        AudioDeviceInfo.TYPE_HDMI, AudioDeviceInfo.TYPE_HDMI_ARC -> "hdmi"
                        AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE -> "usb"
                        AudioDeviceInfo.TYPE_HEARING_AID -> "hearing-aid"
                        else -> null
                    }
                }.distinct().take(3).joinToString("+").ifBlank { "?" }
            }.getOrDefault("?")
            "Ringer:$ringer · DND:$dnd · Out:$outDev · Alarm:$aVol/$aMax · Music:$mVol/$mMax · playing:${isPlaying()}"
        }.getOrDefault("audio unavailable")
    }

    /** One-shot system alarm sound: the differential-diagnosis beep. */
    private var sysBeep: android.media.Ringtone? = null

    fun playSystemBeep(ctx: Context) {
        runCatching { sysBeep?.stop() }
        runCatching {
            val appCtx = ctx.applicationContext
            val uri = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM)
                ?: android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION)
                ?: android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_RINGTONE)
                ?: return
            sysBeep = android.media.RingtoneManager.getRingtone(appCtx, uri)?.also { it.play() }
        }
    }

    fun stopSystemBeep() {
        runCatching { sysBeep?.stop() }
        sysBeep = null
    }
}
