package com.example.mylauncher

import android.app.Activity
import android.content.Intent
import android.content.pm.ResolveInfo
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var drawer: GridView
    private var apps: List<ResolveInfo> = emptyList()

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        apps = packageManager.queryIntentActivities(query, 0)
            .sortedBy { it.loadLabel(packageManager).toString().lowercase() }

        val root = FrameLayout(this)

        val home = LinearLayout(this).apply {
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
        home.addView(time)
        home.addView(date)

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
                val launch = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                    setClassName(info.activityInfo.packageName, info.activityInfo.name)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(launch)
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

        root.addView(home)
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
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        drawer.visibility = View.GONE
    }

    override fun onBackPressed() {
        drawer.visibility = View.GONE
    }
}
