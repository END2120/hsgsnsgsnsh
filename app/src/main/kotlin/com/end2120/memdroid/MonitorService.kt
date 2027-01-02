package com.end2120.memdroid

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.IBinder
import android.util.Log
import com.end2120.memdroid.core.Status
import com.end2120.memdroid.core.formatKb
import com.end2120.memdroid.ui.MainActivity

/** 常時管理のあいだEngineを生かし続け、状況を通知に出す。 */
class MonitorService : Service() {
    private var shown = ""
    private val listener: (Snapshot) -> Unit = { update(it) }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "常時管理", NotificationManager.IMPORTANCE_LOW).apply {
                description = "使用可能なメモリと、管理の状況を表示します。"
                setShowBadge(false)
            }
        )
        startForeground(ID, build(Engine.snapshot), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        Engine.addListener(listener)
        Engine.kick()
    }

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        when (i?.action) {
            ACTION_CLEAN -> Engine.cleanNow { _, _ -> }
            ACTION_PAUSE -> { Engine.setRealtime(false); return START_NOT_STICKY }
        }
        if (!Engine.prefs.realtime) { stopSelf(); return START_NOT_STICKY }
        return START_STICKY
    }

    override fun onDestroy() {
        Engine.removeListener(listener)
        super.onDestroy()
    }

    private fun title(s: Snapshot) =
        if (s.totalKb == 0L) "メモリを確認しています" else "使用可能 ${formatKb(s.availKb)}(${s.availPercent}%)"

    private fun text(s: Snapshot) = when {
        s.busy -> "不要なアプリを止めています"
        s.root == Root.MISSING -> "root権限を待っています。許可されると自動で始まります。"
        s.recentsUnreadable -> "起動中のアプリを確認できないため、停止を見送っています。"
        !s.scanned -> "アプリの状態を確認しています"
        else -> "起動中 ${s.of(Status.RUNNING).size}、除外 ${s.of(Status.EXCLUDED).size}、不要 ${s.of(Status.UNNEEDED).size}"
    }

    private fun update(s: Snapshot) {
        val key = title(s) + text(s)
        if (key == shown) return
        shown = key
        getSystemService(NotificationManager::class.java).notify(ID, build(s))
    }

    private fun build(s: Snapshot): Notification {
        fun service(action: String, code: Int) = PendingIntent.getService(
            this, code, Intent(this, MonitorService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE
        )
        val icon = Icon.createWithResource(this, R.drawable.ic_stat)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(icon)
            .setContentTitle(title(s))
            .setContentText(text(s))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .addAction(Notification.Action.Builder(icon, "不要なアプリを止める", service(ACTION_CLEAN, 1)).build())
            .addAction(Notification.Action.Builder(icon, "常時管理をオフ", service(ACTION_PAUSE, 2)).build())
            .build()
    }

    companion object {
        private const val CHANNEL = "monitor"
        private const val ID = 1
        private const val ACTION_CLEAN = "clean"
        private const val ACTION_PAUSE = "pause"

        fun start(ctx: Context) {
            try {
                ctx.startForegroundService(Intent(ctx, MonitorService::class.java))
            } catch (e: Exception) {
                Log.w(TAG, "service start refused: ${e.message}")
            }
        }

        fun stop(ctx: Context) { ctx.stopService(Intent(ctx, MonitorService::class.java)) }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        val p = Engine.prefs
        if (!p.realtime) return
        if (i.action == Intent.ACTION_MY_PACKAGE_REPLACED || p.flag(Prefs.START_ON_BOOT)) MonitorService.start(ctx)
    }
}
