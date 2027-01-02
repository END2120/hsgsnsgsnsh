package com.end2120.memdroid

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.util.Log
import com.end2120.memdroid.core.Adj
import com.end2120.memdroid.core.Parsers
import com.end2120.memdroid.core.Proc
import com.end2120.memdroid.core.RespawnGuard
import com.end2120.memdroid.core.Rule
import com.end2120.memdroid.core.Status
import com.end2120.memdroid.core.classify
import java.io.File
import java.util.concurrent.CopyOnWriteArraySet

enum class Root { CHECKING, OK, MISSING }

data class AppState(
    val pkg: String,
    val label: String,
    val status: Status,
    val rule: Rule,
    val anonKb: Long,
    val minAdj: Int,
    val held: Boolean,
    val procs: List<Proc>,
) {
    /** 止めたときに戻る量の目安。zRAM上の分は圧縮されているため1/3で見積もる。 */
    val costKb get() = anonKb + procs.sumOf { it.swapKb } / 3
}

data class Snapshot(
    val totalKb: Long = 0,
    val availKb: Long = 0,
    val root: Root = Root.CHECKING,
    val apps: List<AppState> = emptyList(),
    val scanned: Boolean = false,
    val recentsUnreadable: Boolean = false,
    val busy: Boolean = false,
) {
    val availPercent get() = if (totalKb > 0) (availKb * 100 / totalKb).toInt() else 100
    fun of(s: Status) = apps.filter { it.status == s }
}

/** 監視と停止の中心。画面が閉じていても、MonitorServiceが動いている間は働き続ける。 */
@SuppressLint("StaticFieldLeak")
object Engine {
    private lateinit var ctx: Context
    lateinit var prefs: Prefs
        private set
    lateinit var packages: Packages
        private set

    private val worker = HandlerThread("engine", Process.THREAD_PRIORITY_BACKGROUND).apply { start() }
    private val h = Handler(worker.looper)
    private val main = Handler(Looper.getMainLooper())
    private val shell = RootShell()
    private val guard = RespawnGuard()

    @Volatile var snapshot = Snapshot()
        private set
    private val listeners = CopyOnWriteArraySet<(Snapshot) -> Unit>()

    @Volatile private var uiVisible = false
    @Volatile private var screenOn = true
    private var lastScan = 0L
    private var lastRootTry = -1_000_000L
    private val unneededSince = HashMap<String, Long>()
    private val compactedAt = HashMap<Int, Long>()
    private val tick = Runnable { onTick() }

    private val now get() = SystemClock.elapsedRealtime()

    fun init(context: Context) {
        ctx = context.applicationContext
        prefs = Prefs(ctx)
        packages = Packages(ctx)
        screenOn = ctx.getSystemService(PowerManager::class.java).isInteractive

        ctx.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                screenOn = i.action == Intent.ACTION_SCREEN_ON
                if (screenOn) kick()
                else if (prefs.realtime && prefs.flag(Prefs.CLEAN_ON_SCREEN_OFF)) h.postDelayed({
                    if (!screenOn) guarded { if (scan()) clean("画面オフ", force = true) }
                }, 20_000)
            }
        }, IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF) })

        ctx.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) { h.post { packages.invalidate() } }
        }, IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply {
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        })
    }

    // ---- 画面・サービスからの操作 ----

    fun addListener(l: (Snapshot) -> Unit) { listeners += l; l(snapshot) }
    fun removeListener(l: (Snapshot) -> Unit) { listeners -= l }

    fun setUiVisible(v: Boolean) { uiVisible = v; kick() }

    fun setRealtime(v: Boolean) {
        prefs.realtime = v
        if (v) MonitorService.start(ctx) else MonitorService.stop(ctx)
        kick()
    }

    fun kick() { h.removeCallbacks(tick); h.post(tick) }

    fun retryRoot() {
        h.post { lastRootTry = -1_000_000L; if (!shell.isOpen) publish { it.copy(root = Root.CHECKING) } }
        kick()
    }

    /** 「不要なアプリを止める」ボタン。結果はメインスレッドで返る。 */
    fun cleanNow(done: (count: Int, freedKb: Long) -> Unit) {
        publish { it.copy(busy = true) }
        h.post {
            var result = 0 to 0L
            guarded {
                lastRootTry = -1_000_000L
                if (ensureRoot() && scan()) result = clean("手動", force = true)
            }
            publish { it.copy(busy = false) }
            main.post { done(result.first, result.second) }
        }
    }

    fun setRule(pkg: String, rule: Rule) {
        prefs.setRule(pkg, rule)
        h.post {
            guarded { applyRestriction(pkg, rule) }
            lastScan = 0
        }
        kick()
    }

    /** 機能の有効・無効を切り替える。失敗したら理由を返す。 */
    fun setFeature(f: Feature, enable: Boolean, done: (error: String?) -> Unit) {
        h.post {
            var error: String? = "root権限を確認できませんでした。"
            guarded { if (ensureRoot()) error = switchPackages(f.packages, enable) }
            main.post { done(error) }
        }
    }

    fun restoreAll(done: (error: String?) -> Unit) {
        h.post {
            var error: String? = "root権限を確認できませんでした。"
            guarded {
                if (ensureRoot()) {
                    error = switchPackages(prefs.set(Prefs.DISABLED).toList(), true)
                    prefs.set(Prefs.RESTRICTED).forEach { applyRestriction(it, Rule.AUTO) }
                    prefs.putSet("stop", emptySet())
                }
            }
            lastScan = 0
            main.post { done(error) }
        }
        kick()
    }

    fun isEnabled(pkg: String): Boolean? = try {
        ctx.packageManager.getApplicationInfo(pkg, PackageManager.MATCH_DISABLED_COMPONENTS).enabled
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

    // ---- 監視 ----

    private fun guarded(block: () -> Unit) {
        try { block() } catch (e: Exception) { Log.e(TAG, "engine", e) }
    }

    private fun publish(f: (Snapshot) -> Snapshot) {
        val s = synchronized(this) { f(snapshot).also { snapshot = it } }
        main.post { listeners.forEach { it(s) } }
    }

    private fun onTick() {
        h.removeCallbacks(tick)
        val realtime = prefs.realtime
        if (!realtime && !uiVisible) { shell.close(); return }
        guarded {
            readMemory()
            val low = snapshot.availPercent < prefs.lowPercent
            val every = when {
                uiVisible -> 5_000L
                low -> 15_000L
                else -> 30_000L
            }
            if (now - lastScan >= every && ensureRoot() && scan() && realtime) clean(if (low) "空き不足" else "自動", force = false)
        }
        h.postDelayed(tick, when {
            uiVisible -> 3_000L
            !screenOn -> 5 * 60_000L
            else -> 10_000L
        })
    }

    private fun readMemory() {
        val m = Parsers.meminfo(File("/proc/meminfo").readText()) ?: return
        publish { it.copy(totalKb = m.first, availKb = m.second) }
    }

    private fun ensureRoot(): Boolean {
        if (shell.isOpen) return true
        // 起動直後などrootが後から使えるようになる場合に備え、間隔をあけて試し続ける
        if (now - lastRootTry < if (uiVisible) 10_000 else 60_000) return false
        lastRootTry = now
        val ok = shell.open()
        Log.i(TAG, "root=$ok")
        publish { if (ok) it.copy(root = Root.OK) else it.copy(root = Root.MISSING, apps = emptyList(), scanned = false) }
        return ok
    }

    private fun scan(): Boolean {
        val out = shell.run(Parsers.SCAN_COMMAND) ?: return rootLost()
        val procs = Parsers.scan(out)
        if (procs.isEmpty()) { Log.w(TAG, "scan returned nothing: ${out.take(200)}"); return false }
        val policy = prefs.policy
        var recents: Set<String>? = emptySet()
        if (policy.protectRecents) {
            val dump = shell.run(RootShell.service("dumpsys -t 5 activity recents")) ?: return rootLost()
            recents = Parsers.recents(dump)
            if (recents == null) Log.w(TAG, "recents unreadable: ${dump.take(300)}")
        }
        val rules = prefs.rules()
        val t = now
        val essential = packages.essential(t)

        val grouped = HashMap<String, MutableList<Proc>>()
        for (p in procs) {
            // 本人(ユーザー0)の通常アプリだけを扱う。セキュリティフォルダやデュアルメッセンジャーは対象外
            if (p.uid !in Process.FIRST_APPLICATION_UID..Process.LAST_APPLICATION_UID) continue
            val owners = packages.packagesOf(p.uid)
            val base = p.name.substringBefore(':')
            val pkg = if (base in owners) base else owners.singleOrNull() ?: continue
            grouped.getOrPut(pkg) { ArrayList(2) }.add(p)
        }
        val apps = grouped.mapNotNull { (pkg, list) ->
            val info = packages.info(pkg) ?: return@mapNotNull null
            val rule = rules[pkg] ?: Rule.AUTO
            val adj = list.minOf { it.adj }
            val status = classify(adj, rule, pkg in essential, info.preinstalled, recents?.contains(pkg) ?: false, policy)
            AppState(pkg, info.label, status, rule, list.sumOf { it.anonKb }, adj, guard.isHeld(pkg, t), list)
        }
        for (a in apps) if (a.status == Status.UNNEEDED) unneededSince.putIfAbsent(a.pkg, t) else unneededSince.remove(a.pkg)
        unneededSince.keys.retainAll(grouped.keys)
        lastScan = now
        publish { it.copy(root = Root.OK, apps = apps, scanned = true, recentsUnreadable = recents == null) }
        return true
    }

    private fun rootLost(): Boolean {
        publish { it.copy(root = Root.MISSING, apps = emptyList(), scanned = false) }
        return false
    }

    // ---- 停止 ----

    private fun clean(reason: String, force: Boolean): Pair<Int, Long> {
        val s = snapshot
        // 起動中のアプリを見分けられないときは、止めずに画面で知らせる
        if (s.recentsUnreadable) return 0 to 0L
        val t = now
        val low = s.availPercent < prefs.lowPercent
        val grace = if (force || low) 0L else prefs.graceSec * 1000L
        val targets = s.apps.filter { a ->
            if (a.status != Status.UNNEEDED || !Parsers.isSafePackageName(a.pkg)) return@filter false
            if (t - (unneededSince[a.pkg] ?: t) < grace) return@filter false
            if (force) return@filter true
            if (a.rule == Rule.STOP) return@filter true
            if (prefs.timing == Timing.LOW_ONLY && !low) return@filter false
            a.costKb >= MIN_COST_KB && guard.allow(a.pkg, t, 180_000L + grace)
        }
        var stopped = 0
        var freed = 0L
        if (targets.isNotEmpty()) {
            // 「自動」はam kill:使用中なら停止側でも拒否され、通知の受信も続く
            val cmd = targets.joinToString("\n") { a ->
                RootShell.service(
                    if (a.rule == Rule.STOP) "cmd activity force-stop --user 0 ${a.pkg}"
                    else "cmd activity kill --user 0 ${a.pkg}"
                )
            }
            val out = shell.run(cmd, 30_000) ?: return 0 to 0L.also { rootLost() }
            if (out.isNotBlank()) Log.w(TAG, "stop output: ${out.take(300)}")
            targets.forEach { guard.killed(it.pkg, t) }
            SystemClock.sleep(1_200)
            if (!scan()) return 0 to 0L
            val alive = snapshot.apps.flatMapTo(HashSet()) { a -> a.procs.map { it.pid } }
            val gone = targets.filter { a -> a.procs.any { it.pid !in alive } }
            stopped = gone.size
            freed = gone.sumOf { a -> a.procs.filter { it.pid !in alive }.sumOf { it.anonKb + it.swapKb / 3 } }
            Log.i(TAG, "stopped[$reason] ${gone.joinToString(",") { it.pkg }} freedKb=$freed of ${targets.size} targets")
            if (stopped > 0) prefs.addLog(LogEntry(System.currentTimeMillis(), reason, stopped, freed, gone.sortedByDescending { it.costKb }.map { it.label }))
        }
        if (prefs.flag(Prefs.COMPACT) && (force || low)) freed += compact()
        readMemory()
        return stopped to freed
    }

    /** 起動中・除外のアプリを止めずに、裏にある分のメモリをzRAMへ圧縮する。 */
    private fun compact(): Long {
        val t = now
        val procs = snapshot.apps
            .filter { it.status == Status.RUNNING || it.status == Status.EXCLUDED }
            .flatMap { a -> a.procs.filter { it.adj >= Adj.BACKGROUND && it.anonKb >= 80_000 } }
            .filter { t - (compactedAt[it.pid] ?: -COMPACT_INTERVAL_MS) >= COMPACT_INTERVAL_MS }
        if (procs.isEmpty()) return 0
        shell.run(procs.joinToString("\n") { RootShell.service("cmd activity compact full ${it.pid}") }, 30_000)
            ?: return 0L.also { rootLost() }
        procs.forEach { compactedAt[it.pid] = t }
        compactedAt.values.removeAll { t - it > COMPACT_INTERVAL_MS }
        SystemClock.sleep(2_000)
        if (!scan()) return 0
        val after = snapshot.apps.flatMap { it.procs }.associateBy { it.pid }
        // 圧縮後もzRAMに約1/3が残るため、その分を差し引く
        val saved = procs.sumOf { p -> ((p.anonKb - (after[p.pid]?.anonKb ?: p.anonKb)) * 2 / 3).coerceAtLeast(0) }
        Log.i(TAG, "compacted ${procs.size} procs savedKb=$saved")
        if (saved >= 10_000) prefs.addLog(LogEntry(System.currentTimeMillis(), "圧縮", procs.size, saved,
            snapshot.apps.filter { a -> a.procs.any { p -> procs.any { it.pid == p.pid } } }.map { it.label }))
        return saved
    }

    // ---- 恒久的な変更(元に戻せるよう記録する) ----

    private fun applyRestriction(pkg: String, rule: Rule) {
        if (!Parsers.isSafePackageName(pkg)) return
        val restricted = prefs.set(Prefs.RESTRICTED).toMutableSet()
        if (rule == Rule.STOP && pkg !in restricted) {
            if (!ensureRoot()) return
            val cur = shell.run(RootShell.service("cmd appops get --user 0 $pkg RUN_ANY_IN_BACKGROUND")) ?: return
            if (cur.contains("RUN_ANY_IN_BACKGROUND: ignore")) return // もともと制限済みなら触らない
            shell.run(RootShell.service("cmd appops set --user 0 $pkg RUN_ANY_IN_BACKGROUND ignore")) ?: return
            restricted += pkg
        } else if (rule != Rule.STOP && pkg in restricted) {
            if (!ensureRoot()) return
            shell.run(RootShell.service("cmd appops set --user 0 $pkg RUN_ANY_IN_BACKGROUND default")) ?: return
            restricted -= pkg
        } else return
        prefs.putSet(Prefs.RESTRICTED, restricted)
    }

    private fun switchPackages(pkgs: List<String>, enable: Boolean): String? {
        val disabled = prefs.set(Prefs.DISABLED).toMutableSet()
        val failed = ArrayList<String>()
        for (pkg in pkgs) {
            val current = isEnabled(pkg) ?: continue
            if (current == enable || !Parsers.isSafePackageName(pkg)) { if (enable) disabled -= pkg; continue }
            val out = shell.run(RootShell.service(if (enable) "pm enable --user 0 $pkg" else "pm disable-user --user 0 $pkg"))
            if (isEnabled(pkg) == enable) { if (enable) disabled -= pkg else disabled += pkg }
            else { failed += pkg; Log.w(TAG, "switch $pkg: $out") }
        }
        prefs.putSet(Prefs.DISABLED, disabled)
        packages.invalidate()
        lastScan = 0
        return if (failed.isEmpty()) null else "変更できませんでした:${failed.joinToString("、")}"
    }

    private const val MIN_COST_KB = 15_000L
    private const val COMPACT_INTERVAL_MS = 10 * 60_000L
}
