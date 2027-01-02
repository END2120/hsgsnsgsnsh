package com.end2120.memdroid

import android.content.Context
import android.content.SharedPreferences
import com.end2120.memdroid.core.Policy
import com.end2120.memdroid.core.Rule
import com.end2120.memdroid.core.Strength
import org.json.JSONArray
import org.json.JSONObject

enum class Timing { ALWAYS, LOW_ONLY }

data class LogEntry(val time: Long, val kind: String, val count: Int, val freedKb: Long, val names: List<String>)

class Prefs(ctx: Context) {
    val sp: SharedPreferences = ctx.getSharedPreferences("memdroid", Context.MODE_PRIVATE)

    var realtime: Boolean
        get() = sp.getBoolean("realtime", false)
        set(v) = sp.edit().putBoolean("realtime", v).apply()

    var timing: Timing
        get() = if (sp.getString("timing", null) == "LOW_ONLY") Timing.LOW_ONLY else Timing.ALWAYS
        set(v) = sp.edit().putString("timing", v.name).apply()

    /** 使用可能メモリがこの割合(%)を下回ったら「空きが少ない」とみなす。 */
    var lowPercent: Int
        get() = sp.getInt("lowPercent", 25)
        set(v) = sp.edit().putInt("lowPercent", v).apply()

    var graceSec: Int
        get() = sp.getInt("graceSec", 60)
        set(v) = sp.edit().putInt("graceSec", v).apply()

    var strength: Strength
        get() = Strength.entries.find { it.name == sp.getString("strength", null) } ?: Strength.NORMAL
        set(v) = sp.edit().putString("strength", v.name).apply()

    fun flag(key: String, default: Boolean = true) = sp.getBoolean(key, default)
    fun setFlag(key: String, v: Boolean) = sp.edit().putBoolean(key, v).apply()

    val policy: Policy
        get() = Policy(strength, flag(PROTECT_RECENTS), flag(INCLUDE_PREINSTALLED))

    fun rules(): Map<String, Rule> {
        val m = HashMap<String, Rule>()
        sp.getStringSet("stop", emptySet())!!.forEach { m[it] = Rule.STOP }
        sp.getStringSet("exclude", emptySet())!!.forEach { m[it] = Rule.EXCLUDE }
        return m
    }

    fun setRule(pkg: String, rule: Rule) {
        fun edited(key: String, add: Boolean): Set<String> {
            val s = HashSet(sp.getStringSet(key, emptySet())!!)
            if (add) s.add(pkg) else s.remove(pkg)
            return s
        }
        sp.edit()
            .putStringSet("exclude", edited("exclude", rule == Rule.EXCLUDE))
            .putStringSet("stop", edited("stop", rule == Rule.STOP))
            .apply()
    }

    fun set(key: String): Set<String> = HashSet(sp.getStringSet(key, emptySet())!!)
    fun putSet(key: String, v: Set<String>) = sp.edit().putStringSet(key, v).apply()

    fun log(): List<LogEntry> = try {
        val a = JSONArray(sp.getString("log", "[]"))
        List(a.length()) { i ->
            val o = a.getJSONObject(i)
            val n = o.getJSONArray("n")
            LogEntry(o.getLong("t"), o.getString("k"), o.getInt("c"), o.getLong("f"), List(n.length()) { n.getString(it) })
        }
    } catch (_: Exception) {
        emptyList()
    }

    fun addLog(e: LogEntry) {
        val a = JSONArray()
        (listOf(e) + log()).take(40).forEach {
            a.put(
                JSONObject().put("t", it.time).put("k", it.kind).put("c", it.count)
                    .put("f", it.freedKb).put("n", JSONArray(it.names.take(12)))
            )
        }
        sp.edit().putString("log", a.toString()).apply()
    }

    companion object {
        const val PROTECT_RECENTS = "protectRecents"
        const val INCLUDE_PREINSTALLED = "includePreinstalled"
        const val COMPACT = "compact"
        const val CLEAN_ON_SCREEN_OFF = "cleanOnScreenOff"
        const val START_ON_BOOT = "startOnBoot"

        /** Memdroidがバックグラウンド実行を制限したアプリ(元に戻すときに使う)。 */
        const val RESTRICTED = "restricted"
        /** Memdroidが無効にした機能のパッケージ。 */
        const val DISABLED = "disabled"
    }
}
