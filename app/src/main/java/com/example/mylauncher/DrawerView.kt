package com.example.mylauncher

import android.app.AlertDialog
import android.content.Context
import android.content.DialogInterface
import android.content.pm.ResolveInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import kotlin.math.abs

class DrawerView(
    ctx: Context,
    private val onLaunch: (ResolveInfo) -> Unit,
    private val onIconShape: () -> Unit
) : LinearLayout(ctx) {

    private val prefs = ctx.getSharedPreferences("launcher", Context.MODE_PRIVATE)
    private var cols = prefs.getInt("dCols", 4)
    private var iconDp = prefs.getInt("dIcon", 52)
    private var gapDp = prefs.getInt("dGap", 16)
    private var verticalMode = prefs.getBoolean("dVert", false)
    private var perPage = 16
    private val pm = ctx.packageManager
    private var all: List<ResolveInfo> = emptyList()
    private var filtered: List<ResolveInfo> = emptyList()
    private val search = EditText(ctx)
    private val pager = ViewPager2(ctx)
    private val scrollGrid = GridView(ctx)

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    init {
        orientation = VERTICAL
        setBackgroundColor(Color.argb(235, 0, 0, 0))
        setPadding(dp(12), dp(40), dp(12), dp(90))

        val topRow = LinearLayout(ctx)
        topRow.orientation = HORIZONTAL
        topRow.gravity = Gravity.CENTER_VERTICAL

        search.hint = "Search apps"
        search.setHintTextColor(Color.GRAY)
        search.setTextColor(Color.WHITE)
        search.setSingleLine(true)
        search.setBackgroundColor(Color.argb(120, 255, 255, 255))
        search.setPadding(dp(12), dp(10), dp(12), dp(10))
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {
            }

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
            }

            override fun afterTextChanged(s: Editable?) {
                applyFilter()
            }
        })
        topRow.addView(search, LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val menuBtn = TextView(ctx)
        menuBtn.text = "\u22EE"
        menuBtn.textSize = 24f
        menuBtn.setTextColor(Color.WHITE)
        menuBtn.gravity = Gravity.CENTER
        menuBtn.setPadding(dp(14), dp(4), dp(14), dp(4))
        menuBtn.setOnClickListener { showDrawerMenu() }
        topRow.addView(menuBtn, LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        addView(topRow, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        pager.adapter = PageAdapter()
        pager.setPageTransformer { page, position ->
            val a = abs(position)
            page.alpha = 1f - a * 0.5f
            page.scaleX = 1f - a * 0.12f
            page.scaleY = 1f - a * 0.12f
        }
        addView(pager, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        scrollGrid.clipToPadding = false
        addView(scrollGrid, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        applyMode()
    }

    fun setApps(list: List<ResolveInfo>) {
        all = list
        applyFilter()
    }

    // প্রতি পেজে কতগুলো সারি আসবে, তা স্ক্রিনের উচ্চতা থেকে হিসাব হয়
    private fun computePerPage() {
        val density = resources.displayMetrics.density
        val screenH = resources.displayMetrics.heightPixels / density
        val usable = screenH - 40f - 90f - 70f
        val rowDp = iconDp + gapDp + 34f
        val rows = (usable / rowDp).toInt().coerceAtLeast(2)
        perPage = cols * rows
    }

    private fun applyMode() {
        pager.visibility = if (verticalMode) View.GONE else View.VISIBLE
        scrollGrid.visibility = if (verticalMode) View.VISIBLE else View.GONE
    }

    private fun applyFilter() {
        computePerPage()
        val q = search.text.toString().trim().lowercase()
        filtered = if (q.isEmpty()) {
            all
        } else {
            all.filter { it.loadLabel(pm).toString().lowercase().contains(q) }
        }
        applyMode()
        if (verticalMode) {
            scrollGrid.numColumns = cols
            scrollGrid.verticalSpacing = dp(gapDp)
            scrollGrid.horizontalSpacing = dp(4)
            scrollGrid.adapter = AppAdapter(filtered)
            scrollGrid.setOnItemClickListener { _, _, pos, _ ->
                onLaunch(filtered[pos])
            }
        } else {
            pager.adapter?.notifyDataSetChanged()
        }
    }

    private fun showDrawerMenu() {
        val modeText = if (verticalMode) {
            "Scroll: Up-down (switch to left-right)"
        } else {
            "Scroll: Left-right (switch to up-down)"
        }
        val options: Array<CharSequence> = arrayOf(modeText, "Icon size", "Columns", "Row spacing", "Icon shape")
        AlertDialog.Builder(context)
            .setTitle("Drawer options")
            .setItems(options) { _: DialogInterface, which: Int ->
                when (which) {
                    0 -> {
                        verticalMode = !verticalMode
                        prefs.edit().putBoolean("dVert", verticalMode).apply()
                        applyFilter()
                    }
                    1 -> pickValue(
                        "Icon size",
                        arrayOf<CharSequence>("Small", "Medium", "Large", "Extra large"),
                        intArrayOf(40, 52, 64, 76)
                    ) { v ->
                        iconDp = v
                        prefs.edit().putInt("dIcon", v).apply()
                    }
                    2 -> pickValue(
                        "Columns",
                        arrayOf<CharSequence>("3", "4", "5", "6"),
                        intArrayOf(3, 4, 5, 6)
                    ) { v ->
                        cols = v
                        prefs.edit().putInt("dCols", v).apply()
                    }
                    3 -> pickValue(
                        "Row spacing",
                        arrayOf<CharSequence>("Tight", "Normal", "Wide"),
                        intArrayOf(4, 16, 28)
                    ) { v ->
                        gapDp = v
                        prefs.edit().putInt("dGap", v).apply()
                    }
                    else -> onIconShape()
                }
            }
            .show()
    }

    private fun pickValue(
        title: String,
        labels: Array<CharSequence>,
        values: IntArray,
        onPick: (Int) -> Unit
    ) {
        AlertDialog.Builder(context)
            .setTitle(title)
            .setItems(labels) { _: DialogInterface, which: Int ->
                onPick(values[which])
                applyFilter()
            }
            .show()
    }

    private class PageHolder(val grid: GridView) : RecyclerView.ViewHolder(grid)

    private inner class PageAdapter : RecyclerView.Adapter<PageHolder>() {
        override fun getItemCount(): Int = (filtered.size + perPage - 1) / perPage

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageHolder {
            val grid = GridView(context)
            grid.clipToPadding = false
            grid.layoutParams = RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            return PageHolder(grid)
        }

        override fun onBindViewHolder(holder: PageHolder, position: Int) {
            val from = position * perPage
            val to = minOf(from + perPage, filtered.size)
            val slice = filtered.subList(from, to).toList()
            holder.grid.numColumns = cols
            holder.grid.verticalSpacing = dp(gapDp)
            holder.grid.horizontalSpacing = dp(4)
            holder.grid.adapter = AppAdapter(slice)
            holder.grid.setOnItemClickListener { _, _, pos, _ ->
                onLaunch(slice[pos])
            }
        }
    }

    private inner class AppAdapter(private val list: List<ResolveInfo>) : BaseAdapter() {
        override fun getCount(): Int = list.size

        override fun getItem(position: Int): Any = list[position]

        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val info = list[position]
            val cell = LinearLayout(context)
            cell.orientation = LinearLayout.VERTICAL
            cell.gravity = Gravity.CENTER
            cell.setPadding(dp(4), dp(6), dp(4), dp(6))

            val icon = ImageView(context)
            icon.setImageDrawable(info.loadIcon(pm))
            icon.layoutParams = LinearLayout.LayoutParams(dp(iconDp), dp(iconDp))

            val label = TextView(context)
            label.text = info.loadLabel(pm)
            label.setTextColor(Color.WHITE)
            label.textSize = 12f
            label.maxLines = 1
            label.gravity = Gravity.CENTER

            cell.addView(icon)
            cell.addView(label)
            return cell
        }
    }
}

// লঞ্চারের লোগো: গ্রেডিয়েন্ট বর্গে ৩x৩ বিন্দু
class LogoView(ctx: Context) : View(ctx) {
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    init {
        dotPaint.color = Color.WHITE
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        bgPaint.shader = LinearGradient(
            0f, 0f, w.toFloat(), h.toFloat(),
            Color.rgb(0, 190, 175), Color.rgb(96, 70, 230), Shader.TileMode.CLAMP
        )
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        rect.set(0f, 0f, w, h)
        canvas.drawRoundRect(rect, w * 0.26f, w * 0.26f, bgPaint)
        val dot = w * 0.13f
        val gap = w * 0.09f
        val total = 3f * dot + 2f * gap
        val start = (w - total) / 2f
        for (row in 0..2) {
            for (col in 0..2) {
                val cx = start + col * (dot + gap) + dot / 2f
                val cy = start + row * (dot + gap) + dot / 2f
                canvas.drawCircle(cx, cy, dot / 2f, dotPaint)
            }
        }
    }
}
