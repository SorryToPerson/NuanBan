package family.care

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.media.*
import android.os.*
import android.widget.Toast
import java.io.ByteArrayOutputStream
import java.time.ZonedDateTime
import java.util.ArrayDeque

internal enum class Speech(val automatic: Boolean, val feature: Feature? = null) {
    TIME(false), DATE(false), PREVIEW(false), HOURLY(true), TRIAL(true),
    DAILY(true, Feature.DAILY), RECORDING(true, Feature.VOICE),
    POWER(true, Feature.POWER), REST(true, Feature.REST)
}

private data class Request(val kind: Speech, val at: Long, val key: String, val level: Int)

private fun Context.report(kind: Speech, problem: String?) {
    when {
        kind.feature != null -> logCare(kind.feature, problem ?: "播放完成")
        kind.automatic -> recordResult(kind == Speech.TRIAL, problem ?: "播放完成")
        problem != null -> Toast.makeText(this, problem, Toast.LENGTH_SHORT).show()
    }
}

internal fun Context.speak(
    kind: Speech, at: Long = System.currentTimeMillis(), key: String = "", level: Int = -1
) {
    try {
        startForegroundService(Intent(this, ClockService::class.java).setAction(kind.name)
            .putExtra("at", at).putExtra("key", key).putExtra("level", level))
    } catch (_: RuntimeException) {
        report(kind, "系统限制了后台播放")
    }
}

/** Play one message at a time. Recheck each permission, quiet mode and schedule at playback. */
class ClockService : Service() {
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }
    private val main = Handler(Looper.getMainLooper())
    private val queue = ArrayDeque<Request>()
    private var track: AudioTrack? = null
    private var player: MediaPlayer? = null
    private var focus: AudioFocusRequest? = null
    private var lock: PowerManager.WakeLock? = null
    private var speaking: Request? = null
    private var frames = 0
    private var lastId = 0
    private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val changes = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        val request = speaking ?: return@OnSharedPreferenceChangeListener
        val kind = request.kind
        val enabledKey = kind.feature?.key ?: CHIME
        if (kind.automatic && key == enabledKey && !options.getBoolean(enabledKey, false)) {
            finishSpeech("功能已关闭")
        } else if (request.level < 0 && key in listOf(Feature.VOLUME.key, DAY_AT, NIGHT_AT, DAY_LEVEL, NIGHT_LEVEL)) {
            val gain = volume(ZonedDateTime.now()) / 100f
            track?.setVolume(gain)
            player?.setVolume(gain, gain)
        }
    }

    override fun onCreate() {
        super.onCreate()
        options.registerOnSharedPreferenceChangeListener(changes)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent, flags: Int, startId: Int): Int {
        lastId = startId
        val kind = Speech.valueOf(intent.action!!)
        if (kind.automatic || speaking == null) {
            queue.add(Request(kind, intent.getLongExtra("at", 0),
                intent.getStringExtra("key").orEmpty(), intent.getIntExtra("level", -1)))
            if (speaking == null) begin()
        }
        return START_NOT_STICKY
    }

    private fun begin() {
        val request = queue.remove()
        speaking = request
        val kind = request.kind
        try {
            showNotification(kind)
            val now = ZonedDateTime.now()
            val rule = if (kind.feature?.scheduled == true) {
                activeReminders().find { it.id == request.key && it.feature == kind.feature }
            } else null
            val level = if (request.level >= 0) request.level else volume(now)
            val skip = when {
                CareMonitor.recording -> "家人正在录音"
                kind.feature != null && !enabled(kind.feature) -> "功能已关闭"
                kind.feature?.scheduled == true && rule?.minute != CarePlan.minute(now) -> "提醒已变更或过期"
                (kind == Speech.HOURLY || kind == Speech.TRIAL) && !chimeEnabled -> "整点报时已关闭"
                kind == Speech.HOURLY && !ClockPlan.due(now, request.at, hours) -> "已错过整点"
                kind.automatic && System.currentTimeMillis() - request.at !in 0L..59_999L -> "提醒已过期"
                audio.mode != AudioManager.MODE_NORMAL -> "通话或其他音频占用"
                kind.automatic && audio.ringerMode != AudioManager.RINGER_MODE_NORMAL -> "手机静音或振动"
                kind.automatic && notifications.currentInterruptionFilter !=
                    NotificationManager.INTERRUPTION_FILTER_ALL -> "手机处于勿扰模式"
                audio.getStreamVolume(AudioManager.STREAM_MUSIC) == 0 -> "媒体音量为零"
                level == 0 -> "当前时段音量为零"
                else -> null
            }
            if (skip != null) {
                finishSpeech(skip)
                return
            }
            if (!takeFocus(request)) {
                finishSpeech("其他音频占用")
                return
            }
            val gain = level.coerceIn(0, 100) / 100f
            val recording = kind == Speech.RECORDING
            val timeout = if (recording) 38_000L else 15_000L
            lock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "family.care:clock")
                .apply { acquire(timeout + 2000L) }
            main.postDelayed({ finishSpeech("播放超时") }, timeout)
            if (recording) {
                playRecording(request.key, gain)
                return
            }
            val tone = when (kind) {
                Speech.POWER -> Tone.BATTERY
                Speech.REST -> Tone.REST
                Speech.DAILY -> checkNotNull(rule?.tone)
                Speech.PREVIEW -> Tone.valueOf(request.key)
                else -> null
            }
            val files = if (tone != null) listOf("prompts/${tone.file}.pcm") else {
                val words = when (kind) {
                    Speech.DATE -> ClockWords.date(now.monthValue, now.dayOfMonth, now.dayOfWeek.value)
                    Speech.HOURLY -> ClockWords.time(now.hour, 0)
                    else -> ClockWords.time(now.hour, now.minute)
                }
                words.map { "voice/$it.pcm" }
            }
            val repeat = kind == Speech.HOURLY || kind == Speech.TRIAL
            play(files, repeat && options.getBoolean(REPEAT_CHIME, false), gain)
        } catch (_: RuntimeException) {
            finishSpeech("暂时无法播放")
        } catch (_: java.io.IOException) {
            finishSpeech("无法读取语音")
        }
    }

    private fun showNotification(kind: Speech) {
        val channel = "spoken_clock"
        notifications.createNotificationChannel(NotificationChannel(
            channel, "报时与提醒", NotificationManager.IMPORTANCE_LOW
        ).apply { setSound(null, null) })
        startForeground(37, Notification.Builder(this, channel)
            .setSmallIcon(R.drawable.clock)
            .setContentTitle(when {
                kind == Speech.DATE -> "正在播报日期"
                kind.feature != null || kind == Speech.PREVIEW -> "正在播放关怀提醒"
                else -> "正在报时"
            })
            .setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false).build())
    }

    private fun takeFocus(request: Request): Boolean {
        val audioFocus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attributes)
            .setOnAudioFocusChangeListener({ change ->
                if (change < 0 && speaking === request) {
                    queue.clear()
                    finishSpeech("播放被打断")
                }
            }, main).build()
        if (audio.requestAudioFocus(audioFocus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return false
        focus = audioFocus
        return true
    }

    private fun playRecording(id: String, gain: Float) {
        val p = MediaPlayer()
        player = p
        p.setAudioAttributes(attributes)
        p.setDataSource(voiceFile(id).absolutePath)
        p.setVolume(gain, gain)
        p.setOnPreparedListener { if (player === it) it.start() }
        p.setOnCompletionListener { if (player === it) finishSpeech(null) }
        p.setOnErrorListener { source, _, _ ->
            if (player === source) finishSpeech("录音无法播放")
            true
        }
        p.prepareAsync()
    }

    private fun play(files: List<String>, twice: Boolean, gain: Float) {
        val buffer = ByteArrayOutputStream()
        for (file in files) assets.open(file).use { it.copyTo(buffer) }
        if (twice) {
            val phrase = buffer.toByteArray()
            buffer.write(ByteArray(44_100))
            buffer.write(phrase)
        }
        val bytes = buffer.toByteArray()
        frames = bytes.size / 2
        val output = AudioTrack.Builder().setAudioAttributes(attributes)
            .setAudioFormat(AudioFormat.Builder().setSampleRate(22_050)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(bytes.size).build()
        track = output
        check(output.write(bytes, 0, bytes.size) == bytes.size)
        output.setVolume(gain)
        output.play()
        main.postDelayed(checkProgress, frames * 1000L / 22_050)
    }

    private val checkProgress = object : Runnable {
        override fun run() {
            val output = track ?: return
            if (output.playbackHeadPosition >= frames) finishSpeech(null)
            else main.postDelayed(this, 100L)
        }
    }

    private fun finishSpeech(problem: String?) {
        val request = speaking ?: return
        speaking = null
        releaseAudio()
        report(request.kind, problem)
        if (queue.isNotEmpty()) begin() else {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf(lastId)
        }
    }

    private fun releaseAudio() {
        main.removeCallbacksAndMessages(null)
        track?.release()
        track = null
        player?.release()
        player = null
        focus?.let { audio.abandonAudioFocusRequest(it) }
        focus = null
        lock?.let { if (it.isHeld) it.release() }
        lock = null
    }

    override fun onDestroy() {
        options.unregisterOnSharedPreferenceChangeListener(changes)
        releaseAudio()
        super.onDestroy()
    }
}
