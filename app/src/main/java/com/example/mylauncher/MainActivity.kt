package com.example.mylauncher

import android.animation.ObjectAnimator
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
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.OvershootInterpolator
import android.widget.AbsListView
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
import kotlin.random.Random

private fun framePath(w: Float, h: Float, shape: Int): Path {
    val path = Path()
    when (shape) {
        0 -> {
            path.moveTo(w / 2f, 0f)
            path.lineTo(w, h / 2f)
            path.lineTo(w / 2f, h)
            path.lineTo(0f, h / 2f)
            path.close()
        }
        1 -> path.addOval(RectF(0f, 0f, w, h), Path.Direction.CW)
        2 -> {
            path.moveTo(w * 0.25f, 0f)
            path.lineTo(w * 0.75f, 0f)
            path.lineTo(w, h / 2f)
            path.lineTo(w * 0.75f, h)
            path.lineTo(w * 0.25f, h)
            path.lineTo(0f, h / 2f)
            path.close()
        }
        else -> path.addRoundRect(RectF(0f, 0f, w, h), w * 0.18f, h * 0.18f, Path.Direction.CW)
    }
    return path
}

private fun drawPhoto(
    canvas: Canvas,
    w: Float,
    h: Float,
    bmp: Bitmap,
    shape: Int,
    panX: Float,
    panY: Float,
    zoom: Float
) {
    canvas.save()
    canvas.clipPath(framePath(w, h, shape))
    val base = maxOf(w / bmp.width, h / bmp.height) * zoom
    val sw = bmp.width * base
    val sh = bmp.height * base
    val left = (w - sw) / 2f + panX * (sw - w) / 2f
    val top = (h - sh) / 2f + panY * (sh - h) / 2f
    val m = Matrix()
    m.postScale(base, base)
    m.postTranslate(left, top)
    canvas.drawBitmap(bmp, m, null)
    canvas.restore()
}

private class PhotoView(
    ctx: Context,
    val bmp: Bitmap,
    var shape: Int,
    var panX: Float,
    var panY: Float,
    var zoom: Float
) : View(ctx) {
    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        drawPhoto(canvas, w, h, bmp, shape, panX, panY, zoom)
    }
}

class MainActivity : Activity() {

    private class Item(
        val kind: String,
        val pkg: String,
        val cls: String,
        val path: String,
        var x: Float,
        var y: Float,
        var size: Int,
        var shape: Int,
        var panX: Float,
        var panY: Float,
        var zoom: Float
    )

    private lateinit var drawer: GridView
    private lateinit var iconLayer: FrameLayout
    private var apps: List<ResolveInfo> = emptyList()
    private var drawerApps: List<ResolveInfo> = emptyList()
    private val items = mutableListOf<Item>()
    private val hidden = HashSet<String>()
    private var locked = false
    private var iconShape = 0
    private var animationsOn = true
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
        animationsOn = prefs.getBoolean("anim", true)

        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        apps = packageManager.queryIntentActivities(query, 0)
            .filter { it.activityInfo.packageName != packageName }
            .sortedBy { it.loadLabel(packageManager).toString().lowercase() }
        refreshDrawer()

        val root = FrameLayout(this)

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
                closeDrawer()
            }
        }
        drawer.setOnScrollListener(object : AbsListView.OnScrollListener {
            override fun onScrollStateChanged(view: AbsListView?, scrollState: Int) {
            }

            override fun onScroll(
                view: AbsListView?,
                firstVisibleItem: Int,
                visibleItemCount: Int,
                totalItemCount: Int
            ) {
                applyDrawerScrollEffect()
            }
        })

        val button = TextView(this).apply {
            text = "All apps"
            textSize = 16f
            setTextColor(Color.WHITE)
            setPadding(dp(28), dp(12), dp(28), dp(12))
            setBackgroundColor(Color.argb(140, 0, 0, 0))
            setOnClickListener { toggleDrawer() }
        }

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
        if (items.none { it.kind == "clock" }) {
            items.add(
                newItem(
                    "clock", "", "", "",
                    dp(24).toFloat(), dp(90).toFloat(), 0,
                    prefs.getInt("clockStyle", 0)
                )
            )
            save()
        }
        rebuildIcons()
    }

    private fun newItem(
        kind: String,
        pkg: String,
        cls: String,
        path: String,
        x: Float,
        y: Float,
        size: Int,
        shape: Int
    ): Item = Item(kind, pkg, cls, path, x, y, size, shape, 0f, 0f, 1f)

    // ---------- অ্যাপ খোলা ----------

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

    // ---------- ড্রয়ার ও অ্যানিমেশন ----------

    private fun toggleDrawer() {
        if (drawer.visibility == View.VISIBLE) closeDrawer() else openDrawer()
    }

    private fun openDrawer() {
        val screenH = resources.displayMetrics.heightPixels.toFloat()
        drawer.visibility = View.VISIBLE
        drawer.translationY = screenH
        drawer.alpha = 0f
        drawer.animate()
            .translationY(0f)
            .alpha(1f)
            .setDuration(if (animationsOn) 300L else 0L)
            .start()
        drawer.post { applyDrawerScrollEffect() }
    }

    private fun closeDrawer() {
        if (drawer.visibility != View.VISIBLE) return
        val screenH = resources.displayMetrics.heightPixels.toFloat()
        drawer.animate()
            .translationY(screenH)
            .alpha(0f)
            .setDuration(if (animationsOn) 250L else 0L)
            .withEndAction { drawer.visibility = View.GONE }
            .start()
    }

    private fun applyDrawerScrollEffect() {
        val h = drawer.height.toFloat()
        if (h <= 0f || !animationsOn) return
        for (i in 0 until drawer.childCount) {
            val child = drawer.getChildAt(i)
            val f = (child.top / h).coerceIn(0f, 1f)
            child.alpha = 1f - f * 0.6f
            child.scaleX = 1f - f * 0.15f
            child.scaleY = 1f - f * 0.15f
        }
    }

    private fun animateIn(v: View) {
        v.scaleX = 0.4f
        v.scaleY = 0.4f
        v.alpha = 0f
        v.animate()
            .scaleX(1f)
            .scaleY(1f)
            .alpha(1f)
            .setDuration(400L)
            .setInterpolator(OvershootInterpolator())
            .start()
    }

    private fun startFloat(v: View) {
        if (!animationsOn) return
        ObjectAnimator.ofFloat(v, "translationY", 0f, -dp(5).toFloat()).apply {
            duration = 1800L + Random.nextLong(800L)
            startDelay = Random.nextLong(1200L)
            repeatCount = ObjectAnimator.INFINITE
            repeatMode = ObjectAnimator.REVERSE
            start()
        }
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

    private fun buildClockView(style: Int): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.START
        }
        val white = Color.WHITE
        val bold = Typeface.DEFAULT_BOLD
        val normal = Typeface.DEFAULT
        val light = Typeface.create("sans-serif-light", Typeface.NORMAL)
        val gold = Color.rgb(244, 162, 97)

        when (style) {
            1 -> {
                box.addView(clockText(96f, gold, bold, "dd"))
                box.addView(clockText(30f, white, bold, "EEE"))
                box.addView(clockText(18f, white, normal, "MMMM"))
                box.addView(clockText(22f, white, normal, "hh:mm", "HH:mm"))
            }
            2 -> {
                box.addView(clockText(80f, white, light, "hh:mm", "HH:mm"))
                box.addView(clockText(16f, white, normal, "EEEE, d MMMM"))
            }
            3 -> {
                box.addView(clockText(64f, white, bold, "hh\nmm", "HH\nmm"))
                box.addView(clockText(18f, gold, normal, "EEE, d MMM"))
            }
            else -> {
                box.addView(clockText(72f, white, bold, "hh:mm", "HH:mm"))
                box.addView(clockText(20f, white, normal, "EEEE, d MMMM"))
            }
        }
        return box
    }

    private fun showClockStylePicker() {
        val names: Array<CharSequence> = arrayOf("Classic", "Big date", "Thin", "Stacked")
        AlertDialog.Builder(this)
            .setTitle("Clock style")
            .setItems(names) { _: DialogInterface, which: Int ->
                setClockStyle(which)
            }
            .show()
    }

    private fun setClockStyle(style: Int) {
        val clock = items.firstOrNull { it.kind == "clock" }
        if (clock == null) {
            items.add(newItem("clock", "", "", "", dp(24).toFloat(), dp(90).toFloat(), 0, style))
        } else {
            clock.shape = style
        }
        save()
        rebuildIcons()
    }

    // ---------- সংরক্ষণ ----------

    private fun loadItems() {
        val raw = prefs.getString("items", "") ?: ""
        for (line in raw.split("\n")) {
            if (line.isBlank()) continue
            val p = line.split("\t")
            if (p.size < 8) continue
            try {
                val n = p.size
                items.add(
                    Item(
                        p[0], p[1], p[2], p[3],
                        p[4].toFloat(), p[5].toFloat(),
                        p[6].toInt(), p[7].toInt(),
                        if (n >= 11) p[8].toFloat() else 0f,
                        if (n >= 11) p[9].toFloat() else 0f,
                        if (n >= 11) p[10].toFloat() else 1f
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
                .append(item.shape).append('\t')
                .append(item.panX).append('\t')
                .append(item.panY).append('\t')
                .append(item.zoom).append('\n')
        }
        prefs.edit().putString("items", sb.toString()).apply()
    }

    private fun savePrefs() {
        prefs.edit()
            .putStringSet("hidden", HashSet(hidden))
            .putBoolean("locked", locked)
            .putInt("iconShape", iconShape)
            .putBoolean("anim", animationsOn)
            .apply()
    }

    // ---------- আইকন, ফ্রেম ও ঘড়ি বসানো ----------

    private fun rebuildIcons() {
        iconLayer.removeAllViews()
        for (item in items) addItemView(item, false)
    }

    private fun addItemView(item: Item, fresh: Boolean) {
        if (item.kind == "app" && hidden.contains(item.pkg)) return
        val v = createItemView(item) ?: return
        iconLayer.addView(v)
        v.x = item.x
        v.y = item.y
        attachTouch(v, item)
        if (fresh && animationsOn) animateIn(v)
        startFloat(v)
    }

    private fun replaceView(old: View, item: Item) {
        iconLayer.removeView(old)
        addItemView(item, false)
    }
    private fun buildMailCell(item: Item, title: String): View {
        val cell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(4), dp(4), dp(4))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        }
        val icon = MailIconView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(item.size), dp(item.size))
        }
        val label = TextView(this).apply {
            text = title
            setTextColor(Color.WHITE)
            textSize = 12f
            maxLines = 1
            gravity = Gravity.CENTER
            setShadowLayer(4f, 0f, 0f, Color.BLACK)
        }
        cell.addView(icon)
        cell.addView(label)
        return cell
    }
    private fun createItemView(item: Item): View? {
        if (item.kind == "clock") {
            return buildClockView(item.shape).apply {
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT
                )
            }
        }

        if (item.kind == "photo") {
            val bmp = BitmapFactory.decodeFile(item.path) ?: return null
            return PhotoView(this, bmp, item.shape, item.panX, item.panY, item.zoom).apply {
                layoutParams = FrameLayout.LayoutParams(dp(item.size), dp(item.size))
            }
        }

        val ai = try {
            packageManager.getActivityInfo(ComponentName(item.pkg, item.cls), 0)
        } catch (e: Exception) {
            return null
        }
        if (item.pkg.contains("mail", ignoreCase = true) || item.pkg == "com.google.android.gm") {
            return buildMailCell(item, ai.loadLabel(packageManager).toString())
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
                    if (animationsOn) {
                        v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(120L).start()
                    }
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
                    v.animate().scaleX(1f).scaleY(1f).setDuration(150L).start()
                    if (dragging) {
                        item.x = v.x
                        item.y = v.y
                        save()
                    } else if (!moved && !longPressed && item.kind == "app") {
                        openApp(item.pkg, item.cls)
                    }
                }
                MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(longPress)
                    v.animate().scaleX(1f).scaleY(1f).setDuration(150L).start()
                }
                else -> {
                }
            }
            true
        }
    }

    private fun showItemOptions(view: View, item: Item) {
        val options: Array<CharSequence> = when (item.kind) {
            "photo" -> arrayOf("Bigger", "Smaller", "Adjust photo", "Change frame shape", "Remove")
            "clock" -> arrayOf("Change style", "Remove clock")
            else -> arrayOf("Bigger", "Smaller", "Remove")
        }
        AlertDialog.Builder(this)
            .setItems(options) { _: DialogInterface, which: Int ->
                when (options[which].toString()) {
                    "Bigger" -> resizeItem(view, item, 12)
                    "Smaller" -> resizeItem(view, item, -12)
                    "Adjust photo" -> openPhotoEditor(view, item)
                    "Change frame shape" -> showShapePicker(view, item)
                    "Change style" -> showClockStylePicker()
                    else -> removeItem(view, item)
                }
            }
            .show()
    }

    private fun resizeItem(view: View, item: Item, delta: Int) {
        item.size = (item.size + delta).coerceIn(32, 260)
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
        val names: Array<CharSequence> = arrayOf("Diamond", "Circle", "Hexagon", "Rounded square")
        AlertDialog.Builder(this)
            .setTitle("Frame shape")
            .setItems(names) { _: DialogInterface, which: Int ->
                item.shape = which
                replaceView(view, item)
                save()
            }
            .show()
    }

    private fun openPhotoEditor(view: View, item: Item) {
        val bmp = BitmapFactory.decodeFile(item.path) ?: return
        val pv = PhotoView(this, bmp, item.shape, item.panX, item.panY, item.zoom)

        val scaleDetector = ScaleGestureDetector(
            this,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScale(d: ScaleGestureDetector): Boolean {
                    pv.zoom = (pv.zoom * d.scaleFactor).coerceIn(1f, 4f)
                    pv.invalidate()
                    return true
                }
            }
        )

        var touchX = 0f
        var touchY = 0f
        pv.setOnTouchListener { v, e ->
            scaleDetector.onTouchEvent(e)
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    touchX = e.x
                    touchY = e.y
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!scaleDetector.isInProgress) {
                        pv.panX = (pv.panX + (e.x - touchX) / v.width).coerceIn(-1f, 1f)
                        pv.panY = (pv.panY + (e.y - touchY) / v.height).coerceIn(-1f, 1f)
                    }
                    touchX = e.x
                    touchY = e.y
                }
                else -> {
                }
            }
            pv.invalidate()
            true
        }

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        box.addView(pv, LinearLayout.LayoutParams(dp(300), dp(300)))
        box.addView(TextView(this).apply {
            text = "Drag to move, pinch to zoom"
            setTextColor(Color.GRAY)
            textSize = 13f
            setPadding(0, dp(8), 0, 0)
        })

        AlertDialog.Builder(this)
            .setTitle("Adjust photo")
            .setView(box)
            .setPositiveButton("Done") { _: DialogInterface, _: Int ->
                item.panX = pv.panX
                item.panY = pv.panY
                item.zoom = pv.zoom
                replaceView(view, item)
                save()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showIconShapePicker() {
        val names: Array<CharSequence> = arrayOf("Rounded", "Circle", "Square")
        AlertDialog.Builder(this)
            .setTitle("Icon shape")
            .setItems(names) { _: DialogInterface, which: Int ->
                iconShape = which
                savePrefs()
                rebuildIcons()
            }
            .show()
    }

    // ---------- মেনু ও সেটিংস ----------

    private fun showMenu(x: Float, y: Float) {
        val options: Array<CharSequence> = arrayOf("Add app", "Add photo frame", "Settings")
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
            .setTitle("Choose an app")
            .setItems(labels) { _: DialogInterface, which: Int ->
                val info = list[which]
                val item = newItem(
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
                addItemView(item, true)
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
        val item = newItem("photo", "", "", path, pendingX, pendingY, 180, 0)
        items.add(item)
        addItemView(item, true)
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
        val lockText = if (locked) "Home lock: On" else "Home lock: Off"
        val animText = if (animationsOn) "Animations: On" else "Animations: Off"
        val options: Array<CharSequence> =
            arrayOf("Hide apps", lockText, "Clock style", "Icon shape", animText)
        AlertDialog.Builder(this)
            .setTitle("Settings")
            .setItems(options) { _: DialogInterface, which: Int ->
                when (which) {
                    0 -> showHideDialog()
                    1 -> {
                        locked = !locked
                        savePrefs()
                        val msg = if (locked) "Home screen locked" else "Home screen unlocked"
                        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                    }
                    2 -> showClockStylePicker()
                    3 -> showIconShapePicker()
                    4 -> {
                        animationsOn = !animationsOn
                        savePrefs()
                        rebuildIcons()
                    }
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
            .setTitle("Select apps to hide")
            .setMultiChoiceItems(labels, checked) { _: DialogInterface, which: Int, isChecked: Boolean ->
                checked[which] = isChecked
            }
            .setPositiveButton("OK") { _: DialogInterface, _: Int ->
                hidden.clear()
                for (i in apps.indices) {
                    if (checked[i]) hidden.add(apps[i].activityInfo.packageName)
                }
                savePrefs()
                refreshDrawer()
                rebuildIcons()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        closeDrawer()
    }

    override fun onBackPressed() {
        closeDrawer()
    }
}
