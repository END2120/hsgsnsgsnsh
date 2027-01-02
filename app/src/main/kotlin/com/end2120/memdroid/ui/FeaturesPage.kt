package com.end2120.memdroid.ui

import android.app.AlertDialog
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import com.end2120.memdroid.Engine
import com.end2120.memdroid.Feature
import com.end2120.memdroid.Features
import com.end2120.memdroid.R
import com.end2120.memdroid.Snapshot
import com.end2120.memdroid.core.formatKb

class FeaturesPage(private val a: MainActivity) : Page {
    private class Entry(val f: Feature, val switch: Switch, val desc: TextView)

    private val box = a.column()
    private var entries: List<Entry> = emptyList()

    override val view = ScrollView(a).apply {
        addView(a.column {
            put(a.pageTitle("機能"))
            put(a.label("使っていない標準機能をオフにすると、その分の常駐がなくなります。いつでも戻せます。", 14f, a.c(R.color.sub)), start = 20, end = 20, bottom = 8)
            put(box)
        })
    }

    override fun onShow() {
        box.removeAllViews()
        entries = Features.all.filter { f -> f.packages.any { Engine.isEnabled(it) != null } }.map { f ->
            val sw = a.toggle(isOn(f))
            sw.isClickable = false
            sw.isFocusable = false
            val row = a.item(f.title, "", sw) { toggle(f) }
            val desc = (row.getChildAt(0) as LinearLayout).getChildAt(1) as TextView
            box.put(row)
            Entry(f, sw, desc)
        }
        if (entries.isEmpty()) {
            box.put(a.label("この端末には、切り替えられる機能が見つかりませんでした。", 15f), start = 20, end = 20, top = 16)
            return
        }
        box.put(a.divider(), h = a.dp(1), top = 12, start = 20, end = 20)
        box.put(a.item("すべて元に戻す", "オフにした機能と「常に停止」を解除します。Memdroidを削除する前に実行してください。") { confirmRestore() }, bottom = 24)
    }

    private fun isOn(f: Feature) = f.packages.any { Engine.isEnabled(it) == true }

    override fun render(s: Snapshot) {
        for (e in entries) {
            val on = isOn(e.f)
            e.switch.isChecked = on
            val kb = s.apps.filter { it.pkg in e.f.packages }.sumOf { it.costKb }
            e.desc.text = when {
                !on -> "オフ"
                kb > 0 -> "いま${formatKb(kb)}を使用しています"
                else -> "オン"
            }
        }
    }

    private fun toggle(f: Feature) {
        if (!isOn(f)) return apply(f, true)
        AlertDialog.Builder(a)
            .setTitle("${f.title}をオフにしますか?")
            .setMessage(f.effect)
            .setPositiveButton("オフにする") { _, _ -> apply(f, false) }
            .setNegativeButton("キャンセル", null)
            .show()
    }

    private fun apply(f: Feature, on: Boolean) = Engine.setFeature(f, on) { error ->
        Toast.makeText(a, error ?: "${f.title}を${if (on) "オン" else "オフ"}にしました", Toast.LENGTH_LONG).show()
        render(Engine.snapshot)
    }

    private fun confirmRestore() {
        AlertDialog.Builder(a)
            .setTitle("すべて元に戻しますか?")
            .setMessage("Memdroidがオフにした機能をオンに戻し、「常に停止」にしたアプリを「自動」に戻します。除外リストはそのまま残ります。")
            .setPositiveButton("元に戻す") { _, _ ->
                Engine.restoreAll { error ->
                    Toast.makeText(a, error ?: "元に戻しました", Toast.LENGTH_LONG).show()
                    render(Engine.snapshot)
                }
            }
            .setNegativeButton("キャンセル", null)
            .show()
    }
}
