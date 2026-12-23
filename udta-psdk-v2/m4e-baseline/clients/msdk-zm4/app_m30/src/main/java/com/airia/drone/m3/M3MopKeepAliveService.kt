package com.airia.drone.m3

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder

/**
 * MOP 链路常驻服务(前台)。
 *
 * 解决的问题: MOP 管道属于 App 进程, 用户从最近任务里划掉 App 时进程被系统杀掉
 * (实测 exit-info: reason=USER REQUESTED, description=remove task), 管道随之销毁;
 * 下次打开 App 必须重新 connectPipeline, 也就必须重新付一次 RELIABLE 通道首包
 * 协商成本 —— 这就是"每次重开 App 都要预热 15~25 秒"的来源。
 *
 * 前台服务让已经建好的 MOP 管道
 * 在 App 退到后台/任务被划掉后继续存活, 从而只预热一次。
 *
 * 生命周期与"断开"按钮绑定: M3WidgetControlActivity 的断开按钮会 stopService,
 * 避免用户明确不要链路时进程还长期驻留。
 */
class M3MopKeepAliveService : Service() {
    private var cloudRelay: M3CloudStatusRelay? = null

    override fun onCreate() {
        super.onCreate()
        startForeground(NOTIFICATION_ID, buildNotification())
        cloudRelay = M3CloudStatusRelay.create(this)?.also { it.start() }
    }

    /** 不自动重建: 进程被杀后没有 SDK 上下文, 重建出来的连接也建不起来, 由下次打开 App 触发 */
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_NOT_STICKY

    override fun onDestroy() {
        cloudRelay?.stop()
        cloudRelay = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun buildNotification(): Notification {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            // IMPORTANCE_MIN: 静默常驻, 不响铃不弹横幅, 状态栏也不占用图标位
            val channel = NotificationChannel(
                CHANNEL_ID, "妙算链路常驻", NotificationManager.IMPORTANCE_MIN
            ).apply {
                setShowBadge(false)
                description = "保持 MOP 通道常驻, 避免重复预热"
            }
            nm.createNotificationChannel(channel)
        }
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setContentTitle("妙算链路常驻")
            .setContentText("MOP 通道 8888 保持连接, 避免重复预热")
            .setSmallIcon(applicationInfo.icon)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "m3_mop_keepalive"
        private const val NOTIFICATION_ID = 0x3A31

        fun start(context: Context) {
            val intent = Intent(context, M3MopKeepAliveService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, M3MopKeepAliveService::class.java))
        }
    }
}
