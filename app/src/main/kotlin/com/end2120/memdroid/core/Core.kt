package com.end2120.memdroid.core

/** 1つのプロセス。メモリ量はKB。 */
data class Proc(
    val pid: Int,
    val uid: Int,
    val name: String,
    val adj: Int,
    val anonKb: Long,
    val swapKb: Long,
)

/** そのプロセスを止めたときに空く分。ramKbは物理メモリ、swapKbはzRAMへ圧縮する前の量。 */
data class Usage(val ramKb: Long, val swapKb: Long) {
    /** zRAM上では平均して1/3ほどに圧縮されている。 */
    val costKb get() = ramKb + swapKb / 3
}

/** ユーザーがアプリごとに決めた扱い。 */
enum class Rule { AUTO, EXCLUDE, STOP }

/** ある時点でのアプリの扱い。UNNEEDEDだけが停止の対象になる。 */
enum class Status { SYSTEM, RUNNING, EXCLUDED, UNNEEDED }

/** 止める範囲。cutはoom_score_adjの下限(Androidが付ける「不要度」で、大きいほど不要)。 */
enum class Strength(val cut: Int) { GENTLE(900), NORMAL(700), STRONG(500) }

data class Policy(
    val strength: Strength = Strength.NORMAL,
    val protectRecents: Boolean = true,
    val includePreinstalled: Boolean = true,
)

/** oom_score_adjの境界(AOSPのProcessListと同じ値)。 */
object Adj {
    const val PERCEPTIBLE = 200 // 音楽再生・通話など、画面外でもユーザーが気づく処理
    const val SERVICE = 500     // これ未満は「いま使われている」
    const val BACKGROUND = 700  // 画面から離れたアプリ
}

fun classify(
    minAdj: Int,
    rule: Rule,
    essential: Boolean,
    preinstalled: Boolean,
    inRecents: Boolean,
    policy: Policy,
): Status = when {
    rule == Rule.EXCLUDE -> Status.EXCLUDED
    essential || minAdj < 0 -> Status.SYSTEM
    policy.protectRecents && inRecents -> Status.RUNNING
    rule == Rule.STOP -> if (minAdj >= Adj.PERCEPTIBLE) Status.UNNEEDED else Status.RUNNING
    minAdj < Adj.SERVICE -> Status.RUNNING
    preinstalled && !policy.includePreinstalled -> Status.SYSTEM
    minAdj >= policy.strength.cut -> Status.UNNEEDED
    else -> Status.RUNNING
}

object Parsers {
    const val SCAN_COMMAND =
        "echo '#ADJ'; /system/bin/grep -sH '' /proc/[0-9]*/oom_score_adj; " +
            "echo '#ST'; /system/bin/grep -sHE '^(Uid|RssAnon|VmSwap):' /proc/[0-9]*/status; " +
            "echo '#PS'; /system/bin/ps -A -w -o PID,NAME"

    /** SCAN_COMMANDの出力を読む。rootでないと他アプリの情報が出ないので、空なら失敗とみなす。 */
    fun scan(text: String): List<Proc> {
        class Row { var uid = -1; var adj = Int.MIN_VALUE; var anon = 0L; var swap = 0L; var name = "" }

        val rows = HashMap<Int, Row>(1024)
        var section = ""
        for (line in text.lineSequence()) {
            if (line.isEmpty()) continue
            if (line[0] == '#') { section = line; continue }
            if (section == "#PS") {
                val t = line.trim()
                val sp = t.indexOf(' ')
                if (sp <= 0) continue
                val pid = t.substring(0, sp).toIntOrNull() ?: continue
                rows[pid]?.name = t.substring(sp + 1).trim()
                continue
            }
            if (!line.startsWith("/proc/")) continue
            val slash = line.indexOf('/', 6)
            val colon = line.indexOf(':', 6)
            if (slash < 0 || colon < slash) continue
            val pid = line.substring(6, slash).toIntOrNull() ?: continue
            val value = line.substring(colon + 1)
            if (section == "#ADJ") {
                rows.getOrPut(pid) { Row() }.adj = value.trim().toIntOrNull() ?: continue
            } else if (section == "#ST") {
                val row = rows[pid] ?: continue
                val key = value.substringBefore(':')
                val num = firstNumber(value, key.length + 1) ?: continue
                when (key) {
                    "Uid" -> row.uid = num.toInt()
                    "RssAnon" -> row.anon = num
                    "VmSwap" -> row.swap = num
                }
            }
        }
        return rows.mapNotNull { (pid, r) ->
            if (r.uid < 0 || r.adj == Int.MIN_VALUE || r.name.isEmpty()) null
            else Proc(pid, r.uid, r.name, r.adj, r.anon, r.swap)
        }
    }

    /**
     * 他のプロセスと共有している分を除いた使用量を読むコマンド。
     * RssAnonはzygoteと共有している約50MBを全アプリで重複して数えてしまうため、量の表示には使わない。
     */
    fun usageCommand(pids: Collection<Int>) =
        "/system/bin/grep -sHE '^(Pss_Anon|SwapPss):' " + pids.joinToString(" ") { "/proc/$it/smaps_rollup" }

    fun usage(text: String): Map<Int, Usage> {
        val ram = HashMap<Int, Long>()
        val swap = HashMap<Int, Long>()
        for (line in text.lineSequence()) {
            if (!line.startsWith("/proc/")) continue
            val pid = line.substring(6).substringBefore('/').toIntOrNull() ?: continue
            val value = line.substringAfter(':')
            val n = firstNumber(value, value.indexOf(':') + 1) ?: continue
            if (value.startsWith("Pss_Anon:")) ram[pid] = n else if (value.startsWith("SwapPss:")) swap[pid] = n
        }
        return ram.mapValues { (pid, r) -> Usage(r, swap[pid] ?: 0) }
    }

    /** 実測前の概算。zygoteから引き継いだ分を差し引く。 */
    fun estimate(p: Proc, zygote: Proc?): Usage {
        val all = p.anonKb + p.swapKb
        if (all <= 0) return Usage(0, 0)
        val own = (all - (zygote?.let { it.anonKb + it.swapKb } ?: 0)).coerceAtLeast(0)
        return Usage(own * p.anonKb / all, own * p.swapKb / all)
    }

    private fun firstNumber(s: String, from: Int): Long? {
        var i = from
        while (i < s.length && !s[i].isDigit()) i++
        val start = i
        while (i < s.length && s[i].isDigit()) i++
        return if (i > start) s.substring(start, i).toLongOrNull() else null
    }

    private val COMPONENT = Regex(
        """(?:cmp=|mActivityComponent=|realActivity=\{?|baseActivity=(?:ComponentInfo)?\{?|topActivity=(?:ComponentInfo)?\{?)([A-Za-z][\w.]*)/"""
    )

    /**
     * 「最近使ったアプリ」に残っているパッケージ。読み取れない形式ならnullを返す。
     * nullのときに呼び出し側が停止を見送れるよう、「履歴が空」とは区別する。
     */
    fun recents(text: String): Set<String>? {
        if (!text.contains("RECENT TASKS", ignoreCase = true)) return null
        // 実際に履歴画面へ出るタスクの一覧があればそちらを使う
        val visible = text.indexOf("Visible recent tasks")
        val body = if (visible >= 0) text.substring(visible) else text
        val found = COMPONENT.findAll(body).map { it.groupValues[1] }.toSet()
        if (found.isNotEmpty()) return found
        val hasTasks = body.contains("Recent #") || body.contains("RecentTaskInfo #")
        return if (hasTasks) null else emptySet()
    }

    /** /proc/meminfoから(全体KB, 使用可能KB)。 */
    fun meminfo(text: String): Pair<Long, Long>? {
        var total = -1L
        var avail = -1L
        for (line in text.lineSequence()) {
            if (line.startsWith("MemTotal:")) total = firstNumber(line, 9) ?: -1
            else if (line.startsWith("MemAvailable:")) avail = firstNumber(line, 13) ?: -1
        }
        return if (total > 0 && avail >= 0) total to avail else null
    }

    private val PACKAGE = Regex("""[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z0-9_]+)*""")

    /** rootシェルへ渡してよいパッケージ名か。 */
    fun isSafePackageName(s: String) = s.length < 256 && PACKAGE.matches(s)
}

/** 止めてもすぐ復活するアプリを見分け、止め続けて電池を減らすのを防ぐ。 */
class RespawnGuard(
    private val maxRespawns: Int = 3,
    private val holdMs: Long = 30 * 60_000L,
) {
    private class Entry(var killedAt: Long, var count: Int = 0, var heldUntil: Long = 0)

    private val map = HashMap<String, Entry>()

    fun isHeld(pkg: String, now: Long) = (map[pkg]?.heldUntil ?: 0) > now

    /** 停止対象に挙がったときに呼ぶ。falseなら今回は見送る。 */
    fun allow(pkg: String, now: Long, windowMs: Long): Boolean {
        val e = map[pkg] ?: return true
        if (e.heldUntil > now) return false
        if (now - e.killedAt > windowMs) { e.count = 0; return true }
        e.count++
        if (e.count >= maxRespawns) {
            e.heldUntil = now + holdMs
            e.count = 0
            return false
        }
        return true
    }

    fun killed(pkg: String, now: Long) {
        map.getOrPut(pkg) { Entry(now) }.killedAt = now
    }

    fun clear() = map.clear()
}

fun formatKb(kb: Long): String {
    val v = kb.coerceAtLeast(0)
    return if (v >= 1_000_000) "%.1f GB".format(v / 1_048_576.0) else "${(v + 512) / 1024} MB"
}
