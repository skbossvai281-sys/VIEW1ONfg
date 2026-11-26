package com.example.ui.screens.admin

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.AdminAccessStatus
import com.example.data.repository.AdminDashboardSnapshot

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminOverviewTab(
    adminAccess: AdminAccessStatus,
    snap: AdminDashboardSnapshot?
) {
    val metrics = snap?.analyticsSummary
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("admin_overview_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (adminAccess.isMainOwner) "Main Owner Console" else "Active Admin Session",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    Text("Role: ${adminAccess.roleLabel.ifBlank { "Task Admin" }}")
                    Text("Email Verified: ${if (adminAccess.emailVerified) "Yes" else "Pending Verification"}")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        adminAccess.permissions.forEach { perm ->
                            Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(8.dp)) {
                                Text(
                                    perm.shortTabLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Text(
                "Platform Live Overview (14 KPIs)",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
        }

        item {
            val kpis = listOf(
                "Total Users" to "${metrics?.totalUsers ?: 0}",
                "Active Users" to "${metrics?.activeUsers ?: 0}",
                "Total Admins" to "${metrics?.totalAdmins ?: 1}",
                "Total Videos" to "${metrics?.totalVideos ?: 0}",
                "Total Posts" to "${metrics?.totalPosts ?: 0}",
                "Total Likes" to "${metrics?.totalLikes ?: 0L}",
                "Total Comments" to "${metrics?.totalComments ?: 0L}",
                "Total Views" to "${metrics?.totalViews ?: 0L}",
                "Total Shares" to "${metrics?.totalShares ?: 0L}",
                "Total Followers" to "${metrics?.totalFollowers ?: 0L}",
                "New Users Today" to "${metrics?.newUsersToday ?: 0}",
                "Pending Reports" to "${metrics?.openReports ?: 0}",
                "Blocked Users" to "${metrics?.blockedUsers ?: 0}",
                "Open Tickets" to "${metrics?.openSupportTickets ?: 0}"
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                kpis.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        pair.forEach { (label, value) ->
                            Card(
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(value, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
                                }
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        item {
            Card(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Daily / Weekly / Monthly Statistics", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                    HorizontalDivider(Modifier.padding(vertical = 4.dp))
                    Text("Daily Active Users (24h): ${metrics?.dailyActiveUsers ?: 0}")
                    Text("Weekly Active Users (7d): ${metrics?.weeklyActiveUsers ?: 0}")
                    Text("Monthly Active Users (30d): ${metrics?.monthlyActiveUsers ?: 0}")
                    Text("Daily Video Uploads: ${metrics?.dailyVideoUploads ?: 0} • Monthly Uploads: ${metrics?.monthlyVideoUploads ?: 0}")
                    Text("Views from Recent Uploads (24h / 30d): ${metrics?.dailyViewsEstimate ?: 0L} / ${metrics?.monthlyViewsEstimate ?: 0L}")
                    Text("Security Alerts Unresolved: ${metrics?.unresolvedSecurityAlerts ?: 0} • Pending Monetization: ${metrics?.pendingMonetizations ?: 0}")
                }
            }
        }
    }
}

@Composable
fun AdminAnalyticsTab(snap: AdminDashboardSnapshot?) {
    val summary = snap?.analyticsSummary
    val videos = snap?.videos.orEmpty()
    val channels = snap?.channels.orEmpty()
    val users = snap?.users.orEmpty()

    val topViewed = videos.sortedByDescending { it.viewsCount }.take(5)
    val topLiked = videos.sortedByDescending { it.likesCount }.take(5)
    val topCommented = videos.sortedByDescending { it.commentsCount }.take(5)
    val mostActiveUsers = channels.sortedByDescending { it.totalViews + it.videoCount * 100 }.take(5)

    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val errorColor = MaterialTheme.colorScheme.error

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("admin_analytics_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("User Activity & Retention", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                    Text("Daily Active Users (DAU): ${summary?.dailyActiveUsers ?: 0}")
                    Text("Weekly Active Users (WAU): ${summary?.weeklyActiveUsers ?: 0}")
                    Text("Monthly Active Users (MAU): ${summary?.monthlyActiveUsers ?: 0}")
                    Text("New Registrations Today: ${summary?.newUsersToday ?: 0} • Total Users: ${summary?.totalUsers ?: users.size}")
                    Text("Daily Uploads: ${summary?.dailyVideoUploads ?: 0} • Monthly Uploads: ${summary?.monthlyVideoUploads ?: 0}")
                    Text("Daily Recent Views: ${summary?.dailyViewsEstimate ?: 0L} • Monthly Recent Views: ${summary?.monthlyViewsEstimate ?: 0L}")
                }
            }
        }

        item {
            Card(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("User Growth & Account Health Chart", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                    MetricBarChart(
                        bars = listOf(
                            Triple("Active", (summary?.activeUsers ?: 0).toFloat(), primaryColor),
                            Triple("New 24h", (summary?.newUsersToday ?: 0).toFloat(), tertiaryColor),
                            Triple("Suspended", (summary?.suspendedUsers ?: 0).toFloat(), secondaryColor),
                            Triple("Blocked", (summary?.blockedUsers ?: 0).toFloat(), errorColor)
                        )
                    )
                }
            }
        }

        item {
            Card(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Video Growth Chart (Uploads & Views)", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                    MetricBarChart(
                        bars = listOf(
                            Triple("24h Upl", (summary?.dailyVideoUploads ?: 0).toFloat(), tertiaryColor),
                            Triple("30d Upl", (summary?.monthlyVideoUploads ?: 0).toFloat(), primaryColor),
                            Triple("All Vid", (summary?.totalVideos ?: 0).toFloat(), secondaryColor),
                            Triple("Posts", (summary?.totalPosts ?: 0).toFloat(), MaterialTheme.colorScheme.onSurfaceVariant)
                        )
                    )
                }
            }
        }

        item {
            Card(shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Video & Community Engagement Chart", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                    MetricBarChart(
                        bars = listOf(
                            Triple("Views", (summary?.totalViews ?: 0L).toFloat(), primaryColor),
                            Triple("Likes", (summary?.totalLikes ?: 0L).toFloat(), tertiaryColor),
                            Triple("Comments", (summary?.totalComments ?: 0L).toFloat(), secondaryColor),
                            Triple("Shares", (summary?.totalShares ?: 0L).toFloat(), MaterialTheme.colorScheme.onSurfaceVariant)
                        )
                    )
                }
            }
        }

        item {
            LeaderboardCard(
                title = "Most Viewed Videos",
                rows = topViewed.map { "${it.title} (${it.creatorName})" to "${it.viewsCount} views" }
            )
        }
        item {
            LeaderboardCard(
                title = "Most Liked Videos",
                rows = topLiked.map { "${it.title} (${it.creatorName})" to "${it.likesCount} likes" }
            )
        }
        item {
            LeaderboardCard(
                title = "Most Commented Videos",
                rows = topCommented.map { "${it.title} (${it.creatorName})" to "${it.commentsCount} comments" }
            )
        }
        item {
            LeaderboardCard(
                title = "Most Active Creators",
                rows = mostActiveUsers.map { "${it.channelName} (${it.handle})" to "${it.videoCount} videos • ${it.totalViews} views" }
            )
        }
    }
}

@Composable
private fun MetricBarChart(bars: List<Triple<String, Float, Color>>) {
    val maxVal = bars.maxOfOrNull { it.second }?.coerceAtLeast(1f) ?: 1f
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(130.dp)
        ) {
            val count = bars.size.coerceAtLeast(1)
            val slotWidth = size.width / count
            val barWidth = (slotWidth * 0.5f).coerceAtLeast(16f)
            val usableHeight = size.height - 12f
            bars.forEachIndexed { idx, (_, value, color) ->
                val ratio = (value / maxVal).coerceIn(0f, 1f)
                val barHeight = (usableHeight * ratio).coerceAtLeast(6f)
                val left = idx * slotWidth + (slotWidth - barWidth) / 2f
                val top = size.height - barHeight
                drawRoundRect(
                    color = color,
                    topLeft = Offset(left, top),
                    size = Size(barWidth, barHeight),
                    cornerRadius = CornerRadius(10f, 10f)
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            bars.forEach { (label, value, _) ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(value.toLong().toString(), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
                    Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun LeaderboardCard(title: String, rows: List<Pair<String, String>>) {
    Card(shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
            if (rows.isEmpty()) {
                Text("No activity data recorded yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                rows.forEachIndexed { index, (label, metric) ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("${index + 1}. $label", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        Text(metric, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}
