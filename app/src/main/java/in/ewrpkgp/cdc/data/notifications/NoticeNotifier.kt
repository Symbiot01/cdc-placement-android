package `in`.ewrpkgp.cdc.data.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import `in`.ewrpkgp.cdc.MainActivity
import `in`.ewrpkgp.cdc.R
import `in`.ewrpkgp.cdc.data.erp.ErpParsers
import `in`.ewrpkgp.cdc.data.model.PlacementNotice

interface NoticeAlertSink {
    fun canPostNotifications(): Boolean
    fun notifyNewNotices(notices: List<PlacementNotice>): Int
    fun notifyAuthAttentionNeeded(reason: String)
    fun cancelNoticeNotification(noticeId: String) = Unit
}

class AndroidNoticeNotifier(private val context: Context) : NoticeAlertSink {

    private val appContext = context.applicationContext

    init {
        ensureChannels()
    }

    fun ensureChannels() {
        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val noticesChannel = NotificationChannel(
            CHANNEL_NOTICES,
            "CDC Placement Notices",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Alerts whenever a new placement notice, shortlist, or test schedule is posted on ERP."
            enableVibration(true)
            setShowBadge(true)
        }

        val statusChannel = NotificationChannel(
            CHANNEL_STATUS,
            "Background Sync Status",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Low-priority reminders if ERP needs manual OTP sign-in."
            setShowBadge(false)
        }

        nm.createNotificationChannel(noticesChannel)
        nm.createNotificationChannel(statusChannel)
    }

    override fun canPostNotifications(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return NotificationManagerCompat.from(appContext).areNotificationsEnabled()
    }

    override fun notifyNewNotices(notices: List<PlacementNotice>): Int {
        val nowMs = System.currentTimeMillis()
        val recentNotices = notices.filter { ErpParsers.isNoticeWithinRecentWindow(it.whenText, nowMs) }
        if (recentNotices.isEmpty() || !canPostNotifications()) return 0
        ensureChannels()
        val nm = NotificationManagerCompat.from(appContext)
        var posted = 0

        // Post up to 5 individual rich notifications (newest last so newest is on top)
        val toShow = recentNotices.take(5).reversed()
        for (notice in toShow) {
            val notifKey = notice.id.ifBlank { ErpParsers.noticeDedupKey(notice) }
            val notifId = NOTICE_ID_BASE + (notifKey.hashCode() and 0x0FFFFFFF)
            val title = buildString {
                append(notice.company.ifBlank { "CDC General" })
                if (notice.category.isNotBlank()) append(" · ${notice.category}")
            }
            val body = notice.notice.ifBlank { notice.preview }.take(900)

            val openIntent = Intent(appContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(EXTRA_OPEN_TAB, "notices")
                putExtra(EXTRA_NOTICE_ID, notice.id)
                putExtra(EXTRA_NOTICE_QUERY, notice.company)
            }
            val pendingIntent = PendingIntent.getActivity(
                appContext,
                notifId,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val builder = NotificationCompat.Builder(appContext, CHANNEL_NOTICES)
                .setSmallIcon(R.drawable.ic_stat_cdc_notice)
                .setContentTitle(title)
                .setContentText(notice.preview.ifBlank { body })
                .setStyle(
                    NotificationCompat.BigTextStyle()
                        .bigText(body)
                        .setSummaryText(
                            if (notice.hasAttachment) "Has attachment · ${notice.whenText}".trim(' ', '·')
                            else notice.whenText
                        )
                )
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setGroup(GROUP_NOTICES)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(pendingIntent)

            runCatching {
                nm.notify(notifId, builder.build())
                posted++
            }
        }

        if (recentNotices.size > 1 && posted > 0) {
            val summaryIntent = Intent(appContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(EXTRA_OPEN_TAB, "notices")
            }
            val summaryPending = PendingIntent.getActivity(
                appContext,
                SUMMARY_NOTIFICATION_ID,
                summaryIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val summary = NotificationCompat.Builder(appContext, CHANNEL_NOTICES)
                .setSmallIcon(R.drawable.ic_stat_cdc_notice)
                .setContentTitle("${recentNotices.size} new CDC placement notices")
                .setContentText(recentNotices.take(3).joinToString(", ") { it.company })
                .setGroup(GROUP_NOTICES)
                .setGroupSummary(true)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(summaryPending)
                .build()
            runCatching { nm.notify(SUMMARY_NOTIFICATION_ID, summary) }
        }

        return posted
    }

    override fun cancelNoticeNotification(noticeId: String) {
        if (noticeId.isBlank()) return
        val notifId = NOTICE_ID_BASE + (noticeId.hashCode() and 0x0FFFFFFF)
        runCatching {
            NotificationManagerCompat.from(appContext).cancel(notifId)
        }
    }

    override fun notifyAuthAttentionNeeded(reason: String) {
        if (!canPostNotifications()) return
        ensureChannels()
        val openIntent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            appContext,
            AUTH_ALERT_NOTIFICATION_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notif = NotificationCompat.Builder(appContext, CHANNEL_STATUS)
            .setSmallIcon(R.drawable.ic_stat_cdc_notice)
            .setContentTitle("CDC background sync paused")
            .setContentText(reason)
            .setStyle(NotificationCompat.BigTextStyle().bigText(reason))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(pendingIntent)
            .build()
        runCatching { NotificationManagerCompat.from(appContext).notify(AUTH_ALERT_NOTIFICATION_ID, notif) }
    }

    companion object {
        const val CHANNEL_NOTICES = "cdc_notices"
        const val CHANNEL_STATUS = "cdc_background_status"
        const val GROUP_NOTICES = "in.ewrpkgp.cdc.NOTICES"
        const val EXTRA_OPEN_TAB = "extra_open_tab"
        const val EXTRA_NOTICE_ID = "extra_notice_id"
        const val EXTRA_NOTICE_QUERY = "extra_notice_query"
        private const val NOTICE_ID_BASE = 20_000
        private const val SUMMARY_NOTIFICATION_ID = 19_999
        private const val AUTH_ALERT_NOTIFICATION_ID = 19_998
    }
}
