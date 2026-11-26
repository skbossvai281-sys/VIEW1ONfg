package com.example.ui.screens.admin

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.AdminAccessStatus
import com.example.data.model.AdminPermission
import com.example.data.model.PlatformSetting
import com.example.data.repository.AdminDashboardSnapshot
import com.example.ui.components.formatRelativeTime
import com.example.ui.viewmodel.AdminMonetizationViewModel

@Composable
fun AdminSecurityMonitoringTab(
    viewModel: AdminMonetizationViewModel,
    adminAccess: AdminAccessStatus,
    snap: AdminDashboardSnapshot?
) {
    val alerts = snap?.securityAlerts.orEmpty()
    val logins = snap?.loginHistory.orEmpty()
    val activities = snap?.activityLogs.orEmpty()
    val sessions = snap?.sessions.orEmpty()
    val audits = snap?.auditLogs.orEmpty()
    val securityEvents = snap?.securityEvents.orEmpty()
    val aiAuditLogs = snap?.aiAuditLogs.orEmpty()
    val securityBackups = snap?.securityBackups.orEmpty()
    val failedLogins = logins.count { it.loginStatus != "success" }
    val aiBlockedCount = aiAuditLogs.count { it.injectionDetected || it.decision == "block" }
    var resetEmail by remember { mutableStateOf("") }
    var lockdownReason by remember { mutableStateOf("Suspected credential compromise or abnormal admin traffic.") }
    var showLockdownConfirm by remember { mutableStateOf(false) }

    if (showLockdownConfirm && adminAccess.isMainOwner) {
        AlertDialog(
            onDismissRequest = { showLockdownConfirm = false },
            title = { Text("Activate Emergency Lockdown?") },
            text = {
                Text("This enables Maintenance Mode, disables media uploads, suspends all secondary admins, and revokes their Auth refresh tokens & active sessions. Requires sign-in within the last 5 minutes.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showLockdownConfirm = false
                        viewModel.triggerEmergencyLockdown(adminAccess, lockdownReason)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_emergency_lockdown_button")
                ) { Text("Confirm Lockdown") }
            },
            dismissButton = {
                TextButton(onClick = { showLockdownConfirm = false }) { Text("Cancel") }
            }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("admin_security_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant), shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Anti-Hacker Defense Posture", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                    Text("Zero Trust & Auth: Firebase Auth JWT + Play Integrity/reCAPTCHA App Check + Step-Up Owner Auth (300s) + Anti-Replay Nonces.", style = MaterialTheme.typography.bodySmall)
                    Text("Transport & Edge Defense: TLS-only Network Security Config + CSP/HSTS Headers + WAF/Rate Limits + SSRF/XSS/NoSQL Guards.", style = MaterialTheme.typography.bodySmall)
                    Text("Uploads & AI: Magic-Byte + EICAR/Script/Polyglot Quarantine + Nonced AI Prompt Isolation ($aiBlockedCount injection/block audit(s)).", style = MaterialTheme.typography.bodySmall)
                    Text("Email Verification / 2FA Gate: ${if (snap?.ownerConfig?.requireEmailVerificationForAdmins == true) "Enforced" else "Optional"} • Lockout Max Failed Attempts: ${snap?.ownerConfig?.maxFailedLoginAttempts ?: 5L}", style = MaterialTheme.typography.bodySmall)
                    Text("Failed Logins: $failedLogins • Active Sessions: ${sessions.count { it.active }} • Security Events: ${securityEvents.size}", style = MaterialTheme.typography.bodySmall)
                    Text("RBAC Matrix: ${AdminPermission.entries.size} granular task permissions enforced in firestore.rules & backend callables.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }

        if (adminAccess.isMainOwner) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Emergency Access Revocation & Lockdown (Owner Only)", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onErrorContainer)
                        Text("Immediately suspends secondary admins, revokes Auth refresh tokens & active sessions, pauses uploads, and enables maintenance mode.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                        OutlinedTextField(
                            value = lockdownReason,
                            onValueChange = { lockdownReason = it },
                            label = { Text("Lockdown Incident Reason") },
                            maxLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = { showLockdownConfirm = true },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.fillMaxWidth().testTag("emergency_lockdown_button")
                        ) { Text("Trigger Emergency Lockdown") }
                    }
                }
            }
        }

        item {
            Card(shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Send Firebase Password Reset Email", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                    OutlinedTextField(value = resetEmail, onValueChange = { resetEmail = it }, label = { Text("Target User / Admin Email") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Button(
                        onClick = { viewModel.sendPasswordReset(resetEmail); resetEmail = "" },
                        enabled = resetEmail.contains("@"),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Send Password Reset Link") }
                }
            }
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Security, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                Spacer(Modifier.width(8.dp))
                Text("Security Alerts & Suspicious Activity (${alerts.count { !it.resolved }} Open)", style = MaterialTheme.typography.titleMedium)
            }
        }
        if (alerts.isEmpty()) item { Text("No security alerts recorded.", style = MaterialTheme.typography.bodySmall) }
        items(alerts, key = { it.id }) { alert ->
            Card(colors = CardDefaults.cardColors(containerColor = if (alert.resolved) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.errorContainer)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Warning, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("${alert.severity.uppercase()} • ${alert.alertType}", style = MaterialTheme.typography.titleSmall)
                    }
                    Text(alert.message, style = MaterialTheme.typography.bodySmall)
                    if (!alert.resolved) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { viewModel.resolveSecurityAlert(adminAccess, alert.id) }) { Text("Resolve Alert") }
                            if (adminAccess.isMainOwner && alert.targetUid.isNotBlank()) {
                                OutlinedButton(onClick = { viewModel.revokeAllAdminSessions(adminAccess, alert.targetUid) }) { Text("Force Logout Target") }
                            }
                        }
                    }
                }
            }
        }

        item { HorizontalDivider(); Text("Security Events Feed (${securityEvents.size})", style = MaterialTheme.typography.titleMedium) }
        if (securityEvents.isEmpty()) item { Text("No server security events recorded yet.", style = MaterialTheme.typography.bodySmall) }
        items(securityEvents.take(20), key = { "evt_${it.id}" }) { evt ->
            Card {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("[${evt.severity.uppercase()}] ${evt.eventType}", style = MaterialTheme.typography.titleSmall)
                    Text("Actor: ${evt.actorUid.take(12)}… • Target: ${evt.targetUid.take(12)} • ${formatRelativeTime(evt.createdAt)}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        item { HorizontalDivider(); Text("AI Prompt-Injection & Moderation Audits (${aiAuditLogs.size})", style = MaterialTheme.typography.titleMedium) }
        if (aiAuditLogs.isEmpty()) item { Text("No AI security audits recorded yet.", style = MaterialTheme.typography.bodySmall) }
        items(aiAuditLogs.take(20), key = { "ai_${it.id}" }) { ai ->
            Text(
                "[${ai.decision.uppercase()}] ${ai.executionMode} • Injection: ${ai.injectionDetected} • ${ai.maskedActorEmail.ifBlank { ai.actorUid.take(10) }}",
                style = MaterialTheme.typography.bodySmall
            )
        }

        if (adminAccess.isMainOwner) {
            item { HorizontalDivider(); Text("Verified Cloud Backups (${securityBackups.size})", style = MaterialTheme.typography.titleMedium) }
            if (securityBackups.isEmpty()) item { Text("No verified server backup snapshots recorded yet.", style = MaterialTheme.typography.bodySmall) }
            items(securityBackups.take(10), key = { "bak_${it.id}" }) { bak ->
                Text(
                    "Backup ${bak.backupId.ifBlank { bak.id }} • sha256:${bak.sha256Checksum.take(12)} • ${bak.createdAtIso.ifBlank { formatRelativeTime(bak.createdAt) }}",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        item { HorizontalDivider(); Text("Active Device Sessions (${sessions.count { it.active }})", style = MaterialTheme.typography.titleMedium) }
        items(sessions.take(20), key = { "sess_${it.sessionId}" }) { sess ->
            Card {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("${sess.adminEmail.ifBlank { sess.adminUid }} • ${sess.deviceType}", style = MaterialTheme.typography.titleSmall)
                    Text("${sess.deviceName} • IP: ${sess.ipAddress} (${sess.networkType})", style = MaterialTheme.typography.bodySmall)
                    Text(
                        if (sess.revokedByOwner) "REVOKED BY OWNER" else if (sess.active) "ACTIVE" else "ENDED",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (sess.active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                    )
                    if (adminAccess.isMainOwner && sess.active) {
                        OutlinedButton(onClick = { viewModel.revokeSingleSession(adminAccess, sess.adminUid, sess.sessionId) }) { Text("Revoke Session") }
                    }
                }
            }
        }

        item { HorizontalDivider(); Text("Login History (${logins.size})", style = MaterialTheme.typography.titleMedium) }
        items(logins.take(20), key = { "log_${it.id}" }) { ev ->
            Text("[${ev.loginStatus.uppercase()}] ${ev.adminEmail.ifBlank { ev.adminUid }} • ${ev.deviceType} (${ev.deviceName})", style = MaterialTheme.typography.bodySmall)
        }

        item { HorizontalDivider(); Text("Activity & Audit Logs (${activities.size + audits.size})", style = MaterialTheme.typography.titleMedium) }
        items(activities.take(15), key = { "act_${it.id}" }) { act ->
            Text("${act.adminEmail.ifBlank { act.adminUid }} [${act.permissionUsed}] ${act.pageOpened}: ${act.details}", style = MaterialTheme.typography.bodySmall)
        }
        items(audits.take(15), key = { "aud_${it.id}" }) { log ->
            Text("${log.action}: ${log.summary}", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminCommentsTab(
    viewModel: AdminMonetizationViewModel,
    adminAccess: AdminAccessStatus,
    snap: AdminDashboardSnapshot?
) {
    var filter by remember { mutableStateOf("all") }
    var search by remember { mutableStateOf("") }
    val comments = snap?.comments.orEmpty()
    val reportedCommentIds = remember(snap?.reports) {
        snap?.reports.orEmpty().filter { it.targetType == "comment" }.map { it.targetId }.toSet()
    }
    val filtered = remember(comments, reportedCommentIds, filter, search) {
        val byStatus = when (filter) {
            "active" -> comments.filter { it.comment.status == "active" }
            "removed" -> comments.filter { it.comment.status != "active" }
            "reported" -> comments.filter { it.comment.id in reportedCommentIds }
            "spam" -> comments.filter { c ->
                val t = c.comment.text.lowercase()
                t.contains("http") || t.contains("free money") || t.contains("subscribe back") || t.contains("promo") || t.length > 260
            }
            else -> comments
        }
        val q = search.trim().lowercase()
        if (q.isEmpty()) byStatus else byStatus.filter {
            it.comment.authorUid.lowercase().contains(q) ||
                it.comment.authorName.lowercase().contains(q) ||
                it.comment.text.lowercase().contains(q)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("admin_comments_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text("Comment Moderation (${filtered.size}/${comments.size})", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(value = search, onValueChange = { search = it }, label = { Text("Search author, UID, or comment text") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("all" to "All", "active" to "Active", "reported" to "Reported", "removed" to "Blocked / Removed", "spam" to "Spam Heuristic").forEach { (k, l) ->
                    FilterChip(selected = filter == k, onClick = { filter = k }, label = { Text(l) })
                }
            }
        }
        if (filtered.isEmpty()) item { Text("No comments matching filter.", style = MaterialTheme.typography.bodySmall) }
        items(filtered, key = { "${it.videoId}_${it.comment.id}" }) { entry ->
            Card {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${entry.comment.authorName} (${entry.comment.authorUid.take(8)}…) on \"${entry.videoTitle}\"", style = MaterialTheme.typography.titleSmall)
                    Text(entry.comment.text, style = MaterialTheme.typography.bodyMedium)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Status: ${entry.comment.status} • ${formatRelativeTime(entry.comment.createdAt)}", style = MaterialTheme.typography.labelSmall)
                        val next = if (entry.comment.status == "active") "removed" else "active"
                        OutlinedButton(onClick = { viewModel.setCommentStatus(adminAccess, entry.videoId, entry.comment.id, next) }) {
                            Text(if (entry.comment.status == "active") "Block / Remove" else "Restore")
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminReportsTab(
    viewModel: AdminMonetizationViewModel,
    adminAccess: AdminAccessStatus,
    snap: AdminDashboardSnapshot?
) {
    var typeFilter by remember { mutableStateOf("all") }
    val reports = snap?.reports.orEmpty()
    val filtered = remember(reports, typeFilter) {
        if (typeFilter == "all") reports else reports.filter { it.targetType == typeFilter }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("admin_reports_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text("Report Management (${filtered.size})", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("all" to "All", "video" to "Videos", "post" to "Posts", "comment" to "Comments", "channel" to "Channels", "user" to "Users")
                    .forEach { (k, l) -> FilterChip(selected = typeFilter == k, onClick = { typeFilter = k }, label = { Text(l) }) }
            }
        }
        items(filtered, key = { it.id }) { report ->
            Card {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${report.targetType.uppercase()} • ${report.reason} (${report.status.uppercase()})", style = MaterialTheme.typography.titleSmall)
                    Text("Target ID: ${report.targetId} • Reported by: ${report.reporterUid.take(10)}…", style = MaterialTheme.typography.bodySmall)
                    if (!report.details.isNullOrBlank()) Text(report.details, style = MaterialTheme.typography.bodySmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Button(onClick = { viewModel.resolveReport(adminAccess, report.id, "action_taken") }) { Text("Accept") }
                        OutlinedButton(onClick = { viewModel.resolveReport(adminAccess, report.id, "dismissed") }) { Text("Reject") }
                        OutlinedButton(
                            onClick = { viewModel.executeReportEnforcement(adminAccess, report, "remove_content") },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                        ) { Text("Remove Content") }
                        OutlinedButton(
                            onClick = { viewModel.executeReportEnforcement(adminAccess, report, "block_user") },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                        ) { Text("Block Owner") }
                    }
                }
            }
        }
    }
}

@Composable
fun AdminMonetizationTab(
    viewModel: AdminMonetizationViewModel,
    adminAccess: AdminAccessStatus,
    snap: AdminDashboardSnapshot?
) {
    val summary = snap?.analyticsSummary
    var statusFilter by remember { mutableStateOf("all") }
    val records = snap?.monetizations.orEmpty()
    val filtered = remember(records, statusFilter) {
        if (statusFilter == "all") records else records.filter { it.status == statusFilter }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("admin_monetization_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant), shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Monetization & Revenue Overview", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                    val adRev = (summary?.adRevenueCents ?: 0L) / 100.0
                    val paid = (summary?.totalPayoutCents ?: 0L) / 100.0
                    Text(String.format("Total Revenue: $%.2f • Ad Revenue: $%.2f", adRev + paid, adRev))
                    Text(String.format("Creator Earnings Disbursed: $%.2f", paid))
                    Text("Threshold: ${snap?.platformSetting?.minSubscribersForMonetization ?: 1} subs • ${snap?.platformSetting?.minViewsForMonetization ?: 5} views", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("all" to "All", "pending" to "Pending", "approved" to "Approved", "rejected" to "Rejected").forEach { (k, l) ->
                    FilterChip(selected = statusFilter == k, onClick = { statusFilter = k }, label = { Text(l) })
                }
            }
        }
        items(filtered, key = { it.userId }) { rec ->
            Card {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${rec.channelName} (${rec.status.uppercase()})", style = MaterialTheme.typography.titleSmall)
                    Text(String.format("Estimated Earnings: $%.2f • Method: %s", rec.estimatedEarningsCents / 100.0, rec.payoutMethod ?: "N/A"), style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { viewModel.reviewMonetization(adminAccess, rec.userId, "approved", "Approved by Monetization Admin") }) { Text("Approve") }
                        OutlinedButton(onClick = { viewModel.reviewMonetization(adminAccess, rec.userId, "rejected", "Criteria not met") }) { Text("Reject") }
                        OutlinedButton(onClick = { viewModel.reviewMonetization(adminAccess, rec.userId, "suspended", "Suspended") }) { Text("Suspend") }
                    }
                }
            }
        }
    }
}

@Composable
fun AdminPaymentsTab(
    viewModel: AdminMonetizationViewModel,
    adminAccess: AdminAccessStatus,
    snap: AdminDashboardSnapshot?
) {
    var targetUid by remember { mutableStateOf("") }
    var channelName by remember { mutableStateOf("") }
    var amountDollars by remember { mutableStateOf("") }
    var method by remember { mutableStateOf("Bank Transfer") }
    var note by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("all") }

    val payments = snap?.payments.orEmpty()
    val filtered = remember(payments, filter) {
        when (filter) {
            "pending" -> payments.filter { it.status == "pending" || it.status == "processing" }
            "paid" -> payments.filter { it.status == "paid" }
            "hold" -> payments.filter { it.status == "hold" }
            else -> payments
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("admin_payments_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Withdrawal & Creator Payouts", style = MaterialTheme.typography.titleMedium)
                    Text(String.format("Disbursed: $%.2f • Pending Queue: $%.2f", (snap?.analyticsSummary?.totalPayoutCents ?: 0L) / 100.0, (snap?.analyticsSummary?.pendingPaymentCents ?: 0L) / 100.0), style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(value = targetUid, onValueChange = { targetUid = it }, label = { Text("Creator UID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = channelName, onValueChange = { channelName = it }, label = { Text("Channel Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = amountDollars, onValueChange = { amountDollars = it }, label = { Text("Amount (USD, e.g. 25.00)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = method, onValueChange = { method = it }, label = { Text("Payout Method") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Reference Note") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Button(
                        onClick = {
                            val cents = ((amountDollars.toDoubleOrNull() ?: 0.0) * 100.0).toLong().coerceAtLeast(0L)
                            if (targetUid.isNotBlank() && cents > 0L) {
                                viewModel.createPayment(adminAccess, targetUid, channelName, cents, method, "processing", note)
                                targetUid = ""; channelName = ""; amountDollars = ""; note = ""
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Create Payout Record") }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("all" to "All", "pending" to "Pending", "paid" to "Paid", "hold" to "Hold").forEach { (k, l) ->
                    FilterChip(selected = filter == k, onClick = { filter = k }, label = { Text(l) })
                }
            }
        }
        items(filtered, key = { it.id }) { pay ->
            Card {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${pay.channelName} • ${String.format("$%.2f", pay.amountCents / 100.0)} (${pay.status.uppercase()})", style = MaterialTheme.typography.titleSmall)
                    Text("${pay.payoutMethod} • UID: ${pay.userId}", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { viewModel.updatePaymentStatus(adminAccess, pay.id, "paid", "Disbursed") }) { Text("Approve / Paid") }
                        OutlinedButton(onClick = { viewModel.updatePaymentStatus(adminAccess, pay.id, "hold", "On Hold / Rejected") }) { Text("Reject / Hold") }
                    }
                }
            }
        }
    }
}

@Composable
fun AdminChannelsTab(
    viewModel: AdminMonetizationViewModel,
    adminAccess: AdminAccessStatus,
    snap: AdminDashboardSnapshot?
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { Text("Creator Channels (${snap?.channels?.size ?: 0})", style = MaterialTheme.typography.titleMedium) }
        items(snap?.channels.orEmpty(), key = { it.ownerUid }) { ch ->
            Card {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(ch.channelName, style = MaterialTheme.typography.titleSmall)
                        if (ch.isVerified) {
                            Spacer(Modifier.width(6.dp))
                            Icon(Icons.Filled.Verified, contentDescription = "Verified", tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(16.dp))
                        }
                    }
                    Text("${ch.handle} • Subs: ${ch.subscriberCount} • Status: ${ch.status}", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { viewModel.updateChannelModeration(adminAccess, ch.ownerUid, !ch.isVerified, ch.status) }) {
                            Text(if (ch.isVerified) "Unverify" else "Verify Badge")
                        }
                        OutlinedButton(onClick = {
                            val next = if (ch.status == "active") "suspended" else "active"
                            viewModel.updateChannelModeration(adminAccess, ch.ownerUid, ch.isVerified, next)
                        }) { Text(if (ch.status == "active") "Suspend Channel" else "Activate Channel") }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminNotificationsTab(
    viewModel: AdminMonetizationViewModel,
    adminAccess: AdminAccessStatus,
    snap: AdminDashboardSnapshot?
) {
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var targetScope by remember { mutableStateOf("all") }
    var specificUid by remember { mutableStateOf("") }
    var notifType by remember { mutableStateOf("announcement") }

    val recipientIds = remember(snap?.users, snap?.channels) {
        (snap?.users.orEmpty().map { it.userId } + snap?.channels.orEmpty().map { it.ownerUid }).distinct()
    }
    val campaigns = snap?.notificationCampaigns.orEmpty()

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("admin_notifications_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Card {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.NotificationsActive, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("Send Notification Campaign", style = MaterialTheme.typography.titleMedium)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = targetScope == "all", onClick = { targetScope = "all" }, label = { Text("All Users (${recipientIds.size})") })
                        FilterChip(selected = targetScope == "specific", onClick = { targetScope = "specific" }, label = { Text("Specific User") })
                    }
                    if (targetScope == "specific") {
                        OutlinedTextField(value = specificUid, onValueChange = { specificUid = it }, label = { Text("Recipient User UID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("announcement" to "Announcement", "new_video" to "New Video", "new_post" to "New Post", "push" to "Push Alert").forEach { (k, l) ->
                            FilterChip(selected = notifType == k, onClick = { notifType = k }, label = { Text(l) })
                        }
                    }
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Notification Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = body, onValueChange = { body = it }, label = { Text("Message Body") }, maxLines = 4, modifier = Modifier.fillMaxWidth())
                    Button(
                        onClick = {
                            if (title.isNotBlank() && body.isNotBlank()) {
                                viewModel.sendNotificationBroadcast(
                                    recipientUids = recipientIds,
                                    title = title,
                                    body = body,
                                    actorName = "VIEW1ON Official",
                                    type = notifType,
                                    targetScope = targetScope,
                                    targetUid = if (targetScope == "specific") specificUid.trim() else null,
                                    access = adminAccess
                                )
                                title = ""; body = ""
                            }
                        },
                        enabled = (targetScope == "all" && recipientIds.isNotEmpty()) || (targetScope == "specific" && specificUid.isNotBlank()),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Send Notification") }
                }
            }
        }
        item { Text("Notification History (${campaigns.size})", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)) }
        items(campaigns, key = { it.id }) { cmp ->
            Card {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("[${cmp.type.uppercase()}] ${cmp.title}", style = MaterialTheme.typography.titleSmall)
                    Text(cmp.body, style = MaterialTheme.typography.bodySmall)
                    Text("Scope: ${cmp.targetScope} • Recipients: ${cmp.recipientCount} • ${formatRelativeTime(cmp.createdAt)}", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
fun AdminOwnerSettingsTab(
    viewModel: AdminMonetizationViewModel,
    adminAccess: AdminAccessStatus,
    platformSetting: PlatformSetting,
    snap: AdminDashboardSnapshot?
) {
    var appName by remember(platformSetting) { mutableStateOf(platformSetting.appName) }
    var appLogoUrl by remember(platformSetting) { mutableStateOf(platformSetting.appLogoUrl ?: "") }
    var appIconLabel by remember(platformSetting) { mutableStateOf(platformSetting.appIconLabel) }
    var appDesc by remember(platformSetting) { mutableStateOf(platformSetting.appDescription) }
    var privacyText by remember(platformSetting) { mutableStateOf(platformSetting.privacyPolicyText ?: "") }
    var termsText by remember(platformSetting) { mutableStateOf(platformSetting.termsConditionsText ?: "") }
    var contactEmail by remember(platformSetting) { mutableStateOf(platformSetting.contactEmail ?: "") }
    var maintenanceMode by remember(platformSetting) { mutableStateOf(platformSetting.maintenanceMode) }
    var registrationEnabled by remember(platformSetting) { mutableStateOf(platformSetting.registrationEnabled) }
    var uploadsToggle by remember(platformSetting) { mutableStateOf(platformSetting.uploadsEnabled) }
    var monetizationToggle by remember(platformSetting) { mutableStateOf(platformSetting.monetizationEnabled) }
    var maxSizeMb by remember(platformSetting) { mutableStateOf(platformSetting.maxVideoSizeMb.toString()) }
    var maxDurationSec by remember(platformSetting) { mutableStateOf(platformSetting.maxVideoDurationSeconds.toString()) }
    var defaultRole by remember(platformSetting) { mutableStateOf(platformSetting.defaultUserRole) }
    var defaultAvatarUrl by remember(platformSetting) { mutableStateOf(platformSetting.defaultAvatarUrl ?: "") }
    var adRevDollars by remember(platformSetting) { mutableStateOf((platformSetting.adRevenueCents / 100.0).toString()) }
    var bannerText by remember(platformSetting) { mutableStateOf(platformSetting.announcementBanner ?: "") }

    val ownerCfg = snap?.ownerConfig
    var requireEmailVerif by remember(ownerCfg) { mutableStateOf(ownerCfg?.requireEmailVerificationForAdmins ?: true) }
    var alertUnfamiliar by remember(ownerCfg) { mutableStateOf(ownerCfg?.alertOnUnfamiliarDevice ?: true) }
    var maxFailedText by remember(ownerCfg) { mutableStateOf((ownerCfg?.maxFailedLoginAttempts ?: 5L).toString()) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("admin_owner_settings_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("App & Global Platform Settings (Owner Only)", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                    OutlinedTextField(value = appName, onValueChange = { appName = it }, label = { Text("App Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = appLogoUrl, onValueChange = { appLogoUrl = it }, label = { Text("App Logo HTTPS URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = appIconLabel, onValueChange = { appIconLabel = it }, label = { Text("App Icon Spec") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = appDesc, onValueChange = { appDesc = it }, label = { Text("App Description") }, maxLines = 2, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = contactEmail, onValueChange = { contactEmail = it }, label = { Text("Contact Support Email") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = privacyText, onValueChange = { privacyText = it }, label = { Text("Privacy Policy Text") }, maxLines = 3, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = termsText, onValueChange = { termsText = it }, label = { Text("Terms & Conditions Text") }, maxLines = 3, modifier = Modifier.fillMaxWidth())
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Maintenance Mode")
                        Switch(checked = maintenanceMode, onCheckedChange = { maintenanceMode = it })
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("New Registration Enabled")
                        Switch(checked = registrationEnabled, onCheckedChange = { registrationEnabled = it })
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Video Uploads Enabled")
                        Switch(checked = uploadsToggle, onCheckedChange = { uploadsToggle = it })
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Monetization Enabled")
                        Switch(checked = monetizationToggle, onCheckedChange = { monetizationToggle = it })
                    }
                    OutlinedTextField(value = maxSizeMb, onValueChange = { maxSizeMb = it }, label = { Text("Max Video Size (MB)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = maxDurationSec, onValueChange = { maxDurationSec = it }, label = { Text("Max Video Duration (sec)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = defaultRole == "user", onClick = { defaultRole = "user" }, label = { Text("Default: user") })
                        FilterChip(selected = defaultRole == "creator", onClick = { defaultRole = "creator" }, label = { Text("Default: creator") })
                    }
                    OutlinedTextField(value = defaultAvatarUrl, onValueChange = { defaultAvatarUrl = it }, label = { Text("Default Profile Picture URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = adRevDollars, onValueChange = { adRevDollars = it }, label = { Text("Recorded Ad Revenue (USD)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = bannerText, onValueChange = { bannerText = it }, label = { Text("Platform Announcement Banner") }, modifier = Modifier.fillMaxWidth())
                    Button(
                        onClick = {
                            viewModel.saveSettings(
                                platformSetting.copy(
                                    appName = appName,
                                    appLogoUrl = appLogoUrl.ifBlank { null },
                                    appIconLabel = appIconLabel,
                                    appDescription = appDesc,
                                    privacyPolicyText = privacyText.ifBlank { null },
                                    termsConditionsText = termsText.ifBlank { null },
                                    contactEmail = contactEmail.ifBlank { null },
                                    maintenanceMode = maintenanceMode,
                                    registrationEnabled = registrationEnabled,
                                    uploadsEnabled = uploadsToggle,
                                    monetizationEnabled = monetizationToggle,
                                    maxVideoSizeMb = maxSizeMb.toLongOrNull() ?: 250L,
                                    maxVideoDurationSeconds = maxDurationSec.toLongOrNull() ?: 3600L,
                                    defaultUserRole = defaultRole,
                                    defaultAvatarUrl = defaultAvatarUrl.ifBlank { null },
                                    adRevenueCents = ((adRevDollars.toDoubleOrNull() ?: 0.0) * 100.0).toLong().coerceAtLeast(0L),
                                    announcementBanner = bannerText.ifBlank { null }
                                ),
                                access = adminAccess
                            )
                        },
                        modifier = Modifier.fillMaxWidth().testTag("save_global_app_settings_button")
                    ) { Text("Save App & Global Settings") }
                }
            }
        }

        item {
            Card {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Owner Security Policies (Owner Only)", style = MaterialTheme.typography.titleMedium)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Require Admin Email Verification")
                        Switch(checked = requireEmailVerif, onCheckedChange = { requireEmailVerif = it })
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Alert on Unfamiliar Admin Devices")
                        Switch(checked = alertUnfamiliar, onCheckedChange = { alertUnfamiliar = it })
                    }
                    OutlinedTextField(value = maxFailedText, onValueChange = { maxFailedText = it }, label = { Text("Brute-Force Lockout Threshold (3-20)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Button(
                        onClick = {
                            val threshold = (maxFailedText.toLongOrNull() ?: 5L).coerceIn(3L, 20L)
                            viewModel.saveOwnerSecuritySettings(adminAccess, requireEmailVerif, alertUnfamiliar, threshold)
                        },
                        modifier = Modifier.fillMaxWidth().testTag("save_owner_security_button")
                    ) { Text("Save Security Policies") }
                }
            }
        }
    }
}
