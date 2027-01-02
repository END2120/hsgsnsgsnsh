package com.end2120.memdroid.ui

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.end2120.memdroid.Engine
import com.end2120.memdroid.R
import com.end2120.memdroid.Snapshot

/** 下のタブで切り替える画面。 */
interface Page {
    val view: View
    fun render(s: Snapshot) {}
    fun onShow() {}
}

class MainActivity : Activity() {
    private class Tab(val title: String, val icon: Int, val make: (MainActivity) -> Page) {
        var page: Page? = null
        lateinit var button: LinearLayout
    }

    private val tabs = listOf(
        Tab("ホーム", R.drawable.ic_home) { HomePage(it) },
        Tab("アプリ", R.drawable.ic_apps) { AppsPage(it) },
        Tab("機能", R.drawable.ic_features) { FeaturesPage(it) },
        Tab("設定", R.drawable.ic_settings) { SettingsPage(it) },
    )
    private var current = 0
    private lateinit var content: FrameLayout
    private val listener: (Snapshot) -> Unit = { s -> tabs[current].page?.render(s) }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        content = FrameLayout(this)
        val bar = row {
            setBackgroundColor(c(R.color.surface))
            tabs.forEachIndexed { i, t ->
                t.button = column {
                    gravity = Gravity.CENTER
                    minimumHeight = dp(60)
                    background = ripple(null)
                    put(ImageView(context).apply { setImageResource(t.icon) }, w = dp(24), h = dp(24))
                    put(label(t.title, 12f).apply { gravity = Gravity.CENTER }, top = 4)
                    contentDescription = t.title
                    setOnClickListener { select(i) }
                }
                put(t.button, w = 0, h = WRAP_CONTENT, weight = 1f)
            }
        }
        val root = column {
            put(content, h = 0, weight = 1f)
            put(divider(), h = dp(1))
            put(bar)
        }
        root.setOnApplyWindowInsetsListener { v, insets ->
            val i = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            val ime = insets.getInsets(WindowInsets.Type.ime())
            v.setPadding(i.left, i.top, i.right, maxOf(ime.bottom - bar.height, 0))
            bar.setPadding(0, 0, 0, i.bottom)
            WindowInsets.CONSUMED
        }
        setContentView(root, LinearLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        select(b?.getInt("tab") ?: 0)
    }

    fun select(i: Int) {
        current = i
        tabs.forEachIndexed { k, t ->
            val on = k == i
            val color = c(if (on) R.color.m_running else R.color.sub)
            (t.button.getChildAt(0) as ImageView).imageTintList = ColorStateList.valueOf(color)
            (t.button.getChildAt(1) as TextView).setTextColor(color)
            t.button.isSelected = on
        }
        val tab = tabs[i]
        val page = tab.page ?: tab.make(this).also { tab.page = it }
        content.removeAllViews()
        content.addView(page.view, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        page.onShow()
        page.render(Engine.snapshot)
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putInt("tab", current)
    }

    override fun onStart() {
        super.onStart()
        Engine.addListener(listener)
        Engine.setUiVisible(true)
        tabs[current].page?.onShow()
    }

    override fun onStop() {
        Engine.setUiVisible(false)
        Engine.removeListener(listener)
        super.onStop()
    }

    /** 常時管理は通知を出し続けるため、オンにするときに通知の許可を求める。 */
    fun enableRealtime(on: Boolean) {
        if (on && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        Engine.setRealtime(on)
    }
}
