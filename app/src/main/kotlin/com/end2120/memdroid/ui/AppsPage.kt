package com.end2120.memdroid.ui

import android.app.AlertDialog
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.util.LruCache
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.RadioButton
import android.widget.TextView
import com.end2120.memdroid.AppInfo
import com.end2120.memdroid.AppState
import com.end2120.memdroid.Engine
import com.end2120.memdroid.R
import com.end2120.memdroid.Root
import com.end2120.memdroid.Snapshot
import com.end2120.memdroid.core.Rule
import com.end2120.memdroid.core.Status
import com.end2120.memdroid.core.formatKb
import java.util.concurrent.Executors

class AppsPage(private val a: MainActivity) : Page {
    private enum class Filter(val title: String) { ACTIVE("動作中"), ALL("すべて"), EXCLUDED("除外"), STOP("常に停止") }
    private class Item(val info: AppInfo, val state: AppState?, val rule: Rule)

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val icons = LruCache<String, Drawable>(300)
    private var installed: List<AppInfo> = emptyList()
    private var loaded = false
    private var filter = Filter.ACTIVE
    private var query = ""
    private var items: List<Item> = emptyList()

    private val chips = Filter.entries.map { f ->
        a.label(f.title, 14f).apply {
            gravity = Gravity.CENTER
            minHeight = a.dp(40)
            pad(14, 0)
            setOnClickListener { filter = f; render(Engine.snapshot); list.setSelection(0) }
        }
    }
    private val empty = a.label("", 15f, a.c(R.color.sub)).apply { pad(20, 24) }

    private val adapter = object : BaseAdapter() {
        override fun getCount() = items.size
        override fun getItem(i: Int) = items[i]
        override fun getItemId(i: Int) = items[i].info.pkg.hashCode().toLong()
        override fun hasStableIds() = true
        override fun getView(i: Int, old: View?, parent: ViewGroup): View {
            val h = old?.tag as? Holder ?: Holder()
            h.bind(items[i])
            return h.row
        }
    }
    private val list: ListView = ListView(a).apply {
        divider = null
        selector = a.ripple(null)
        adapter = this@AppsPage.adapter
        setOnItemClickListener { _, _, i, _ -> choose(items[i]) }
    }

    private inner class Holder {
        val icon = ImageView(a)
        val name = a.label("", 16f).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
        val status = a.label("", 13f, a.c(R.color.sub))
        val rule = a.label("", 14f)
        val row: LinearLayout = a.row {
            pad(20, 10)
            minimumHeight = a.dp(64)
            put(icon, w = a.dp(40), h = a.dp(40), end = 14)
            put(a.column { put(name); put(status, top = 3) }, w = 0, weight = 1f)
            put(rule, w = WRAP_CONTENT, start = 12)
        }
        init { row.tag = this }

        fun bind(it: Item) {
            name.text = it.info.label
            status.text = describe(it)
            rule.text = if (it.state?.status == Status.SYSTEM) "対象外" else ruleName(it.rule)
            rule.setTextColor(a.c(when (it.rule) {
                Rule.AUTO -> R.color.sub
                Rule.EXCLUDE -> R.color.m_running
                Rule.STOP -> R.color.ink
            }))
            rule.typeface = if (it.rule == Rule.AUTO) android.graphics.Typeface.DEFAULT else MEDIUM
            bindIcon(it.info.pkg)
        }

        private fun bindIcon(pkg: String) {
            icon.tag = pkg
            val hit = icons.get(pkg)
            icon.setImageDrawable(hit)
            if (hit != null) return
            io.execute {
                val d = try { a.packageManager.getApplicationIcon(pkg) } catch (_: Exception) { null } ?: return@execute
                main.post { icons.put(pkg, d); if (icon.tag == pkg) icon.setImageDrawable(d) }
            }
        }
    }

    private fun ruleName(r: Rule) = when (r) { Rule.AUTO -> "自動"; Rule.EXCLUDE -> "除外"; Rule.STOP -> "常に停止" }

    private fun describe(it: Item): String {
        val s = it.state ?: return if (Engine.snapshot.scanned) "停止中" else "状態は未確認"
        val what = when {
            s.held -> "すぐ復活するため見送り中"
            s.status == Status.SYSTEM -> "端末の動作に必要"
            s.status == Status.RUNNING -> "起動中"
            s.status == Status.EXCLUDED -> "起動したまま"
            else -> "不要"
        }
        return "$what、${formatKb(s.costKb)}"
    }

    private val search = EditText(a).apply {
        hint = "アプリを検索"
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        textSize = 16f
        setTextColor(a.c(R.color.ink))
        setHintTextColor(a.c(R.color.sub))
        background = a.shape(a.c(R.color.surface), 10, a.c(R.color.line))
        pad(14, 0)
        addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(e: Editable) { query = e.toString().trim(); render(Engine.snapshot) }
            override fun beforeTextChanged(s: CharSequence?, i: Int, n: Int, m: Int) {}
            override fun onTextChanged(s: CharSequence?, i: Int, n: Int, m: Int) {}
        })
    }

    override val view = a.column {
        put(a.pageTitle("アプリ"))
        put(search, h = a.dp(46), start = 20, end = 20)
        put(a.row { chips.forEachIndexed { i, c -> put(c, w = WRAP_CONTENT, start = if (i == 0) 0 else 8) } }, top = 12, bottom = 8, start = 20, end = 20)
        put(empty)
        put(list, h = 0, weight = 1f)
    }

    override fun onShow() {
        io.execute {
            val l = Engine.packages.listable()
            main.post { installed = l; loaded = true; render(Engine.snapshot) }
        }
    }

    override fun render(s: Snapshot) {
        val rules = Engine.prefs.rules()
        val running = s.apps.associateBy { it.pkg }
        val byPkg = LinkedHashMap<String, AppInfo>()
        installed.forEach { byPkg[it.pkg] = it }
        for (st in s.apps) if (st.pkg !in byPkg && st.pkg != a.packageName) Engine.packages.info(st.pkg)?.let { byPkg[st.pkg] = it }
        for (p in rules.keys) if (p !in byPkg) Engine.packages.info(p)?.let { byPkg[p] = it }

        items = byPkg.values
            .map { Item(it, running[it.pkg], rules[it.pkg] ?: Rule.AUTO) }
            .filter {
                when (filter) {
                    Filter.ACTIVE -> it.state != null
                    Filter.ALL -> true
                    Filter.EXCLUDED -> it.rule == Rule.EXCLUDE
                    Filter.STOP -> it.rule == Rule.STOP
                }
            }
            .filter { query.isEmpty() || it.info.label.contains(query, true) || it.info.pkg.contains(query, true) }
            .sortedWith(if (filter == Filter.ACTIVE) compareByDescending { it.state!!.costKb } else compareBy(String.CASE_INSENSITIVE_ORDER) { it.info.label })
        adapter.notifyDataSetChanged()

        chips.forEachIndexed { i, chip ->
            val on = Filter.entries[i] == filter
            chip.background = a.ripple(a.shape(a.c(if (on) R.color.ink else R.color.bg), 10, if (on) null else a.c(R.color.line)))
            chip.setTextColor(a.c(if (on) R.color.on_ink else R.color.ink))
            chip.isSelected = on
        }
        empty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        empty.text = when {
            !loaded -> "アプリを読み込んでいます"
            query.isNotEmpty() -> "「$query」に一致するアプリはありません。"
            filter == Filter.EXCLUDED -> "除外したアプリはありません。「すべて」からアプリを選んで追加できます。"
            filter == Filter.STOP -> "常に停止するアプリはありません。「すべて」からアプリを選んで追加できます。"
            Engine.snapshot.root == Root.MISSING -> "root権限が許可されると、動作中のアプリが表示されます。"
            else -> "アプリの状態を確認しています"
        }
    }

    private fun choose(item: Item) {
        val locked = item.state?.status == Status.SYSTEM || item.info.pkg in ESSENTIAL_HINT
        var dialog: AlertDialog? = null
        fun option(r: Rule, title: String, desc: String, enabled: Boolean = true) = a.row {
            pad(20, 12)
            put(RadioButton(a).apply { isChecked = item.rule == r; isClickable = false; isFocusable = false }, w = WRAP_CONTENT, end = 8)
            put(a.column { put(a.label(title, 16f)); put(a.label(desc, 13f, a.c(R.color.sub)), top = 4) }, w = 0, weight = 1f)
            alpha = if (enabled) 1f else 0.45f
            isEnabled = enabled
            if (enabled) {
                background = a.ripple(null)
                setOnClickListener {
                    if (r != item.rule) Engine.setRule(item.info.pkg, r)
                    dialog?.dismiss()
                    render(Engine.snapshot)
                }
            }
        }
        val body = a.column {
            pad(0, 8)
            put(option(Rule.AUTO, "自動", "使っていないときだけ止めます。通知は基本的に届きます。"))
            put(option(Rule.EXCLUDE, "除外", "起動したままにします。Memdroidは止めません。"))
            put(option(Rule.STOP, "常に停止",
                if (locked) "端末の動作に必要なため選べません。"
                else "使い終わるたびに強制停止します。次に開くまで、通知やアラームは届きません。", !locked))
        }
        dialog = AlertDialog.Builder(a).setTitle(item.info.label).setView(body).setNegativeButton("閉じる", null).show()
    }

    private companion object {
        val ESSENTIAL_HINT = setOf("com.android.systemui", "com.android.settings", "com.google.android.gms")
    }
}
