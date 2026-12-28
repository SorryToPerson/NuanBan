package family.care

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.*
import java.util.Locale
import kotlin.math.abs

internal fun pauseClock(remaining: Long): String {
    val seconds = (remaining + 999) / 1000
    return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)
}

internal fun ImageView.loadAppIcon(app: VideoChoice) {
    val installed = if (app.pkg.startsWith("family.care.fixture")) null else
        runCatching { context.packageManager.getApplicationIcon(app.pkg) }.getOrNull()
    if (installed != null) setImageDrawable(installed)
    else setImageResource(if (app.title == "红果短剧") R.drawable.drama else R.drawable.play)
    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
}

class VideoManagerActivity : Activity() {
    private lateinit var list: LinearLayout
    private lateinit var count: TextView
    private lateinit var pause: Button
    private lateinit var description: TextView
    private var selected = emptyList<VideoChoice>()
    private val changes = VideoChanges { render() }
    private val tick = object : Runnable {
        override fun run() {
            refreshPause()
            pause.postDelayed(this, 1000)
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        carePage("只滑动应用").apply {
            note("选中的应用会显示在首页，只能上下滑动。微信单独设置，仍可正常聊天。", 3)
            row(action("＋  添加应用", true) {
                startActivity(Intent(this@VideoManagerActivity, VideoPickerActivity::class.java))
            }, 16)
            pause = action("") { togglePause() }
            row(pause, 10)
            description = label("", 14, muted).apply { setLineSpacing(dp(3).toFloat(), 1f) }
            row(description, 10)
            row(line().apply {
                flex(label("首页顺序", 17, ink, true))
                count = label("", 15, blue, true).apply {
                    background = shape(pale, 14)
                    pad(12, 5)
                }
                addView(count)
            }, 22)
            note("拖动三条横线排序，轻点可快速置顶。移除会隐藏入口、停止保护，保留原应用。")
            list = group()
            row(list, 12)
        }
    }

    override fun onResume() {
        super.onResume()
        changes.start(this)
        render()
        tick.run()
    }

    override fun onPause() {
        pause.removeCallbacks(tick)
        unregisterReceiver(changes)
        super.onPause()
    }

    private fun render() {
        selected = availableVideos()
        count.text = "已添加 ${selected.size} 个"
        list.removeAllViews()
        if (selected.isEmpty()) list.row(label("还没有添加应用", 16, muted).apply {
            pad(12, 24)
            gravity = Gravity.CENTER
        })
        selected.forEachIndexed { index, app ->
            val tile = line().apply {
                background = shape(Color.WHITE, 16)
                pad(8, 10)
                addView(ImageView(context).apply { loadAppIcon(app) },
                    LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginStart = dp(6) })
                flex(label(app.title, 16, ink, true).apply { maxLines = 2 }, 12)
                addView(iconButton(R.drawable.remove_app, "移除${app.title}") { remove(app) }, dp(46), dp(48))
                val handle = iconButton(R.drawable.reorder, "调整${app.title}的顺序") { reorder(index) }
                bindDrag(handle, this, index)
                handle.isEnabled = selected.size > 1
                handle.alpha = if (handle.isEnabled) 1f else .32f
                addView(handle, dp(48), dp(48))
            }
            list.row(tile)
        }
        refreshPause()
    }

    private fun remove(app: VideoChoice) {
        panel("移除${app.title}？") { dialog ->
            note("长辈首页将隐藏此应用，防误触也会停止。手机里原来的应用和数据都会保留。")
            row(action("确认移除") {
                dialog.dismiss()
                saveVideos(selected.map { it.pkg } - app.pkg)
                render()
            }.apply { setTextColor(0xffa13831.toInt()) }, 18)
            row(action("取消") { dialog.dismiss() }, 8)
        }
    }

    private fun move(from: Int, to: Int) {
        saveVideos(videoApps.move(selected.map { it.pkg }, from, to))
        render()
    }

    private fun reorder(index: Int) {
        panel("调整${selected[index].title}的顺序") { dialog ->
            if (index > 1) row(action("移到最前") { dialog.dismiss(); move(index, 0) }, 14)
            if (index > 0) row(action("上移一位") { dialog.dismiss(); move(index, index - 1) }, 14)
            if (index < selected.lastIndex)
                row(action("下移一位") { dialog.dismiss(); move(index, index + 1) }, 14)
            if (index < selected.lastIndex - 1)
                row(action("移到最后") { dialog.dismiss(); move(index, selected.lastIndex) }, 14)
        }
    }

    private fun bindDrag(handle: View, tile: View, index: Int) {
        var origin = 0f
        var dragging = false
        val slop = ViewConfiguration.get(this).scaledTouchSlop
        handle.setOnTouchListener { view, event ->
            if (!view.isEnabled) return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    origin = event.rawY
                    dragging = false
                    list.requestDisallowInterceptTouchEvent(true)
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = event.rawY - origin
                    if (dragging || abs(dy) > slop) {
                        dragging = true
                        tile.elevation = dp(5).toFloat()
                        tile.translationY = dy.coerceIn(-tile.top.toFloat(), (list.height - tile.bottom).toFloat())
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    list.requestDisallowInterceptTouchEvent(false)
                    val center = tile.y + tile.height / 2
                    tile.translationY = 0f
                    tile.elevation = 0f
                    if (event.actionMasked == MotionEvent.ACTION_UP) {
                        if (!dragging) view.performClick()
                        else {
                            val to = selected.indices.minByOrNull {
                                val child = list.getChildAt(it)
                                abs(center - child.top - child.height / 2)
                            }
                            if (to != null && to != index) move(index, to)
                        }
                    }
                }
            }
            true
        }
    }

    private fun refreshPause() {
        val left = GuardService.active?.pauseRemaining ?: 0L
        val paused = left > 0
        val hint = when {
            paused -> "现在可以正常点击。请在恢复保护后再把手机交给长辈。"
            !GuardService.connected -> "防误触服务尚未连接。请在系统无障碍设置中开启「暖伴长辈防误触」。"
            else -> "家人可以临时点按、登录或选剧，5 分钟后自动恢复保护。"
        }
        if (description.text != hint) description.text = hint
        pause.isEnabled = selected.isNotEmpty() || paused || !GuardService.connected
        pause.alpha = if (pause.isEnabled) 1f else .55f
        pause.text = when {
            paused -> "立即恢复保护   ·   ${pauseClock(left)}"
            !GuardService.connected -> "打开无障碍设置"
            else -> "临时解除保护 5 分钟"
        }
    }

    private fun togglePause() {
        val service = GuardService.active
        when {
            service == null -> openAssistSettings()
            service.pauseRemaining > 0 -> { service.restoreProtection(); refreshPause() }
            else -> panel("临时解除保护？") { dialog ->
                note("所有已添加的应用都将允许点击，包括广告和购买按钮。请由家人操作，完成后可在暖伴首页立即恢复。")
                row(action("确认解除 5 分钟", true) {
                    dialog.dismiss()
                    GuardService.active?.pauseProtection()
                    refreshPause()
                }, 18)
                row(action("取消") { dialog.dismiss() }, 9)
            }
        }
    }
}
