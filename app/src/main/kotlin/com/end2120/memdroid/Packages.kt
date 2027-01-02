package com.end2120.memdroid

import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import android.view.inputmethod.InputMethodManager

data class AppInfo(val pkg: String, val label: String, val preinstalled: Boolean, val launchable: Boolean)

/** インストール済みアプリの情報。パッケージの増減があれば作り直す。 */
class Packages(private val ctx: Context) {
    private val pm = ctx.packageManager
    private val infos = HashMap<String, AppInfo?>()
    private val uidPkgs = HashMap<Int, List<String>>()
    private var essential: Set<String> = emptySet()
    private var refreshedAt = 0L

    @Synchronized fun info(pkg: String): AppInfo? = infos.getOrPut(pkg) {
        try {
            val ai = pm.getApplicationInfo(pkg, PackageManager.MATCH_DISABLED_COMPONENTS)
            toInfo(ai, pm.getLaunchIntentForPackage(pkg) != null)
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
    }

    private fun toInfo(ai: ApplicationInfo, launchable: Boolean) = AppInfo(
        ai.packageName,
        ai.loadLabel(pm).toString().replace('\n', ' '),
        ai.flags and ApplicationInfo.FLAG_SYSTEM != 0,
        launchable,
    )

    @Synchronized fun packagesOf(uid: Int): List<String> =
        uidPkgs.getOrPut(uid) { pm.getPackagesForUid(uid)?.toList() ?: emptyList() }

    @Synchronized fun invalidate() {
        infos.clear()
        uidPkgs.clear()
        refreshedAt = 0
    }

    /** アプリ一覧画面に出すもの:自分で入れたアプリと、ホームから開けるアプリ。 */
    fun listable(): List<AppInfo> {
        val launcher = pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0
        ).mapTo(HashSet()) { it.activityInfo.packageName }
        return pm.getInstalledApplications(0)
            .filter { it.packageName != ctx.packageName }
            .filter { it.flags and ApplicationInfo.FLAG_SYSTEM == 0 || it.packageName in launcher }
            .map { toInfo(it, it.packageName in launcher) }
    }

    /** 止めると端末の動作に響くもの。設定に関係なく止めない。 */
    @Synchronized fun essential(now: Long): Set<String> {
        if (essential.isNotEmpty() && now - refreshedAt < 5 * 60_000) return essential
        refreshedAt = now
        val s = HashSet(FIXED)
        s += ctx.packageName
        fun add(block: () -> String?) { try { block()?.let { s += it } } catch (_: Exception) {} }
        fun addList(key: String) = add {
            Settings.Secure.getString(ctx.contentResolver, key)?.split(':')
                ?.forEach { s += it.substringBefore('/') }
            null
        }
        add { pm.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName }
        add { ctx.getSystemService(InputMethodManager::class.java).currentInputMethodInfo?.packageName }
        add { Settings.Secure.getString(ctx.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.substringBefore('/') }
        add { ctx.getSystemService(TelecomManager::class.java).defaultDialerPackage }
        add { Telephony.Sms.getDefaultSmsPackage(ctx) }
        add { WallpaperManager.getInstance(ctx).wallpaperInfo?.packageName }
        addList(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        addList("enabled_notification_listeners")
        // rootを維持しているアプリ(KernelSU、DFRootなど)
        for (ai in pm.getInstalledApplications(0)) {
            if (ai.flags and ApplicationInfo.FLAG_SYSTEM != 0) continue
            val name = (ai.packageName + " " + ai.loadLabel(pm)).lowercase()
            if (ROOT_TOOLS.any { it in name }) s += ai.packageName
        }
        essential = s
        return s
    }

    private companion object {
        val FIXED = setOf(
            "android", "com.android.systemui", "com.android.phone", "com.android.shell",
            "com.google.android.gms", "com.google.android.gsf", "com.google.android.webview",
            "com.google.android.ext.services", "com.google.android.permissioncontroller",
            "com.android.permissioncontroller", "com.android.providers.media.module",
            "com.google.android.providers.media.module",
        )
        val ROOT_TOOLS = listOf("kernelsu", "dfroot", "ksunext", "sukisu", "magisk", "apatch")
    }
}
