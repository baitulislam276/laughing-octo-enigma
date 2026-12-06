package com.example.mylauncher

import android.content.Context
import android.content.pm.ResolveInfo
import android.graphics.Color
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
    private val onLaunch: (ResolveInfo) -> Unit
) : LinearLayout(ctx) {

    private var cols = 4
    private var iconDp = 52
    private var gapDp = 16
    private var perPage = 16
    private val pm = ctx.packageManager
    private var all: List<ResolveInfo> = emptyList()
    private var filtered: List<ResolveInfo> = emptyList()
    private val search = EditText(ctx)
    private val pager = ViewPager2(ctx)

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    init {
        orientation = VERTICAL
        setBackgroundColor(Color.argb(235, 0, 0, 0))
        setPadding(dp(12), dp(40), dp(12), dp(90))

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
        addView(
            search,
            LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        pager.adapter = PageAdapter()
        pager.setPageTransformer { page, position ->
            val a = abs(position)
            page.alpha = 1f - a * 0.5f
            page.scaleX = 1f - a * 0.12f
            page.scaleY = 1f - a * 0.12f
        }
        addView(pager, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
    }

    fun setLayout(c: Int, icon: Int, gap: Int) {
        cols = c
        iconDp = icon
        gapDp = gap
        applyFilter()
    }

    fun setApps(list: List<ResolveInfo>) {
        all = list
        applyFilter()
    }

    // প্রতি পেজে কতগুলো সারি আসবে, তা পেজের আসল উচ্চতা থেকে হিসাব হয়
    private fun computePerPage() {
        val density = resources.displayMetrics.density
        val screenH = resources.displayMetrics.heightPixels / density
        // ওপরের সার্চ বক্স ও নিচের বাটনের জায়গা বাদ দিয়ে হিসাব
        val usable = screenH - 40f - 90f - 70f
        val rowDp = iconDp + gapDp + 34f
        val rows = (usable / rowDp).toInt().coerceAtLeast(2)
        perPage = cols * rows
    }

    private fun applyFilter() {
        computePerPage()
        val q = search.text.toString().trim().lowercase()
        filtered = if (q.isEmpty()) {
            all
        } else {
            all.filter { it.loadLabel(pm).toString().lowercase().contains(q) }
        }
        pager.adapter?.notifyDataSetChanged()
    }

    private class PageHolder(val grid: GridView) : RecyclerView.ViewHolder(grid)

    private inner class PageAdapter : RecyclerView.Adapter<PageHolder>() {
        override fun getItemCount(): Int = (filtered.size + perPage - 1) / perPage

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageHolder {
            val grid = GridView(context)
            grid.clipToPadding = false
            grid.stretchMode = GridView.STRETCH_COLUMN_WIDTH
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
