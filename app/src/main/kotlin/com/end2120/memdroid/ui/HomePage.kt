package com.end2120.memdroid.ui

import android.graphics.Typeface
import android.text.format.DateUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.end2120.memdroid.Engine
import com.end2120.memdroid.LogEntry
import com.end2120.memdroid.R
import com.end2120.memdroid.Root
import com.end2120.memdroid.Snapshot
import com.end2120.memdroid.core.Status
import com.end2120.memdroid.core.formatKb

class HomePage(private val a: MainActivity) : Page {
    private val switch = a.toggle(Engine.prefs.realtime)
    private val state = a.label("", 14f, a.c(R.color.sub))
    private val notice = a.column()
    private val noticeText = a.label("", 14f)
    private val noticeButton = a.label("もう一度確認する", 15f, a.c(R.color.m_running), MEDIUM)
    private val big = a.label("", 52f, face = Typeface.create("sans-serif-light", Typeface.NORMAL))
    private val ofTotal = a.label("", 14f, a.c(R.color.sub))
    private val map = MemoryMapView(a)
    private val legend = listOf(
        Legend("システム", R.color.m_system),
        Legend("起動中のアプリ", R.color.m_running),
        Legend("除外したアプリ", R.color.m_excluded),
        Legend("不要なアプリ", R.color.m_unneeded),
        Legend("使用可能", R.color.m_free),
    )
    private val button = a.label("不要なアプリを止める", 16f, a.c(R.color.on_ink), MEDIUM)
    private val logBox = a.column()
    private var shownLog: List<LogEntry>? = null

    private inner class Legend(name: String, color: Int) {
        val count = a.label("", 14f, a.c(R.color.sub))
        val value = a.label("", 15f, face = MEDIUM).apply { gravity = Gravity.END }
        val row = a.row {
            minimumHeight = a.dp(34)
            put(View(a).apply { background = a.shape(a.c(color), 2) }, w = a.dp(12), h = a.dp(12), end = 12)
            put(a.label(name, 15f), w = WRAP_CONTENT, end = 10)
            put(count, w = 0, weight = 1f)
            put(value, w = WRAP_CONTENT)
        }
    }

    override val view = ScrollView(a).apply {
        isVerticalScrollBarEnabled = false
        addView(a.column {
            pad(20, 16)
            put(a.row {
                put(a.column {
                    put(a.label("常時管理", 20f, face = MEDIUM).apply { isAccessibilityHeading = true })
                    put(state, top = 4)
                }, w = 0, weight = 1f)
                switch.contentDescription = "常時管理"
                put(switch, w = WRAP_CONTENT, start = 16)
            })
            notice.apply {
                background = a.shape(a.c(R.color.surface), 12, a.c(R.color.m_unneeded))
                pad(16, 14)
                put(noticeText)
                put(noticeButton.apply {
                    minimumHeight = a.dp(44)
                    gravity = Gravity.CENTER_VERTICAL
                    background = a.ripple(null, 8)
                    setOnClickListener { Engine.retryRoot() }
                }, w = WRAP_CONTENT, top = 4)
                visibility = View.GONE
            }
            put(notice, top = 16)
            put(a.label("使用可能なメモリ", 14f, a.c(R.color.sub)), top = 28)
            put(a.row {
                gravity = Gravity.BOTTOM
                put(big, w = WRAP_CONTENT)
                put(ofTotal, w = 0, weight = 1f, start = 12, bottom = 10)
            }, top = 2)
            put(map, top = 14)
            legend.forEachIndexed { i, l -> put(l.row, top = if (i == 0) 14 else 0) }
            put(button.apply {
                gravity = Gravity.CENTER
                minimumHeight = a.dp(52)
                background = a.ripple(a.shape(a.c(R.color.ink), 12))
                setOnClickListener { clean() }
            }, top = 18)
            put(a.label("最近の記録", 18f, face = MEDIUM).apply { isAccessibilityHeading = true }, top = 32, bottom = 4)
            put(logBox, bottom = 24)
        })
    }

    init {
        switch.setOnClickListener {
            a.enableRealtime(switch.isChecked)
            render(Engine.snapshot)
        }
    }

    private fun clean() {
        Engine.cleanNow { count, freed ->
            val msg = when {
                Engine.snapshot.root == Root.MISSING -> "root権限がないため、止められませんでした"
                Engine.snapshot.recentsUnreadable -> "起動中のアプリを確認できないため、停止を見送りました"
                count > 0 -> "${count}個のアプリを止めました(約${formatKb(freed)})"
                freed > 0 -> "不要なアプリはありません。起動中のアプリを約${formatKb(freed)}圧縮しました"
                else -> "止められる不要なアプリはありません"
            }
            Toast.makeText(a, msg, Toast.LENGTH_LONG).show()
        }
    }

    override fun onShow() { switch.isChecked = Engine.prefs.realtime }

    override fun render(s: Snapshot) {
        val on = Engine.prefs.realtime
        switch.isChecked = on
        state.text = when {
            !on -> "オンにすると、不要なアプリを自動で止めます"
            s.root == Root.MISSING -> "root権限を待っています"
            s.recentsUnreadable -> "停止を見送っています"
            else -> "不要になったアプリを自動で止めています"
        }

        val problem = when {
            s.root == Root.MISSING ->
                "root権限がないため、他のアプリを止められません。KernelSUマネージャーの「スーパーユーザー」でMemdroidを許可してください。端末を再起動した後は、先にrootを有効にしてください。"
            s.recentsUnreadable ->
                "起動中のアプリを確認できないため、停止を見送っています。「設定」で「履歴に残っているアプリを守る」をオフにすると再開します。"
            else -> null
        }
        notice.visibility = if (problem != null) View.VISIBLE else View.GONE
        noticeText.text = problem ?: ""
        noticeButton.visibility = if (s.root == Root.MISSING) View.VISIBLE else View.GONE

        if (s.totalKb > 0) {
            big.text = formatKb(s.availKb)
            ofTotal.text = "全体${formatKb(s.totalKb)}の${s.availPercent}%"
            val kb = listOf(Status.RUNNING, Status.EXCLUDED, Status.UNNEEDED).map { st -> s.of(st).sumOf { it.anonKb } }
            val system = (s.totalKb - s.availKb - kb.sum()).coerceAtLeast(0)
            val all = listOf(system) + kb
            map.show(FloatArray(4) { all[it].toFloat() / s.totalKb })
            val counts = listOf(null, s.of(Status.RUNNING).size, s.of(Status.EXCLUDED).size, s.of(Status.UNNEEDED).size, null)
            (all + s.availKb).forEachIndexed { i, v ->
                val known = s.scanned || i == 4
                legend[i].value.text = if (known) formatKb(v) else "–"
                legend[i].count.text = if (known) counts[i]?.let { "${it}個" } ?: "" else ""
            }
            map.contentDescription = "メモリの内訳。使用可能${formatKb(s.availKb)}、不要なアプリ${formatKb(kb[2])}"
        }
        button.isEnabled = !s.busy && s.root != Root.MISSING
        button.alpha = if (button.isEnabled) 1f else 0.45f
        button.text = if (s.busy) "止めています…" else "不要なアプリを止める"
        renderLog()
    }

    private fun renderLog() {
        val log = Engine.prefs.log().take(15)
        if (log == shownLog) return
        shownLog = log
        logBox.removeAllViews()
        if (log.isEmpty()) {
            logBox.put(a.label("まだ記録はありません。アプリを止めると、ここに時刻と量が残ります。", 14f, a.c(R.color.sub)), top = 8)
            return
        }
        log.forEachIndexed { i, e ->
            if (i > 0) logBox.put(a.divider(), h = a.dp(1))
            logBox.put(logRow(e))
        }
    }

    private fun logRow(e: LogEntry): LinearLayout = a.column {
        pad(0, 12)
        val what = if (e.kind == "圧縮") "${e.names.size}個を起動したまま圧縮" else "${e.count}個を停止"
        put(a.row {
            put(a.label(what, 15f), w = 0, weight = 1f)
            put(a.label("約${formatKb(e.freedKb)}", 15f, face = MEDIUM), w = WRAP_CONTENT)
        })
        val flags = DateUtils.FORMAT_SHOW_TIME or if (DateUtils.isToday(e.time)) 0 else DateUtils.FORMAT_SHOW_DATE
        val time = DateUtils.formatDateTime(a, e.time, flags)
        put(a.label("$time(${e.kind}) ${e.names.joinToString("、")}", 13f, a.c(R.color.sub)).apply {
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        }, top = 4)
    }
}
