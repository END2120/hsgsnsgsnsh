package com.end2120.memdroid

import com.end2120.memdroid.core.*
import org.junit.Assert.*
import org.junit.Test

class CoreTest {
    private val p = Policy()

    @Test fun excludedAppIsNeverUnneeded() {
        for (adj in listOf(-800, 0, 100, 200, 500, 700, 900, 999))
            assertEquals(Status.EXCLUDED, classify(adj, Rule.EXCLUDE, false, false, false, p))
    }

    @Test fun appInUseIsKept() {
        for (adj in listOf(0, 50, 100, 200, 225, 250, 300, 400))
            assertEquals(Status.RUNNING, classify(adj, Rule.AUTO, false, false, false, p))
    }

    @Test fun appLeftInRecentsIsKept() {
        for (rule in listOf(Rule.AUTO, Rule.STOP))
            assertEquals(Status.RUNNING, classify(950, rule, false, false, true, p))
        assertEquals(Status.UNNEEDED, classify(950, Rule.AUTO, false, false, true, p.copy(protectRecents = false)))
    }

    @Test fun cachedAppIsUnneeded() {
        assertEquals(Status.UNNEEDED, classify(900, Rule.AUTO, false, true, false, p))
        assertEquals(Status.SYSTEM, classify(900, Rule.AUTO, false, true, false, p.copy(includePreinstalled = false)))
    }

    @Test fun strengthDecidesWhetherServicesStop() {
        assertEquals(Status.RUNNING, classify(500, Rule.AUTO, false, false, false, p))
        assertEquals(Status.UNNEEDED, classify(500, Rule.AUTO, false, false, false, p.copy(strength = Strength.STRONG)))
        assertEquals(Status.RUNNING, classify(800, Rule.AUTO, false, false, false, p.copy(strength = Strength.GENTLE)))
    }

    @Test fun stopRuleSparesTheAppOnScreen() {
        assertEquals(Status.RUNNING, classify(0, Rule.STOP, false, false, false, p))
        assertEquals(Status.RUNNING, classify(100, Rule.STOP, false, false, false, p))
        assertEquals(Status.UNNEEDED, classify(200, Rule.STOP, false, false, false, p))
    }

    @Test fun essentialAndPersistentAreSystem() {
        assertEquals(Status.SYSTEM, classify(900, Rule.STOP, true, true, false, p))
        assertEquals(Status.SYSTEM, classify(-800, Rule.STOP, false, true, false, p))
    }

    @Test fun parsesScan() {
        val out = """
            #ADJ
            /proc/1/oom_score_adj:-1000
            /proc/4321/oom_score_adj:905
            #ST
            /proc/1/status:Uid:	0	0	0	0
            /proc/4321/status:Uid:	10234	10234	10234	10234
            /proc/4321/status:RssAnon:	  120000 kB
            /proc/4321/status:VmSwap:	   34000 kB
            #PS
              PID NAME
                1 init
             4321 com.example.app:remote
        """.trimIndent()
        val r = Parsers.scan(out).associateBy { it.pid }
        assertEquals(Proc(4321, 10234, "com.example.app:remote", 905, 120000, 34000), r[4321])
        assertEquals(0, r[1]!!.uid)
    }

    @Test fun parsesUsageAndEstimates() {
        val out = "/proc/77/smaps_rollup:Pss_Anon:          81234 kB\n/proc/77/smaps_rollup:SwapPss:            3000 kB\n"
        assertEquals(mapOf(77 to Usage(81234, 3000)), Parsers.usage(out))
        assertEquals(82234, Usage(81234, 3000).costKb)
        val zygote = Proc(9, 0, "zygote64", -1000, 50_000, 0)
        assertEquals(Usage(100_000, 0), Parsers.estimate(Proc(1, 10001, "a", 900, 150_000, 0), zygote))
        assertEquals(Usage(0, 0), Parsers.estimate(Proc(1, 10001, "a", 900, 40_000, 0), zygote))
    }

    @Test fun parsesRecents() {
        val out = """
            ACTIVITY MANAGER RECENT TASKS (dumpsys activity recents)
              Recent tasks:
              * Recent #0: Task{3b0 #9 type=standard A=10161:com.a.b U=0}
                mActivityComponent=com.hidden.app/.Main
              Visible recent tasks (most recent first):
              * RecentTaskInfo #0: 
                id=9 userId=0 hasTask=true lastActiveTime=1
                baseIntent=Intent { act=android.intent.action.MAIN cmp=com.a.b/.MainActivity }
                baseActivity={com.a.b/com.a.b.MainActivity}
        """.trimIndent()
        assertEquals(setOf("com.a.b"), Parsers.recents(out))
    }

    @Test fun unreadableRecentsIsNotEmptyRecents() {
        assertNull(Parsers.recents("Can't find service: activity"))
        assertNull(Parsers.recents("ACTIVITY MANAGER RECENT TASKS\n * Recent #0: something new"))
        assertEquals(emptySet<String>(), Parsers.recents("ACTIVITY MANAGER RECENT TASKS (dumpsys activity recents)\n"))
    }

    @Test fun rejectsUnsafePackageNames() {
        assertTrue(Parsers.isSafePackageName("com.end2120.memdroid"))
        assertTrue(Parsers.isSafePackageName("android"))
        for (bad in listOf("a;reboot", "a b", "", "\$(id)", "a\nb", "-p")) assertFalse(bad, Parsers.isSafePackageName(bad))
    }

    @Test fun respawnGuardBacksOff() {
        val g = RespawnGuard(maxRespawns = 3, holdMs = 1000)
        assertTrue(g.allow("a", 0, 100)); g.killed("a", 0)
        assertTrue(g.allow("a", 50, 100)); g.killed("a", 50)
        assertTrue(g.allow("a", 100, 100)); g.killed("a", 100)
        assertFalse(g.allow("a", 150, 100))
        assertTrue(g.isHeld("a", 600))
        assertTrue(g.allow("a", 1200, 100))
    }

    @Test fun parsesMeminfo() {
        assertEquals(11_600_000L to 4_200_000L, Parsers.meminfo("MemTotal:       11600000 kB\nMemFree: 1 kB\nMemAvailable:    4200000 kB\n"))
    }
}
