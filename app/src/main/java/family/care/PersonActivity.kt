package family.care

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.*

internal fun Context.avatar(person: Person, size: Int): ImageView {
    val file = photoFile(person.slot)
    return avatarImage(if (file.exists()) BitmapFactory.decodeFile(file.path) else null, size, person.slot)
}

private fun Context.avatarImage(bitmap: Bitmap?, size: Int, slot: Int) = ImageView(this).apply {
    clipToOutline = true
    scaleType = ImageView.ScaleType.CENTER_CROP
    background = shape(pale, size / 2)
    if (bitmap == null) {
        setImageResource(R.drawable.person)
        val colors = when (slot) {
            1 -> 0xffffe9db.toInt() to 0xffaa4d21.toInt()
            2 -> 0xffd9f3ec.toInt() to 0xff116c5b.toInt()
            else -> pale to blue
        }
        background = shape(colors.first, size / 2)
        setColorFilter(colors.second)
        pad(size / 5, size / 5)
    } else setImageBitmap(bitmap)
}

class PersonActivity : Activity() {
    private val slot by lazy { intent.getIntExtra("slot", 0) }
    private var selected: Bitmap? = null
    private var changed = false
    private lateinit var face: FrameLayout
    private lateinit var save: Button
    private lateinit var clear: Button

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val person = people().find { it.slot == slot }
        val content = carePage(if (person == null) "添加亲人" else "编辑亲人")
        val name = editField("例如，女儿", 6).apply { id = R.id.person_name; setText(person?.name) }
        val number = editField("手机或座机号码", 24).apply {
            id = R.id.person_number
            inputType = InputType.TYPE_CLASS_PHONE
            setText(person?.number)
        }
        val remark = editField("与微信通讯录逐字一致", 32).apply {
            id = R.id.person_wechat
            setText(person?.remark)
        }
        val account = editField("微信号，可选，用于二次核对", 40).apply {
            id = R.id.person_wechat_id
            setText(person?.account)
        }
        val file = photoFile(slot)
        if (file.exists()) selected = BitmapFactory.decodeFile(file.path)
        content.apply {
            face = FrameLayout(context)
            row(face, 12)
            row(action("从相册选择头像") {
                val pick = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    type = "image/*"
                    addCategory(Intent.CATEGORY_OPENABLE)
                }
                runCatching { startActivityForResult(pick, 1) }.onFailure { tip("找不到图片选择器") }
            }, 14)
            clear = action("移除头像") { changed = true; selected = null; render() }
            row(clear, 8)
            heading("怎么称呼")
            row(name, 8)
            row(line().apply {
                for (title in listOf("儿子", "女儿", "老伴", "家人")) {
                    flex(action(title) {
                        name.setText(title)
                        name.setSelection(title.length)
                    }.apply { pad(3, 6); textSize = 15f }, if (childCount == 0) 0 else 7)
                }
            }, 7)
            heading("手机拨号")
            row(number, 8)
            heading("微信语音与视频")
            row(remark, 8)
            row(account, 8)
            note("手机号与微信备注至少填一项。请在长辈微信中给亲人设一个独有的备注，并设为星标朋友。若填写微信号，资料页必须同时匹配。")
            save = action("保存", true) {
                val title = name.text.toString().trim()
                val raw = number.text.toString().trim()
                val value = CarePlan.phone(raw).orEmpty()
                val wx = remark.text.toString().trim()
                val wxId = account.text.toString().trim()
                if (title.isEmpty()) name.error = "请输入称呼"
                else if (raw.isNotEmpty() && value.isEmpty()) number.error = "请输入 7 至 15 位电话号码"
                else if (wx.isEmpty() && (value.isEmpty() || wxId.isNotEmpty())) remark.error = "请输入微信备注或提供电话号码"
                else if (wx.isNotEmpty() && !WeChatNames.valid(wx)) remark.error = "请用独有的微信备注，避开菜单名称"
                else if (wx.isNotEmpty() && people().any { it.slot != slot && it.remark == wx })
                    remark.error = "已有亲人使用这个备注"
                else {
                    if (changed) {
                        val picture = selected
                        if (picture == null) file.delete()
                        else if (runCatching {
                            val temp = photoFile(slot + 3)
                            temp.outputStream().use { check(picture.compress(Bitmap.CompressFormat.JPEG, 92, it)) }
                            check(temp.renameTo(file))
                        }.isFailure) {
                            tip("头像保存失败，请检查手机存储空间")
                            return@action
                        }
                    }
                    options.edit().putString("name_$slot", title).putString("number_$slot", value)
                        .putString("wechat_$slot", wx).putString("wechat_id_$slot", wxId)
                        .remove("wx_result_$slot").apply()
                    if (Person(slot, title, value, wx).routes(callModes).isEmpty())
                        tip("已保存，请在上一页开启相应通话方式")
                    finish()
                }
            }
            row(save, 22)
            if (person != null) row(deleteButton("删除亲人") {
                options.edit().remove("name_$slot").remove("number_$slot")
                    .remove("wechat_$slot").remove("wechat_id_$slot").remove("wx_result_$slot").apply()
                file.delete()
                finish()
            }, 8)
        }
        render()
    }

    private fun render() {
        face.removeAllViews()
        face.addView(avatarImage(selected, 120, slot), FrameLayout.LayoutParams(dp(120), dp(120), Gravity.CENTER))
        clear.visibility = if (selected == null) View.GONE else View.VISIBLE
    }

    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        super.onActivityResult(request, result, data)
        val uri = data?.data ?: return
        if (request != 1 || result != RESULT_OK || uri.scheme != "content") return
        save.isEnabled = false
        Thread {
            val bitmap = runCatching { readPicture(uri) }.getOrNull()
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                save.isEnabled = true
                if (bitmap == null) tip("无法加载这张图片，请换一张")
                else { selected = bitmap; changed = true; render() }
            }
        }.start()
    }

    private fun readPicture(uri: Uri): Bitmap {
        if (Build.VERSION.SDK_INT >= 28) {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, uri)) { decoder, info, _ ->
                val longest = maxOf(info.size.width, info.size.height)
                decoder.setTargetSampleSize((longest / 480).coerceAtLeast(1))
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, opts) }
        while (maxOf(opts.outWidth, opts.outHeight) / opts.inSampleSize.coerceAtLeast(1) > 960) {
            opts.inSampleSize = opts.inSampleSize.coerceAtLeast(1) * 2
        }
        opts.inJustDecodeBounds = false
        val bitmap = contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, opts) }!!
        val rotation = runCatching {
            contentResolver.openInputStream(uri)!!.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)
            }
        }.getOrNull()
        val angle = when (rotation) { 3 -> 180f; 6 -> 90f; 8 -> 270f; else -> return bitmap }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height,
            Matrix().apply { postRotate(angle) }, true)
    }
}
