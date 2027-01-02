package com.end2120.memdroid.ui

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.end2120.memdroid.BuildConfig
import com.end2120.memdroid.Engine
import com.end2120.memdroid.Prefs
import com.end2120.memdroid.R
import com.end2120.memdroid.Timing
import com.end2120.memdroid.core.Strength

class SettingsPage(private val a: MainActivity) : Page {
    private val p = Engine.prefs
    private lateinit var battery: TextView

    override val view = ScrollView(a).apply {
        addView(a.column {
            put(a.pageTitle("設定"))

            section("止めるとき")
            choice("止めるタイミング", listOf("不要になったらいつでも" to Timing.ALWAYS, "空きが少ないときだけ" to Timing.LOW_ONLY), { p.timing }) { p.timing = it }
            choice("使い終わってから止めるまで", listOf("すぐ" to 0, "1分" to 60, "5分" to 300, "15分" to 900), { p.graceSec }) { p.graceSec = it }
            choice("空きが少ないとみなす基準", listOf(15, 20, 25, 30, 40).map { "使用可能が${it}%未満" to it }, { p.lowPercent }) { p.lowPercent = it }
            flag("画面を消したときに整理する", "画面が消えて20秒後に、不要なアプリをまとめて止めます。", Prefs.CLEAN_ON_SCREEN_OFF)

            section("止める範囲")
            choice("強さ", listOf(
                "控えめ:完全に休止中のアプリだけ" to Strength.GENTLE,
                "標準:裏に残っているアプリも" to Strength.NORMAL,
                "強め:裏で処理中のサービスも" to Strength.STRONG,
            ), { p.strength }) { p.strength = it }
            flag("履歴に残っているアプリを守る", "「最近使ったアプリ」に残っている間は、起動中として扱います。スワイプで閉じると停止の対象になります。", Prefs.PROTECT_RECENTS)
            flag("標準アプリも対象にする", "最初から入っているアプリも、使っていないときに止めます。", Prefs.INCLUDE_PREINSTALLED)
            flag("起動中のアプリを圧縮する", "空きが少ないときと、ホームのボタンを押したときに、裏にある起動中のアプリを止めずにメモリだけ圧縮します。", Prefs.COMPACT)

            section("動作")
            flag("端末の起動時に始める", "常時管理がオンのとき、再起動後も自動で再開します。", Prefs.START_ON_BOOT)
            val b = a.item("電池の最適化から外す", "") { askBattery() }
            battery = (b.getChildAt(0) as LinearLayout).getChildAt(1) as TextView
            put(b)
            put(a.label("Memdroid ${BuildConfig.VERSION_NAME}", 13f, a.c(R.color.sub)), top = 20, bottom = 28, start = 20)
        })
    }

    private fun LinearLayout.section(s: String) {
        put(a.label(s, 14f, a.c(R.color.m_running), MEDIUM).apply { isAccessibilityHeading = true }, top = 12, bottom = 2, start = 20)
    }

    private fun LinearLayout.flag(title: String, desc: String, key: String) {
        val sw = a.toggle(p.flag(key)).apply { isClickable = false; isFocusable = false }
        put(a.item(title, desc, sw) {
            sw.isChecked = !sw.isChecked
            p.setFlag(key, sw.isChecked)
            Engine.kick()
        })
    }

    private fun <T> LinearLayout.choice(title: String, options: List<Pair<String, T>>, get: () -> T, set: (T) -> Unit) {
        lateinit var value: TextView
        fun current() = options.find { it.second == get() }?.first ?: ""
        val row = a.item(title, current()) {
            AlertDialog.Builder(a).setTitle(title)
                .setSingleChoiceItems(options.map { it.first }.toTypedArray(), options.indexOfFirst { it.second == get() }) { d, i ->
                    set(options[i].second)
                    value.text = current()
                    Engine.kick()
                    d.dismiss()
                }
                .setNegativeButton("キャンセル", null)
                .show()
        }
        value = (row.getChildAt(0) as LinearLayout).getChildAt(1) as TextView
        put(row)
    }

    override fun onShow() {
        battery.text = if (isExempt()) "設定済みです。" else "常時管理が省電力機能で止められるのを防ぎます。"
    }

    private fun isExempt() = a.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(a.packageName)

    @SuppressLint("BatteryLife")
    private fun askBattery() {
        val intent = if (isExempt()) Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        else Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${a.packageName}"))
        a.startActivity(intent)
    }
}
