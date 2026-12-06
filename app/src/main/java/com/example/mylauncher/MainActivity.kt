package com.example.mylauncher

import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ResolveInfo
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import kotlin.math.abs

class MainActivity : Activity() {

    private class Item(
        val pkg: String,
        val cls: String,
        var x: Float,
        var y: Float,
        var size: Int
    )

    private lateinit var drawer: GridView
    private lateinit var iconLayer: FrameLayout
    private var apps: List<ResolveInfo> = emptyList()
    private val items = mutableListOf<Item>()
    private val handler = Handler(Looper.getMainLooper())
    private var lastX = 0f
    private var lastY = 0f

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        apps = packageManager.queryIntentActivities(query, 0)
            .filter { it.activityInfo.packageName != packageName }
            .sortedBy { it.loadLabel(packageManager).toString().lowercase() }

        val root = FrameLayout(this)

        val clockBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(90), dp(24), dp(24))
        }
        val time = TextClock(this).apply {
            format12Hour = "hh:mm"
            format24Hour = "HH:mm"
            textSize = 72f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        }
        val date = TextClock(this).apply {
            format12Hour = "EEEE, d MMMM"
            format24Hour = "EEEE, d MMMM"
            textSize = 20f
            setTextColor(Color.WHITE)
        }
        clockBox.addView(time)
        clockBox.addView(date)

        iconLayer = FrameLayout(this)
        iconLayer.setOnTouchListener { _, e ->
            if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                lastX = e.x
                lastY = e.y
            }
            false
        }
        iconLayer.setOnLongClickListener {
            showPicker(lastX, lastY)
            true
        }

        drawer = GridView(this).apply {
            numColumns = 4
            visibility = View.GONE
            setBackgroundColor(Color.argb(235, 0, 0, 0))
            setPadding(dp(12), dp(56), dp(12), dp(96))
            clipToPadding = false
            adapter = object : BaseAdapter() {
                override fun getCount() = apps.size
                override fun getItem(position: Int) = apps[position]
                override fun getItemId(position: Int) = position.toLong()
                override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                    val info = apps[position]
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
            setOnItemClickListener { _, _, position, _ ->
                val info = apps[position]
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
        for (item in items) {
            addIconView(item)
        }
    }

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

    private fun save() {
        val sb = StringBuilder()
        for (item in items) {
            sb.append(item.pkg).append('\t')
                .append(item.cls).append('\t')
                .append(item.x).append('\t')
                .append(item.y).append('\t')
                .append(item.size).append('\n')
        }
        getSharedPreferences("launcher", MODE_PRIVATE)
            .edit().putString("items", sb.toString()).apply()
    }

    private fun loadItems() {
        val raw = getSharedPreferences("launcher", MODE_PRIVATE)
            .getString("items", "") ?: ""
        for (line in raw.split("\n")) {
            if (line.isBlank()) continue
            val p = line.split("\t")
            if (p.size < 5) continue
            try {
                items.add(Item(p[0], p[1], p[2].toFloat(), p[3].toFloat(), p[4].toInt()))
            } catch (e: Exception) {
            }
        }
    }

    private fun showPicker(x: Float, y: Float) {
        val labels = apps.map { it.loadLabel(packageManager).toString() }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("অ্যাপ বেছে নিন")
            .setItems(labels) { _, which ->
                val info = apps[which]
                val item = Item(
                    info.activityInfo.packageName,
                    info.activityInfo.name,
                    (x - dp(32)).coerceAtLeast(0f),
                    (y - dp(32)).coerceAtLeast(0f),
                    56
                )
                items.add(item)
                addIconView(item)
                save()
            }
            .show()
    }

    private fun addIconView(item: Item) {
        val ai = try {
            packageManager.getActivityInfo(ComponentName(item.pkg, item.cls), 0)
        } catch (e: Exception) {
            return
        }
        val cell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        val icon = ImageView(this).apply {
            setImageDrawable(ai.loadIcon(packageManager))
            layoutParams = LinearLayout.LayoutParams(dp(item.size), dp(item.size))
        }
        val label = TextView(this).apply {
            text = ai.loadLabel(packageManager)
            setTextColor(Color.WHITE)
            textSize = 12f
            maxLines = 1
            maxWidth = dp(item.size + 24)
            ellipsize = android.text.TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
            setShadowLayer(4f, 0f, 0f, Color.BLACK)
        }
        cell.addView(icon)
        cell.addView(label)
        iconLayer.addView(
            cell,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        cell.x = item.x
        cell.y = item.y
        attachTouch(cell, item)
    }

    private fun attachTouch(view: View, item: Item) {
        var downX = 0f
        var downY = 0f
        var startX = 0f
        var startY = 0f
        var dragging = false
        var longPressed = false
        val slop = ViewConfiguration.get(this).scaledTouchSlop.toFloat()
        val longPress = Runnable {
            if (!dragging) {
                longPressed = true
                showOptions(view, item)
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
                    longPressed = false
                    v.parent.requestDisallowInterceptTouchEvent(true)
                    handler.postDelayed(
                        longPress,
                        ViewConfiguration.getLongPressTimeout().toLong()
                    )
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (!dragging && !longPressed && (abs(dx) > slop || abs(dy) > slop)) {
                        dragging = true
                        handler.removeCallbacks(longPress)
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
                    } else if (!longPressed) {
                        openApp(item.pkg, item.cls)
                    }
                }
                MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(longPress)
                }
                else -> {
                }
            }
            true
        }
    }

    private fun showOptions(view: View, item: Item) {
        val options = arrayOf("বড় করুন", "ছোট করুন", "সরিয়ে ফেলুন")
        AlertDialog.Builder(this)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> resize(view, item, 12)
                    1 -> resize(view, item, -12)
                    2 -> {
                        iconLayer.removeView(view)
                        items.remove(item)
                        save()
                    }
                    else -> {
                    }
                }
            }
            .show()
    }

    private fun resize(view: View, item: Item, delta: Int) {
        item.size = (item.size + delta).coerceIn(32, 140)
        iconLayer.removeView(view)
        addIconView(item)
        save()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        drawer.visibility = View.GONE
    }

    override fun onBackPressed() {
        drawer.visibility = View.GONE
    }
}
