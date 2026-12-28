package family.care

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.media.*
import android.os.*
import android.view.Gravity
import android.widget.*
import java.io.File
import java.util.UUID

/** Record only while this editor is visible. Edits never overwrite a saved clip until Save. */
class ReminderActivity : Activity() {
    private val voice by lazy { intent.getBooleanExtra("voice", false) }
    private val original by lazy { reminders().find { it.id == intent.getStringExtra("id") } }
    private lateinit var id: String
    private val draft by lazy { File(cacheDir, "voice-draft-$id.m4a") }
    private val input by lazy { File(cacheDir, "voice-input-$id.m4a") }
    private var minute = 720
    private var tone = Tone.MEAL
    private var active = true
    private lateinit var time: TextView
    private lateinit var name: EditText
    private lateinit var selection: LinearLayout
    private lateinit var preview: Button
    private lateinit var record: Button
    private lateinit var load: Button
    private lateinit var save: Button
    private lateinit var status: TextView
    private var recorder: MediaRecorder? = null
    private var started = 0L
    private var playing: MediaPlayer? = null
    private var busy = false
    private var foreground = false
    private val timer = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            if (recorder == null) return
            val seconds = (SystemClock.elapsedRealtime() - started) / 1000
            if (seconds >= 30) stopRecording()
            else {
                status.text = getString(R.string.record_elapsed, seconds)
                timer.postDelayed(this, 200)
            }
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        id = original?.id ?: state?.getString("draft_id") ?: UUID.randomUUID().toString()
        minute = state?.getInt("minute") ?: original?.minute ?: 720
        tone = state?.getString("tone")?.let(Tone::valueOf) ?: original?.tone ?: Tone.MEAL
        active = state?.getBoolean("active") ?: original?.enabled ?: true
        val title = if (voice) "家人录音" else "语音提醒"
        val content = carePage((if (original == null) "添加" else "编辑") + title)
        content.apply {
            row(line().apply {
                background = surface(blue, 22)
                pad(20, 18)
                time = label(minute.clockText(), 38, Color.WHITE, true)
                flex(column().apply {
                    row(label("每天播放", 14, Color.WHITE))
                    row(time, 4)
                })
                addView(label("修改时间", 15, blue, true).apply {
                    background = shape(Color.WHITE, 14)
                    pad(14, 12)
                })
                setOnClickListener {
                    stopPreview()
                    stopRecording()
                    askTime(minute) { minute = it; time.text = it.clockText() }
                }
            })
            if (voice) {
                heading("录音名称")
                name = editField("例如，女儿提醒吃晚饭", 20).apply {
                    id = R.id.record_name
                    setText(original?.name.orEmpty())
                }
                row(name, 9)
                heading("家人的声音")
                status = label("", 15, muted).apply { gravity = Gravity.CENTER }
                record = action("开始录音", true) {
                    if (recorder == null) requestRecording() else stopRecording()
                }
                load = action("从手机导入") {
                    stopPreview()
                    runCatching {
                        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT)
                            .addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*"), 9)
                    }.onFailure { tip("找不到音频选择器") }
                }
                row(group().apply {
                    pad(14, 16)
                    row(status)
                    row(line().apply { flex(record); flex(load, 8) }, 14)
                }, 9)
                note("录音最长 30 秒，离开此页会停止录音。也可导入 30 秒以内、最多 8 MB 的本地音频。")
            } else {
                heading("提醒内容")
                selection = column()
                row(selection, 4)
                tones()
            }
            preview = action("试听") {
                when {
                    !voice -> speak(Speech.PREVIEW, key = tone.name)
                    playing != null -> stopPreview()
                    else -> playDraft()
                }
            }
            row(preview, 12)
            row(group().apply {
                item(R.drawable.bell, "启用这条提醒", toggle =
                    PreferenceSwitch(context, null, active).apply { afterChange = { active = it } })
            }, 12)
            val feature = if (voice) Feature.VOICE else Feature.DAILY
            if (!enabled(feature)) note("保存后记得在上一页开启「${feature.title}」。")
            save = action("保存", true) { saveReminder() }
            row(save, 18)
            original?.let { old ->
                row(deleteButton(if (voice) "删除提醒和录音" else "删除提醒") {
                    stopRecording()
                    stopPreview()
                    updateReminder(old, remove = true)
                    finish()
                }, 6)
            }
        }
        if (voice) refresh()
    }

    private fun tones() {
        selection.removeAllViews()
        for (pair in Tone.daily.chunked(2)) {
            selection.row(line().apply {
                pair.forEachIndexed { i, choice ->
                    flex(action(choice.label, tone == choice) {
                        tone = choice
                        tones()
                    }.apply { isSelected = tone == choice }, i * 9)
                }
            }, 9)
        }
    }

    private fun saveReminder() {
        if (busy || recorder != null) return
        val label = if (voice) name.text.toString().trim().ifBlank { "家人录音" } else tone.label
        val row = Reminder(id, minute, label, if (voice) null else tone, active)
        if (active && reminders().any { it.enabled && it.id != id && it.minute == minute &&
                it.tone == row.tone && !voice }) {
            tip("这个时间已有相同提醒，请修改时间")
            return
        }
        if (voice) {
            stopPreview()
            if (!clip().exists()) { tip("请先录制或导入一段声音"); return }
            if (draft.exists() && !draft.renameTo(voiceFile(id))) {
                tip("保存录音失败，请检查手机存储空间")
                return
            }
        }
        updateReminder(row)
        if (!enabled(row.feature)) tip("已保存，请在上一页开启「${row.feature.title}」")
        finish()
    }

    private fun clip() = if (draft.exists()) draft else voiceFile(id)

    private fun refresh() {
        val recording = recorder != null
        record.isEnabled = !busy
        record.text = when {
            recording -> "停止录音"
            clip().exists() -> "重新录音"
            else -> "开始录音"
        }
        load.isEnabled = !recording && !busy
        preview.isEnabled = !recording && !busy && clip().exists()
        preview.text = if (playing == null) "试听" else "停止试听"
        save.isEnabled = !recording && !busy
        status.text = when {
            busy -> "正在读取文件…"
            recording -> "正在录音…"
            draft.exists() -> "已准备好，试听后请保存"
            clip().exists() -> "已保存录音"
            else -> "准备好后，点开始录音"
        }
    }

    private fun requestRecording() {
        stopPreview()
        if (hasPermission(Manifest.permission.RECORD_AUDIO)) startRecording()
        else requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 7)
    }

    private var pendingRecord = false

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        if (code == 7) {
            if (!hasPermission(Manifest.permission.RECORD_AUDIO)) tip("麦克风未授权，仍可导入本地音频")
            else if (foreground) startRecording() else pendingRecord = true
        }
    }

    @Suppress("DEPRECATION")
    private fun startRecording() {
        if (recorder != null || !foreground) return
        if (getSystemService(AudioManager::class.java).mode != AudioManager.MODE_NORMAL) {
            tip("通话中无法录音")
            return
        }
        try {
            CareMonitor.recording = true
            stopService(Intent(this, ClockService::class.java))
            val mic = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else MediaRecorder()
            recorder = mic
            mic.setAudioSource(MediaRecorder.AudioSource.MIC)
            mic.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mic.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mic.setAudioSamplingRate(44100)
            mic.setAudioEncodingBitRate(96000)
            mic.setOutputFile(input.absolutePath)
            mic.setMaxDuration(30_000)
            mic.setOnInfoListener { source, what, _ ->
                if (source === recorder && what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) {
                    stopRecording()
                }
            }
            mic.setOnErrorListener { _, _, _ -> stopRecording() }
            mic.prepare()
            mic.start()
            started = SystemClock.elapsedRealtime()
            refresh()
            timer.post(tick)
        } catch (_: Exception) {
            recorder?.release()
            recorder = null
            CareMonitor.recording = false
            input.delete()
            tip("录音失败，请检查麦克风是否被占用")
            refresh()
        }
    }

    private fun stopRecording() {
        val mic = recorder ?: return
        recorder = null
        timer.removeCallbacks(tick)
        runCatching { mic.stop() }
        mic.release()
        CareMonitor.recording = false
        acceptInput()
    }

    private fun acceptInput() {
        val valid = runCatching {
            val metadata = MediaMetadataRetriever()
            try {
                metadata.setDataSource(input.absolutePath)
                val duration = metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: 0
                duration in 400L..30_500L &&
                    metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes" &&
                    metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) != "yes"
            } finally { metadata.release() }
        }.getOrDefault(false)
        if (!valid || !input.renameTo(draft)) {
            input.delete()
            tip("无法使用，请选择 1 到 30 秒的语音文件或重新录制")
        }
        refresh()
    }

    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        super.onActivityResult(request, result, data)
        val uri = data?.data ?: return
        if (request != 9 || result != RESULT_OK || uri.scheme != "content") return
        busy = true
        refresh()
        Thread {
            val copied = runCatching {
                contentResolver.openInputStream(uri)!!.use { source ->
                    input.outputStream().use { dest ->
                        val chunk = ByteArray(16384)
                        var size = 0
                        while (true) {
                            val n = source.read(chunk)
                            if (n == -1) break
                            size += n
                            check(size <= 8 * 1024 * 1024)
                            dest.write(chunk, 0, n)
                        }
                    }
                }
            }.isSuccess
            runOnUiThread {
                busy = false
                if (isDestroyed || isFinishing) input.delete()
                else if (copied) acceptInput()
                else { input.delete(); tip("导入失败，请选择 8 MB 以内的音频"); refresh() }
            }
        }.start()
    }

    private fun playDraft() {
        val audio = getSystemService(AudioManager::class.java)
        if (audio.mode != AudioManager.MODE_NORMAL) { tip("请在通话结束后试听"); return }
        val gain = volume(java.time.ZonedDateTime.now()) / 100f
        if (gain == 0f || audio.getStreamVolume(AudioManager.STREAM_MUSIC) == 0) {
            tip("当前音量为零，请检查媒体音量和分时音量")
            return
        }
        runCatching {
            stopService(Intent(this, ClockService::class.java))
            val p = MediaPlayer()
            playing = p
            p.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            p.setDataSource(clip().absolutePath)
            p.setVolume(gain, gain)
            p.setOnPreparedListener { if (it === playing) it.start() }
            p.setOnCompletionListener { if (it === playing) stopPreview() }
            p.setOnErrorListener { source, _, _ ->
                if (source === playing) { stopPreview(); tip("无法播放，请换一段声音") }
                true
            }
            p.prepareAsync()
            refresh()
        }.onFailure { stopPreview(); tip("暂时无法播放") }
    }

    private fun stopPreview() {
        playing?.release()
        playing = null
        if (voice) refresh()
    }

    override fun onSaveInstanceState(state: Bundle) {
        state.putString("draft_id", id)
        state.putInt("minute", minute)
        state.putBoolean("active", active)
        state.putString("tone", tone.name)
        super.onSaveInstanceState(state)
    }

    override fun onResume() {
        super.onResume()
        foreground = true
        if (pendingRecord) { pendingRecord = false; startRecording() }
    }

    override fun onPause() {
        foreground = false
        stopRecording()
        stopPreview()
        super.onPause()
    }

    override fun onDestroy() {
        if (voice && !isChangingConfigurations) {
            draft.delete()
            if (!busy) input.delete()
        }
        super.onDestroy()
    }
}
