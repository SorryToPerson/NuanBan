package family.care

import android.app.Activity
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.*

class VideoPickerActivity : Activity() {
    private lateinit var search: EditText
    private lateinit var results: ListView
    private lateinit var empty: TextView
    private val adapter = Candidates()
    private var all = emptyList<VideoChoice>()
    private var added = emptySet<String>()
    private var testing: VideoChoice? = null
    private var loading = false
    private var generation = 0
    private val changes = VideoChanges { load() }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        edgeToEdge()
        val margin = ((resources.configuration.screenWidthDp - 520) / 2).coerceAtLeast(18)
        val body = column().apply {
            safeArea(avoidKeyboard = true)
            row(line().apply {
                pad(margin - 12, 5)
                addView(iconButton(R.drawable.back, "返回") { finish() }, dp(48), dp(48))
                flex(label("添加应用", 21, ink, true), 4)
            })
            row(column().apply {
                pad(margin, 6)
                search = editField("搜索应用名称或包名", 120)
                row(search)
                note("点选应用后可以先试用。推荐列表仅供参考，请确认播放页支持上下滑动。")
            })
            results = ListView(context).apply {
                setPadding(dp(margin), 0, dp(margin), dp(20))
                clipToPadding = false
                isVerticalScrollBarEnabled = false
                divider = null
                adapter = this@VideoPickerActivity.adapter
                setOnItemClickListener { _, _, index, _ ->
                    val app = this@VideoPickerActivity.adapter.getItem(index)
                    if (app.pkg in added) return@setOnItemClickListener
                    getSystemService(InputMethodManager::class.java)
                        .hideSoftInputFromWindow(search.windowToken, 0)
                    choose(app)
                }
            }
            empty = label("正在读取本机应用…", 15, muted).apply { gravity = Gravity.CENTER }
            row(empty, 30)
            addView(results, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }
        setContentView(body)
        results.emptyView = empty
        search.setText(state?.getString("search").orEmpty())
        search.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(text: Editable?) { filter() }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
        })
        val pkg = state?.getString("trial")
        if (pkg != null) testing = VideoChoice(pkg, state.getString("title") ?: pkg)
    }

    override fun onSaveInstanceState(out: Bundle) {
        out.putString("search", search.text.toString())
        out.putString("trial", testing?.pkg)
        out.putString("title", testing?.title)
        super.onSaveInstanceState(out)
    }

    override fun onResume() {
        super.onResume()
        changes.start(this)
        val shown = GuardService.active?.endPreview() == true
        val app = testing
        testing = null
        load()
        if (app != null) choose(app, if (shown) "确认试用效果" else "未确认保护生效")
    }

    override fun onPause() {
        unregisterReceiver(changes)
        generation++
        super.onPause()
    }

    private fun load() {
        added = availableVideos().map { it.pkg }.toSet()
        val request = ++generation
        loading = true
        filter()
        val app = applicationContext
        Thread {
            val found = runCatching { app.videoCandidates() }.getOrNull()
            runOnUiThread {
                if (request != generation || isDestroyed || isFinishing) return@runOnUiThread
                loading = false
                all = found.orEmpty()
                filter()
                if (found == null) empty.text = "暂时无法读取应用，请检查系统的应用列表权限。"
            }
        }.start()
    }

    private fun filter() {
        val query = search.text.toString().trim()
        adapter.items = all.filter { it.title.contains(query, true) || it.pkg.contains(query, true) }
        adapter.notifyDataSetChanged()
        results.setSelection(0)
        empty.text = when {
            loading -> "正在读取本机应用…"
            query.isNotEmpty() -> "没有找到匹配的应用"
            else -> "没有可添加的应用，请检查应用列表权限。"
        }
    }

    private fun choose(app: VideoChoice, result: String? = null) {
        panel(app.title) { dialog ->
            note(app.pkg, 4)
            if (result != null) heading(result)
            note(if (result == null) "先完成应用的首次设置，确认能进入竖屏播放页。试用不会自动添加。点黄色房子回到这里。"
                else "请确认出现了黄色房子，上下能翻页，点击不会暂停。若效果不符，请先不要添加。")
            val service = GuardService.active
            val paused = (service?.pauseRemaining ?: 0L) > 0L
            val trial = when {
                service == null -> "先开启防误触再试用"
                paused -> "恢复保护并试用"
                result != null -> "再次试用"
                else -> "试用防误触"
            }
            row(action(trial, result == null) {
                if (service == null) openAssistSettings()
                else {
                    if (paused) service.restoreProtection()
                    preview(app)
                }
                dialog.dismiss()
            }, 18)
            row(action(if (result == null) "直接添加" else "确认添加到首页", result != null) {
                dialog.dismiss()
                addApp(app)
            }, 9)
            row(action("暂不添加") { dialog.dismiss() }.apply {
                background = surface(android.graphics.Color.TRANSPARENT, 12)
            }, 5)
        }
    }

    private fun preview(app: VideoChoice) {
        val intent = videoIntent(app.pkg) ?: return tip("应用已不可用")
        val service = GuardService.active
        if (service == null || !service.beginPreview(app.pkg)) return tip("请检查防误触状态")
        testing = app
        runCatching { startActivity(intent) }.onFailure {
            testing = null
            service.endPreview()
            tip("无法打开${app.title}")
        }
    }

    private fun addApp(app: VideoChoice) {
        if (videoIntent(app.pkg) == null) return tip("应用已不可用")
        val selected = availableVideos().map { it.pkg }
        val next = videoApps.add(selected, app.pkg) ?: return tip("应用已添加或不可用")
        saveVideos(next)
        tip("已添加${app.title}")
        finish()
    }

    private inner class Candidates : BaseAdapter() {
        var items = emptyList<VideoChoice>()
        override fun getCount() = items.size
        override fun getItem(position: Int) = items[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun areAllItemsEnabled() = false
        override fun isEnabled(position: Int) = getItem(position).pkg !in added
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val holder = convertView?.tag as? AppRow ?: AppRow()
            val app = getItem(position)
            val first = position == 0 || items[position - 1].recommended != app.recommended
            holder.header.visibility = if (first) View.VISIBLE else View.GONE
            holder.header.text = if (app.recommended) "推荐应用" else "其他应用"
            holder.image.loadAppIcon(app)
            holder.title.text = app.title
            holder.status.text = if (isEnabled(position)) "＋" else "已添加"
            holder.status.textSize = if (isEnabled(position)) 24f else 13f
            holder.status.setTextColor(if (isEnabled(position)) blue else muted)
            holder.tile.alpha = if (isEnabled(position)) 1f else .64f
            return holder.root
        }
    }

    private inner class AppRow {
        val header = label("", 14, muted, true).apply { pad(4, 10) }
        val image = ImageView(this@VideoPickerActivity)
        val title = label("", 16, ink, true).apply { maxLines = 2 }
        val status = label("", 14, blue).apply { gravity = Gravity.CENTER }
        val tile = line().apply {
            background = shape(android.graphics.Color.WHITE, 17)
            pad(14, 12)
            addView(image, dp(40), dp(40))
            flex(title, 12)
            addView(status, dp(56), dp(40))
        }
        val root = column().apply {
            tag = this@AppRow
            row(header)
            row(tile, 4)
        }
    }
}
