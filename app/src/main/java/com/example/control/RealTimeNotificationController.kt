package com.example.control

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.model.NotificationItem
import kotlin.math.abs

sealed interface AppDeepLinkTarget {
    data class Watch(val videoId: String) : AppDeepLinkTarget
    data class Channel(val channelUid: String) : AppDeepLinkTarget
    data object Notifications : AppDeepLinkTarget
    data object Shorts : AppDeepLinkTarget
}

object DeepLinkParser {
    private val VALID_ID_REGEX = Regex("^[A-Za-z0-9_\\-]{1,128}$")

    const val EXTRA_DEEPLINK_TYPE = "view1on_deeplink_type"
    const val EXTRA_DEEPLINK_ID = "view1on_deeplink_id"

    fun parse(intent: Intent?): AppDeepLinkTarget? {
        if (intent == null) return null

        val extraType = intent.getStringExtra(EXTRA_DEEPLINK_TYPE)?.trim()?.lowercase()
        val extraId = intent.getStringExtra(EXTRA_DEEPLINK_ID)?.trim().orEmpty()
        when (extraType) {
            "watch" -> if (VALID_ID_REGEX.matches(extraId)) return AppDeepLinkTarget.Watch(extraId)
            "channel" -> if (VALID_ID_REGEX.matches(extraId)) return AppDeepLinkTarget.Channel(extraId)
            "notifications" -> return AppDeepLinkTarget.Notifications
            "shorts" -> return AppDeepLinkTarget.Shorts
        }

        val uri = intent.data ?: return null
        return parseUri(uri)
    }

    fun parseUri(uri: Uri): AppDeepLinkTarget? {
        val scheme = uri.scheme?.lowercase().orEmpty()
        if (scheme != "https" && scheme != "view1on") return null
        if (scheme == "https" && uri.host?.lowercase() != "view1on.app") return null

        val segments = uri.pathSegments.orEmpty().filter { it.isNotBlank() }
        val head = if (scheme == "view1on") uri.host?.lowercase().orEmpty() else segments.firstOrNull()?.lowercase().orEmpty()
        val tail = if (scheme == "view1on") segments.firstOrNull().orEmpty() else segments.getOrNull(1).orEmpty()

        return when (head) {
            "watch" -> if (VALID_ID_REGEX.matches(tail)) AppDeepLinkTarget.Watch(tail) else null
            "channel" -> if (VALID_ID_REGEX.matches(tail)) AppDeepLinkTarget.Channel(tail) else null
            "notifications" -> AppDeepLinkTarget.Notifications
            "shorts" -> AppDeepLinkTarget.Shorts
            else -> null
        }
    }
}

/**
 * Manages Notification Channels, Android 13+ permission checks, real-time OS notifications
 * (both foreground & background process alerts), and sanitized deep-link PendingIntents.
 */
class RealTimeNotificationController(
    context: Context,
    private val vault: SecureSessionVault
) {
    private val appContext = context.applicationContext

    fun ensureChannelsCreated() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val alertsChannel = NotificationChannel(
                CHANNEL_ALERTS_ID,
                "VIEW1ON Real-Time Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Subscribers, likes, comments, security notices, and creator updates"
                enableVibration(true)
            }
            val syncChannel = NotificationChannel(
                CHANNEL_SYNC_ID,
                "Sync & Control Status",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Background queue sync and offline recovery alerts"
            }
            nm.createNotificationChannel(alertsChannel)
            nm.createNotificationChannel(syncChannel)
        }
    }

    fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(appContext).areNotificationsEnabled()
        }
    }

    /**
     * Emits OS notifications only for unseen unread items so existing history does not spam on startup.
     */
    fun dispatchUnseenRealtimeNotifications(items: List<NotificationItem>, isInitialLoad: Boolean) {
        if (items.isEmpty()) return
        val seen = vault.getSeenNotificationIds()
        if (isInitialLoad && seen.isEmpty()) {
            // Seed history quietly on first launch for the current user
            vault.markNotificationIdsSeen(items.map { it.id })
            return
        }

        val unseenUnread = items.filter { !it.isRead && it.id.isNotBlank() && !seen.contains(it.id) }
        if (unseenUnread.isEmpty()) return

        vault.markNotificationIdsSeen(unseenUnread.map { it.id })
        if (!hasNotificationPermission()) return

        unseenUnread.take(3).forEach { item ->
            showSystemNotification(
                notificationId = abs(item.id.hashCode()),
                title = item.title,
                body = item.body,
                targetVideoId = item.targetVideoId,
                targetChannelUid = item.targetChannelUid
            )
        }
    }

    fun showSystemNotification(
        notificationId: Int,
        title: String,
        body: String,
        targetVideoId: String? = null,
        targetChannelUid: String? = null
    ) {
        if (!hasNotificationPermission()) return
        ensureChannelsCreated()

        val launchIntent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            when {
                !targetVideoId.isNullOrBlank() -> {
                    putExtra(DeepLinkParser.EXTRA_DEEPLINK_TYPE, "watch")
                    putExtra(DeepLinkParser.EXTRA_DEEPLINK_ID, targetVideoId)
                }
                !targetChannelUid.isNullOrBlank() -> {
                    putExtra(DeepLinkParser.EXTRA_DEEPLINK_TYPE, "channel")
                    putExtra(DeepLinkParser.EXTRA_DEEPLINK_ID, targetChannelUid)
                }
                else -> {
                    putExtra(DeepLinkParser.EXTRA_DEEPLINK_TYPE, "notifications")
                }
            }
        }

        val pendingIntent = PendingIntent.getActivity(
            appContext,
            notificationId,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(appContext, CHANNEL_ALERTS_ID)
            .setSmallIcon(R.mipmap.ic_launcher_round)
            .setContentTitle(title.ifBlank { "VIEW1ON" })
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        runCatching {
            NotificationManagerCompat.from(appContext).notify(notificationId, builder.build())
        }
    }

    companion object {
        const val CHANNEL_ALERTS_ID = "view1on_alerts"
        const val CHANNEL_SYNC_ID = "view1on_sync"
    }
}
