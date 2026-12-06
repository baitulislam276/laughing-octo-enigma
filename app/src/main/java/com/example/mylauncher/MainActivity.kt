package com.example.mylauncher

import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs

class MainActivity : Activity() {

    private class Item(
        val kind: String,
        val pkg: String,
        val cls: String,
        val path: String,
        var x: Float,
        var y: Float,
        var size: Int,
        var shape: Int
    )

    private class FrameView(
        ctx: Context,
        private val bmp: Bitmap,
        private val shape: Int
    ) : View(ctx) {
        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            val path = Path()
            when (shape) {
                0 -> {
                    path.moveTo(w / 2, 0f)
                    path.lineTo(w, h / 2)
                    path.lineTo(w / 2, h)
                    path.lineTo(0f, h / 2)
                    path.close()
                }
                1 -> path.addOval(RectF(0f, 0f, w, h), Path.Direction.CW)
                2 -> {
                    path.moveTo(w * 0.25f, 0f)
                    path.lineTo(w * 0.75f, 0f)
                    path.lineTo(w, h / 2)
                    path.lineTo(w * 0.75f, h)
                    path.lineTo(w * 0.25f, h)
                    path.lineTo(0f, h / 2)
                    path.close()
                }
                else -> path.addRoundRect(
                    RectF(0f, 0f, w, h), w * 0.18f, h * 0.18f, Path.Direction.CW
                )
            }
            val s = minOf(bmp.width, bmp.height)
            val src = Rect(
                (bmp.width - s) / 2, (bmp.height - s) / 2,
                (bmp.width + s) / 2, (bmp.height + s) / 2
            )
            canvas.save()
            canvas.clipPath(path)
            canvas.drawBitmap(bmp, src, RectF(0f, 0f, w, h), null)
            canvas.restore()
        }
    }

    private lateinit var drawer: GridView
    private lateinit var iconLayer: FrameLayout
    private lateinit var clockBox: LinearLayout
    private var apps: List<ResolveInfo> = emptyList()
    private var drawerApps: List<ResolveInfo> = emptyList()
    private val items = mutableListOf<Item>()
    private val hidden = HashSet<String>()
    private var locked = false
    private var iconShape = 0
    private var clockStyle = 0
    private val handler = Handler(Looper.getMainLooper())
    private var lastX = 0f
    private var lastY = 0f
    private var pendingX = 0f
    private var pendingY = 0f
    private val reqPhoto = 101
    private val prefs by lazy { getSharedPreferences("launcher", MODE_PRIVATE) }
    private val drawerAdapter = DrawerAdapter()

    private inner class DrawerAdapter : BaseAdapter() {
        override fun getCount() = drawerApps.size
        override fun getItem(position: Int) = drawerApps[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val info = drawerApps[position]
            val cell = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(4), dp(12), dp(4), dp(12))
            }
            val icon = ImageView(this@MainActivity).apply {
                setImageDrawable(info.loadIcon(packageManager))
                layoutParams = LinearLayout.LayoutParams(dp(52), dp(52))
            }
            val label = TextView(this@MainActivity).apply {
                text = info.loadLabel(packageManager)
                setTextColor(Color.WHITE)
                textSize = 12f
                maxLines = 1
                gravity = Gravity.CENTER
            }
            cell.addView(icon)
            cell.addView(label)
            return cell
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun visibleApps(): List<ResolveInfo> =
        apps.filter { !hidden.contains(it.activityInfo.packageName) }

    private fun refreshDrawer() {
        drawerApps = visibleApps()
        drawerAdapter.notifyDataSetChanged()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        hidden.addAll(prefs.getStringSet("hidden", emptySet()) ?: emptySet())
        locked = prefs.getBoolean("locked", false)
        iconShape = prefs.getInt("iconShape", 0)
        clockStyle = prefs.getInt("clockStyle", 0)

        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        apps = packageManager.queryIntentActivities(query, 0)
            .filter { it.activityInfo.packageName != packageName }
            .sortedBy { it.loadLabel(packageManager).toString().lowercase() }
        refreshDrawer()

        val root = FrameLayout(this)

        clockBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(90), dp(24), dp(24))
        }
        buildClock()

        iconLayer = FrameLayout(this)
        iconLayer.setOnTouchListener { _, e ->
            if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                lastX = e.x
                lastY = e.y
            }
            false
        }
        iconLayer.setOnLongClickListener {
            showMenu(lastX, lastY)
            true
        }

        drawer = GridView(this).apply {
            numColumns = 4
            visibility = View.GONE
            setBackgroundColor(Color.argb(235, 0, 0, 0))
            setPadding(dp(12), dp(56), dp(12), dp(96))
            clipToPadding = false
            adapter = drawerAdapter
            setOnItemClickListener { _, _, position, _ ->
                val info = drawerApps[position]
                openApp(info.activityInfo.packageName, info.activityInfo.name)
                visibility = View.GONE
            }
        }

        val button = TextView(this).apply {
            text = "সব অ্যাপ"
            textSize = 16f
            setTextColor(Color.WHITE)
            setPadding(dp(28), dp(12), dp(28), dp(12))
            setBackgroundColor(Color.argb(140, 0, 0, 0))
            setOnClickListener {
                drawer.visibility =
                    if (drawer.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            }
        }

        root.addView(clockBox)
        root.addView(iconLayer)
        root.addView(drawer)
        root.addView(
            button,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply { bottomMargin = dp(40) }
        )

        setContentView(root)

        loadItems()
        rebuildIcons()
    }

    // ---------- ঘড়ি ----------

    private fun clockText(
        size: Float,
        color: Int,
        font: Typeface,
        f12: String,
        f24: String = f12
    ): TextClock = TextClock(this).apply {
        format12Hour = f12
        format24Hour = f24
        textSize = size
        setTextColor(color)
        typeface = font
    }

    private fun buildClock() {
        clockBox.removeAllViews()
        val white = Color.WHITE
        val bold = Typeface.DEFAULT_BOLD
        val normal = Typeface.DEFAULT
        val light = Typeface.create("sans-serif-light", Typeface.NORMAL)
        val gold = Color.rgb(244, 162, 97)

        when (clockStyle) {
            1 -> {
                clockBox.addView(clockText(96f, gold, bold, "dd"))
                clockBox.addView(clockText(30f, white, bold, "EEE"))
                clockBox.addView(clockText(18f, white, normal, "MMMM"))
                clockBox.addView(clockText(22f, white, normal, "hh:mm", "HH:mm"))
            }
            2 -> {
                clockBox.addView(clockText(80f, white, light, "hh:mm", "HH:mm"))
                clockBox.addView(clockText(16f, white, normal, "EEEE, d MMMM"))
            }
            3 -> {
                clockBox.addView(clockText(64f, white, bold, "hh\nmm", "HH\nmm"))
                clockBox.addView(clockText(18f, gold, normal, "EEE, d MMM"))
            }
            else -> {
                clockBox.addView(clockText(72f, white, bold, "hh:mm", "HH:mm"))
                clockBox.addView(clockText(20f, white, normal, "EEEE, d MMMM"))
            }
        }
    }

    private fun showClockStylePicker() {
        val names: Array<CharSequence> = arrayOf("ক্লাসিক", "বড় তারিখ", "পাতলা", "স্ট্যাক করা")
        AlertDialog.Builder(this)
            .setTitle("ঘড়ির স্টাইল")
            .setItems(names) { _: DialogInterface, which: Int ->
                clockStyle = which
                savePrefs()
                buildClock()
            }
            .show()
    }

    // ---------- আইকন ও ফ্রেম ----------

    private fun loadItems() {
        val raw = prefs.getString("items", "") ?: ""
        for (line in raw.split("\n")) {
            if (line.isBlank()) continue
            val p = line.split("\t")
            if (p.size < 8) continue
            try {
                items.add(
                    Item(
                        p[0], p[1], p[2], p[3],
                        p[4].toFloat(), p[5].toFloat(),
                        p[6].toInt(), p[7].toInt()
                    )
                )
            } catch (e: Exception) {
            }
        }
    }

    private fun save() {
        val sb = StringBuilder()
        for (item in items) {
            sb.append(item.kind).append('\t')
                .append(item.pkg).append('\t')
                .append(item.cls).append('\t')
                .append(item.path).append('\t')
                .append(item.x).append('\t')
                .append(item.y).append('\t')
                .append(item.size).append('\t')
                .append(item.shape).append('\n')
        }
        prefs.edit().putString("items", sb.toString()).apply()
    }

    private fun savePrefs() {
        prefs.edit()
            .putStringSet("hidden", HashSet(hidden))
            .putBoolean("locked", locked)
            .putInt("iconShape", iconShape)
            .putInt("clockStyle", clockStyle)
            .apply()
    }

    private fun rebuildIcons() {
        iconLayer.removeAllViews()
        for (item in items) addItemView(item)
    }

    private fun addItemView(item: Item) {
        if (item.kind == "app" && hidden.contains(item.pkg)) return
        val v = createItemView(item) ?: return
        iconLayer.addView(v)
        v.x = item.x
        v.y = item.y
        attachTouch(v, item)
    }

    private fun replaceView(old: View, item: Item) {
        iconLayer.removeView(old)
        addItemView(item)
    }

    private fun createItemView(item: Item): View? {
        if (item.kind == "photo") {
            val bmp = BitmapFactory.decodeFile(item.path) ?: return null
            return FrameView(this, bmp, item.shape).apply {
                layoutParams = FrameLayout.LayoutParams(dp(item.size), dp(item.size))
            }
        }

        val ai = try {
            packageManager.getActivityInfo(ComponentName(item.pkg, item.cls), 0)
        } catch (e: Exception) {
            return null
        }

        val cell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(4), dp(4), dp(4))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        }
        val icon = ImageView(this).apply {
            setImageDrawable(ai.loadIcon(packageManager))
            layoutParams = LinearLayout.LayoutParams(dp(item.size), dp(item.size))
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    when (iconShape) {
                        1 -> outline.setOval(0, 0, view.width, view.height)
                        2 -> outline.setRect(0, 0, view.width, view.height)
                        else -> outline.setRoundRect(
                            0, 0, view.width, view.height, view.width * 0.25f
                        )
                    }
                }
            }
        }
        val label = TextView(this).apply {
            text = ai.loadLabel(packageManager)
            setTextColor(Color.WHITE)
            textSize = 12f
            maxLines = 1
            maxWidth = dp(item.size + 24)
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
            setShadowLayer(4f, 0f, 0f, Color.BLACK)
        }
        cell.addView(icon)
        cell.addView(label)
        return cell
    }

    private fun attachTouch(view: View, item: Item) {
        var downX = 0f
        var downY = 0f
        var startX = 0f
        var startY = 0f
        var dragging = false
        var moved = false
        var longPressed = false
        val slop = ViewConfiguration.get(this).scaledTouchSlop.toFloat()
        val longPress = Runnable {
            if (!moved) {
                longPressed = true
                showItemOptions(view, item)
            }
        }
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = v.x
                    startY = v.y
                    dragging = false
                    moved = false
                    longPressed = false
                    v.parent.requestDisallowInterceptTouchEvent(true)
                    handler.postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (!moved && (abs(dx) > slop || abs(dy) > slop)) {
                        moved = true
                        handler.removeCallbacks(longPress)
                        if (!locked) dragging = true
                    }
                    if (dragging) {
                        val maxX = (iconLayer.width - v.width).toFloat().coerceAtLeast(0f)
                        val maxY = (iconLayer.height - v.height).toFloat().coerceAtLeast(0f)
                        v.x = (startX + dx).coerceIn(0f, maxX)
                        v.y = (startY + dy).coerceIn(0f, maxY)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    handler.removeCallbacks(longPress)
                    if (dragging) {
                        item.x = v.x
                        item.y = v.y
                        save()
                    } else if (!moved && !longPressed && item.kind == "app") {
                        openApp(item.pkg, item.cls)
                    }
                }
                MotionEvent.ACTION_CANCEL -> handler.removeCallbacks(longPress)
            }
            true
        }
    }

    private fun showItemOptions(view: View, item: Item) {
        val options: Array<CharSequence> = if (item.kind == "photo") {
            arrayOf("বড় করুন", "ছোট করুন", "আকৃতি বদলান", "সরিয়ে ফেলুন")
        } else {
            arrayOf("বড় করুন", "ছোট করুন", "সরিয়ে ফেলুন")
        }
        AlertDialog.Builder(this)
            .setItems(options) { _: DialogInterface, which: Int ->
                when {
                    which == 0 -> resizeItem(view, item, 12)
                    which == 1 -> resizeItem(view, item, -12)
                    item.kind == "photo" && which == 2 -> showShapePicker(view, item)
                    which == options.size - 1 -> removeItem(view, item)
                    else -> {
                    }
                }
            }
            .show()
    }

    private fun resizeItem(view: View, item: Item, delta: Int) {
        item.size = (item.size + delta).coerceIn(32, 200)
        replaceView(view, item)
        save()
    }

    private fun removeItem(view: View, item: Item) {
        iconLayer.removeView(view)
        items.remove(item)
        if (item.kind == "photo") File(item.path).delete()
        save()
    }

    private fun showShapePicker(view: View, item: Item) {
        val names: Array<CharSequence> = arrayOf("হীরা", "গোল", "ষড়ভুজ", "গোলাকার চৌকো")
        AlertDialog.Builder(this)
            .setTitle("ফ্রেমের আকৃতি")
            .setItems(names) { _: DialogInterface, which: Int ->
                item.shape = which
                replaceView(view, item)
                save()
            }
            .show()
    }

    private fun showIconShapePicker() {
        val names: Array<CharSequence> = arrayOf("গোলাকার কোণ", "গোল", "চৌকো")
        AlertDialog.Builder(this)
            .setTitle("আইকনের আকৃতি")
            .setItems(names) { _: DialogInterface, which: Int ->
                iconShape = which
                savePrefs()
                rebuildIcons()
            }
            .show()
    }

    // ---------- মেনু ও সেটিংস ----------

    private fun showMenu(x: Float, y: Float) {
        val options: Array<CharSequence> = arrayOf("অ্যাপ যোগ করুন", "ফটো ফ্রেম যোগ করুন", "সেটিংস")
        AlertDialog.Builder(this)
            .setItems(options) { _: DialogInterface, which: Int ->
                when (which) {
                    0 -> showAppPicker(x, y)
                    1 -> pickPhoto(x, y)
                    2 -> showSettings()
                    else -> {
                    }
                }
            }
            .show()
    }

    private fun showAppPicker(x: Float, y: Float) {
        val list = visibleApps()
        val labels: Array<CharSequence> = list.map { it.loadLabel(packageManager) }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("অ্যাপ বেছে নিন")
            .setItems(labels) { _: DialogInterface, which: Int ->
                val info = list[which]
                val item = Item(
                    "app",
                    info.activityInfo.packageName,
                    info.activityInfo.name,
                    "",
                    (x - dp(32)).coerceAtLeast(0f),
                    (y - dp(32)).coerceAtLeast(0f),
                    56,
                    0
                )
                items.add(item)
                addItemView(item)
                save()
            }
            .show()
    }

    private fun pickPhoto(x: Float, y: Float) {
        pendingX = (x - dp(70)).coerceAtLeast(0f)
        pendingY = (y - dp(70)).coerceAtLeast(0f)
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*" }
        startActivityForResult(intent, reqPhoto)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != reqPhoto || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        val path = saveImage(uri) ?: return
        val item = Item("photo", "", "", path, pendingX, pendingY, 140, 0)
        items.add(item)
        addItemView(item)
        save()
    }

    private fun saveImage(uri: Uri): String? {
        return try {
            val input = contentResolver.openInputStream(uri) ?: return null
            val raw = BitmapFactory.decodeStream(input)
            input.close()
            if (raw == null) return null
            val scale = 800f / maxOf(raw.width, raw.height)
            val bmp = if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    raw, (raw.width * scale).toInt(), (raw.height * scale).toInt(), true
                )
            } else {
                raw
            }
            val file = File(filesDir, "frame_${System.currentTimeMillis()}.png")
            FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 95, it) }
            file.absolutePath
        } catch (e: Exception) {
            null
        }
    }

    private fun showSettings() {
        val lockText = if (locked) "হোম স্ক্রিন লক: চালু" else "হোম স্ক্রিন লক: বন্ধ"
        val options: Array<CharSequence> =
            arrayOf("অ্যাপ হাইড করুন", lockText, "ঘড়ির স্টাইল", "আইকনের আকৃতি")
        AlertDialog.Builder(this)
            .setTitle("সেটিংস")
            .setItems(options) { _: DialogInterface, which: Int ->
                when (which) {
                    0 -> showHideDialog()
                    1 -> {
                        locked = !locked
                        savePrefs()
                        val msg = if (locked) "হোম স্ক্রিন লক হয়েছে" else "হোম স্ক্রিন আনলক হয়েছে"
                        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                    }
                    2 -> showClockStylePicker()
                    3 -> showIconShapePicker()
                    else -> {
                    }
                }
            }
            .show()
    }

    private fun showHideDialog() {
        val labels: Array<CharSequence> = apps.map { it.loadLabel(packageManager) }.toTypedArray()
        val checked = BooleanArray(apps.size) {
            hidden.contains(apps[it].activityInfo.packageName)
        }
        AlertDialog.Builder(this)
            .setTitle("যেগুলো লুকাতে চান, টিক দিন")
            .setMultiChoiceItems(labels, checked) { _: DialogInterface, which: Int, isChecked: Boolean ->
                checked[which] = isChecked
            }
            .setPositiveButton("ঠিক আছে") { _: DialogInterface, _: Int ->
                hidden.clear()
                for (i in apps.indices) {
                    if (checked[i]) hidden.add(apps[i].activityInfo.packageName)
                }
                savePrefs()
                refreshDrawer()
                rebuildIcons()
            }
            .setNegativeButton("বাতিল", null)
            .show()
    }

    // ---------- অ্যাপ খোলা ও কী ----------

    private fun openApp(pkg: String, cls: String) {
        val launch = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            setClassName(pkg, cls)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            startActivity(launch)
        } catch (e: Exception) {
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        drawer.visibility = View.GONE
    }

    override fun onBackPressed() {
        drawer.visibility = View.GONE
    }
}
