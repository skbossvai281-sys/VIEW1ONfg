package com.example.ui.screens.admin

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddModerator
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.PersonSearch
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import com.example.data.model.AdminRecord
import com.example.data.model.AdminStatus
import com.example.data.repository.AdminDashboardSnapshot
import com.example.data.repository.AdminSecurityRepository
import com.example.ui.viewmodel.AdminMonetizationViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminOwnerManagementTab(
    viewModel: AdminMonetizationViewModel,
    adminAccess: AdminAccessStatus,
    snap: AdminDashboardSnapshot?,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit
) {
    var showAddForm by remember { mutableStateOf(false) }
    var editingAdmin by remember { mutableStateOf<AdminRecord?>(null) }
    var inspectingAdmin by remember { mutableStateOf<AdminRecord?>(null) }

    var addAdminName by remember { mutableStateOf("") }
    var addAdminEmail by remember { mutableStateOf("") }
    var addAdminUid by remember { mutableStateOf("") }
    var addProfileInfo by remember { mutableStateOf("") }
    var addRoleLabel by remember { mutableStateOf("Operations Moderator") }
    var addSelectedPerms by remember { mutableStateOf(setOf<AdminPermission>()) }
    var addInitialStatus by remember { mutableStateOf(AdminStatus.ACTIVE) }
    var addFormError by remember { mutableStateOf<String?>(null) }

    val allAdmins = snap?.admins.orEmpty()
    val filteredAdmins = remember(allAdmins, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) allAdmins
        else allAdmins.filter { adm ->
            adm.name.lowercase().contains(q) ||
                adm.email.lowercase().contains(q) ||
                adm.userId.lowercase().contains(q) ||
                adm.roleLabel.lowercase().contains(q) ||
                adm.permissions.any { it.lowercase().contains(q) }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("admin_owner_lazy_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Single Main Owner Control (Locked)",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                    Text(
                        "Main Owner: ${AdminSecurityRepository.MAIN_OWNER_EMAIL}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "Admin UID: ${AdminSecurityRepository.MAIN_OWNER_UID}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        "No second Owner, no Super Admin, and no Sub-Admin allowed. Only the Main Owner controls admin access and permissions.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    label = { Text("Search admins (name, email, UID, permission)") },
                    leadingIcon = { Icon(Icons.Filled.PersonSearch, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("admin_search_input")
                )
            }
        }

        item {
            Button(
                onClick = { showAddForm = !showAddForm },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("toggle_add_admin_form_button")
            ) {
                Icon(Icons.Filled.AddModerator, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (showAddForm) "Hide Add / Invite Admin Form" else "Add / Invite New Admin")
            }
        }

        if (showAddForm) {
            val existingAdminUids = allAdmins.map { it.userId }.toSet()
            val candidateUsers = snap?.users.orEmpty().filter {
                it.userId !in existingAdminUids &&
                    it.userId != AdminSecurityRepository.MAIN_OWNER_UID &&
                    !it.email.equals(AdminSecurityRepository.MAIN_OWNER_EMAIL, ignoreCase = true)
            }
            addAdminFormItems(
                candidateUsers = candidateUsers,
                adminName = addAdminName,
                onAdminNameChange = { addAdminName = it; addFormError = null },
                adminEmail = addAdminEmail,
                onAdminEmailChange = { addAdminEmail = it; addFormError = null },
                adminUid = addAdminUid,
                onAdminUidChange = { addAdminUid = it; addFormError = null },
                profileInfo = addProfileInfo,
                onProfileInfoChange = { addProfileInfo = it },
                roleLabel = addRoleLabel,
                onRoleLabelChange = { addRoleLabel = it },
                selectedPerms = addSelectedPerms,
                onTogglePerm = { perm ->
                    addSelectedPerms = if (addSelectedPerms.contains(perm)) addSelectedPerms - perm else addSelectedPerms + perm
                    addFormError = null
                },
                initialStatus = addInitialStatus,
                onInitialStatusChange = { addInitialStatus = it },
                formError = addFormError,
                onPickCandidate = { usr ->
                    addAdminUid = usr.userId
                    addAdminName = usr.displayName
                    addAdminEmail = usr.email ?: ""
                    addFormError = null
                },
                onSubmit = {
                    val cleanName = addAdminName.trim()
                    val cleanEmail = addAdminEmail.trim().lowercase()
                    val cleanUid = addAdminUid.trim()
                    when {
                        cleanName.length < 2 -> addFormError = "Enter admin name (at least 2 characters)."
                        !cleanEmail.contains("@") -> addFormError = "Enter a valid email address."
                        cleanEmail == AdminSecurityRepository.MAIN_OWNER_EMAIL ->
                            addFormError = "Main Owner email cannot be added as a secondary admin."
                        cleanUid == AdminSecurityRepository.MAIN_OWNER_UID ->
                            addFormError = "Main Owner UID cannot be added as a secondary admin."
                        addSelectedPerms.isEmpty() -> addFormError = "Select at least 1 task permission."
                        else -> {
                            viewModel.addOrInviteAdmin(
                                access = adminAccess,
                                targetUid = addAdminUid.ifBlank { null },
                                name = cleanName,
                                email = cleanEmail,
                                profileInfo = addProfileInfo,
                                roleLabel = addRoleLabel,
                                permissions = addSelectedPerms.toList(),
                                initialStatus = addInitialStatus,
                                onComplete = {
                                    addAdminName = ""
                                    addAdminEmail = ""
                                    addAdminUid = ""
                                    addProfileInfo = ""
                                    addSelectedPerms = emptySet()
                                    addFormError = null
                                    showAddForm = false
                                }
                            )
                        }
                    }
                }
            )
        }

        item {
            Text(
                "Task-Permissioned Admins (${filteredAdmins.size})",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
        }

        if (filteredAdmins.isEmpty()) {
            item {
                Card {
                    Text(
                        text = if (searchQuery.isBlank()) "No task admins assigned yet." else "No admins match \"$searchQuery\".",
                        modifier = Modifier.padding(16.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        items(filteredAdmins, key = { it.userId }) { adm ->
            val activeSessions = snap?.sessions.orEmpty().count { it.adminUid == adm.userId && it.active }
            AdminDirectoryCard(
                admin = adm,
                activeSessionsCount = activeSessions,
                onEdit = { editingAdmin = adm },
                onInspectHistory = { inspectingAdmin = adm },
                onToggleBlock = {
                    val next = if (adm.status == AdminStatus.BLOCKED) AdminStatus.ACTIVE else AdminStatus.BLOCKED
                    viewModel.setAdminAccessStatus(adminAccess, adm.userId, next)
                },
                onToggleSuspend = {
                    val next = if (adm.status == AdminStatus.SUSPENDED) AdminStatus.ACTIVE else AdminStatus.SUSPENDED
                    viewModel.setAdminAccessStatus(adminAccess, adm.userId, next)
                },
                onDelete = { viewModel.deleteAdmin(adminAccess, adm.userId) }
            )
        }

        val pendingInvites = snap?.invitations.orEmpty().filter { it.status == "pending" }
        if (pendingInvites.isNotEmpty()) {
            item {
                Spacer(Modifier.height(4.dp))
                Text(
                    "Pending Admin Invitations (${pendingInvites.size})",
                    style = MaterialTheme.typography.titleMedium
                )
            }
            items(pendingInvites, key = { it.id }) { inv ->
                Card {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("${inv.adminName} (${inv.targetEmail})", style = MaterialTheme.typography.titleSmall)
                        Text("Role: ${inv.roleLabel} • Permissions: ${inv.permissions.joinToString()}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }

    editingAdmin?.let { target ->
        EditAdminDialog(
            admin = target,
            onDismiss = { editingAdmin = null },
            onSave = { name, profile, roleLabel, perms ->
                viewModel.editAdminDetailsAndPermissions(
                    access = adminAccess,
                    targetUid = target.userId,
                    name = name,
                    profileInfo = profile,
                    roleLabel = roleLabel,
                    permissions = perms,
                    onComplete = { editingAdmin = null }
                )
            }
        )
    }

    inspectingAdmin?.let { target ->
        AdminHistoryAndDevicesDialog(
            admin = target,
            snap = snap,
            onDismiss = { inspectingAdmin = null },
            onRevokeSession = { sessId -> viewModel.revokeSingleSession(adminAccess, target.userId, sessId) },
            onRevokeAllSessions = { viewModel.revokeAllAdminSessions(adminAccess, target.userId) }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
private fun androidx.compose.foundation.lazy.LazyListScope.addAdminFormItems(
    candidateUsers: List<com.example.data.model.UserProfile>,
    adminName: String,
    onAdminNameChange: (String) -> Unit,
    adminEmail: String,
    onAdminEmailChange: (String) -> Unit,
    adminUid: String,
    onAdminUidChange: (String) -> Unit,
    profileInfo: String,
    onProfileInfoChange: (String) -> Unit,
    roleLabel: String,
    onRoleLabelChange: (String) -> Unit,
    selectedPerms: Set<AdminPermission>,
    onTogglePerm: (AdminPermission) -> Unit,
    initialStatus: String,
    onInitialStatusChange: (String) -> Unit,
    formError: String?,
    onPickCandidate: (com.example.data.model.UserProfile) -> Unit,
    onSubmit: () -> Unit
) {
    item(key = "add_admin_fields") {
        Card(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Add / Invite Admin Form",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )

                if (candidateUsers.isNotEmpty()) {
                    Text("Quick-Pick Registered Account:", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        candidateUsers.take(6).forEach { usr ->
                            FilterChip(
                                selected = adminUid == usr.userId,
                                onClick = { onPickCandidate(usr) },
                                label = { Text(usr.email ?: usr.displayName, maxLines = 1) }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = adminName,
                    onValueChange = onAdminNameChange,
                    label = { Text("Admin Name *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("admin_form_name_input")
                )
                OutlinedTextField(
                    value = adminEmail,
                    onValueChange = onAdminEmailChange,
                    label = { Text("Admin Email Address *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("admin_form_email_input")
                )
                OutlinedTextField(
                    value = adminUid,
                    onValueChange = onAdminUidChange,
                    label = { Text("Account UID (auto-resolved if blank)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("admin_form_uid_input")
                )
                OutlinedTextField(
                    value = profileInfo,
                    onValueChange = onProfileInfoChange,
                    label = { Text("Admin Profile Information / Notes") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth().testTag("admin_form_profile_input")
                )
                OutlinedTextField(
                    value = roleLabel,
                    onValueChange = onRoleLabelChange,
                    label = { Text("Task Role Label") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("admin_form_role_input")
                )

                Text("Access Status:", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = initialStatus == AdminStatus.ACTIVE,
                        onClick = { onInitialStatusChange(AdminStatus.ACTIVE) },
                        label = { Text("Activate Now") }
                    )
                    FilterChip(
                        selected = initialStatus == AdminStatus.INVITED,
                        onClick = { onInitialStatusChange(AdminStatus.INVITED) },
                        label = { Text("Send Invitation") }
                    )
                }

                Text("Task Role Presets (Single Main Owner locked):", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(
                        selected = roleLabel == "Moderator",
                        onClick = {
                            onRoleLabelChange("Moderator")
                            listOf(AdminPermission.VIDEO, AdminPermission.COMMENT, AdminPermission.REPORT).forEach {
                                if (!selectedPerms.contains(it)) onTogglePerm(it)
                            }
                        },
                        label = { Text("Moderator") }
                    )
                    FilterChip(
                        selected = roleLabel == "Content Admin",
                        onClick = {
                            onRoleLabelChange("Content Admin")
                            listOf(AdminPermission.CONTENT_MODERATION, AdminPermission.VIDEO, AdminPermission.CHANNEL).forEach {
                                if (!selectedPerms.contains(it)) onTogglePerm(it)
                            }
                        },
                        label = { Text("Content Admin") }
                    )
                    FilterChip(
                        selected = roleLabel == "Finance & Support",
                        onClick = {
                            onRoleLabelChange("Finance & Support")
                            listOf(AdminPermission.MONETIZATION, AdminPermission.PAYMENT, AdminPermission.SUPPORT).forEach {
                                if (!selectedPerms.contains(it)) onTogglePerm(it)
                            }
                        },
                        label = { Text("Finance & Support") }
                    )
                }

                Text(
                    "Select Task Permissions (1 or multiple):",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }

    AdminPermission.entries.forEach { perm ->
        item(key = "add_perm_${perm.key}") {
            val checked = selectedPerms.contains(perm)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onTogglePerm(perm) }
                    .padding(horizontal = 8.dp, vertical = 2.dp)
                    .testTag("perm_checkbox_${perm.key}"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = checked,
                    onCheckedChange = { onTogglePerm(perm) }
                )
                Column(Modifier.weight(1f)) {
                    Text(perm.title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium))
                    Text(perm.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    if (formError != null) {
        item(key = "add_admin_error") {
            Text(
                formError,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 4.dp).testTag("add_admin_form_error")
            )
        }
    }

    item(key = "add_admin_submit") {
        Button(
            onClick = onSubmit,
            modifier = Modifier.fillMaxWidth().testTag("submit_add_admin_button")
        ) {
            Text(if (initialStatus == AdminStatus.INVITED) "Send Invite & Assign Permissions" else "Activate Admin & Assign Permissions")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AdminDirectoryCard(
    admin: AdminRecord,
    activeSessionsCount: Int,
    onEdit: () -> Unit,
    onInspectHistory: () -> Unit,
    onToggleBlock: () -> Unit,
    onToggleSuspend: () -> Unit,
    onDelete: () -> Unit
) {
    val statusContainer = when (admin.status) {
        AdminStatus.ACTIVE -> MaterialTheme.colorScheme.tertiaryContainer
        AdminStatus.INVITED, AdminStatus.PENDING -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.errorContainer
    }

    Card(shape = RoundedCornerShape(14.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(admin.name.ifBlank { admin.email }, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                    Text(admin.email, style = MaterialTheme.typography.bodySmall)
                    Text("UID: ${admin.userId} • ${admin.roleLabel}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Surface(color = statusContainer, shape = RoundedCornerShape(8.dp)) {
                    Text(
                        admin.status.uppercase(),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            if (admin.profileInfo.isNotBlank()) {
                Text(admin.profileInfo, style = MaterialTheme.typography.bodySmall)
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                admin.permissions.forEach { permKey ->
                    AssistChip(
                        onClick = {},
                        label = { Text(AdminPermission.fromKey(permKey)?.shortTabLabel ?: permKey, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }

            Text(
                "Active Device Sessions: $activeSessionsCount",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = onEdit, modifier = Modifier.testTag("edit_admin_${admin.userId}")) {
                    Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Edit / Perms")
                }
                OutlinedButton(onClick = onInspectHistory, modifier = Modifier.testTag("history_admin_${admin.userId}")) {
                    Icon(Icons.Filled.History, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Logs & Devices")
                }
                OutlinedButton(onClick = onToggleSuspend) {
                    Icon(Icons.Filled.PauseCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (admin.status == AdminStatus.SUSPENDED) "Activate" else "Suspend")
                }
                OutlinedButton(
                    onClick = onToggleBlock,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Icon(Icons.Filled.Block, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (admin.status == AdminStatus.BLOCKED) "Unblock" else "Block")
                }
                OutlinedButton(
                    onClick = onDelete,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Icon(Icons.Filled.DeleteForever, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Delete")
                }
            }
        }
    }
}

@Composable
private fun EditAdminDialog(
    admin: AdminRecord,
    onDismiss: () -> Unit,
    onSave: (name: String, profile: String, roleLabel: String, perms: List<AdminPermission>) -> Unit
) {
    var name by remember { mutableStateOf(admin.name) }
    var profile by remember { mutableStateOf(admin.profileInfo) }
    var roleLabel by remember { mutableStateOf(admin.roleLabel) }
    var selected by remember { mutableStateOf(admin.permissionEnums()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Admin: ${admin.email}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true)
                OutlinedTextField(value = profile, onValueChange = { profile = it }, label = { Text("Profile Info") })
                OutlinedTextField(value = roleLabel, onValueChange = { roleLabel = it }, label = { Text("Role Label") }, singleLine = true)
                Text("Permissions:", style = MaterialTheme.typography.labelLarge)
                AdminPermission.entries.forEach { perm ->
                    val checked = selected.contains(perm)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selected = if (checked) selected - perm else selected + perm },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { selected = if (it) selected + perm else selected - perm }
                        )
                        Text(perm.title, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { if (selected.isNotEmpty()) onSave(name, profile, roleLabel, selected.toList()) },
                enabled = selected.isNotEmpty()
            ) {
                Text("Save Changes")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun AdminHistoryAndDevicesDialog(
    admin: AdminRecord,
    snap: AdminDashboardSnapshot?,
    onDismiss: () -> Unit,
    onRevokeSession: (String) -> Unit,
    onRevokeAllSessions: () -> Unit
) {
    val adminSessions = snap?.sessions.orEmpty().filter { it.adminUid == admin.userId }
    val adminLogins = snap?.loginHistory.orEmpty().filter { it.adminUid == admin.userId }
    val adminActivities = snap?.activityLogs.orEmpty().filter { it.adminUid == admin.userId }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Devices & Logs: ${admin.name}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onRevokeAllSessions,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth().testTag("force_logout_all_${admin.userId}")
                ) {
                    Icon(Icons.Filled.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Force Logout All Devices")
                }

                Text("Active / Recent Sessions (${adminSessions.size})", style = MaterialTheme.typography.titleSmall)
                if (adminSessions.isEmpty()) Text("No sessions recorded.", style = MaterialTheme.typography.bodySmall)
                adminSessions.take(8).forEach { sess ->
                    Card {
                        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Devices, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("${sess.deviceType} • ${sess.deviceName}", style = MaterialTheme.typography.labelMedium)
                            }
                            Text("IP: ${sess.ipAddress} (${sess.networkType})", style = MaterialTheme.typography.bodySmall)
                            Text(
                                text = when {
                                    sess.revokedByOwner -> "REVOKED BY OWNER"
                                    sess.active -> "ACTIVE SESSION"
                                    else -> "Ended"
                                },
                                color = if (sess.active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.labelSmall
                            )
                            if (sess.isUnfamiliarDevice) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Unfamiliar Device Flagged", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                                }
                            }
                            if (sess.active) {
                                OutlinedButton(onClick = { onRevokeSession(sess.sessionId) }) {
                                    Text("Revoke Session")
                                }
                            }
                        }
                    }
                }

                HorizontalDivider()
                Text("Login History (${adminLogins.size})", style = MaterialTheme.typography.titleSmall)
                adminLogins.take(8).forEach { ev ->
                    Text(
                        "• [${ev.loginStatus.uppercase()}] ${ev.deviceType} (${ev.deviceName}) IP:${ev.ipAddress}",
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                HorizontalDivider()
                Text("Recent Activity (${adminActivities.size})", style = MaterialTheme.typography.titleSmall)
                adminActivities.take(10).forEach { act ->
                    Text(
                        "• ${act.pageOpened} -> ${act.actionUsed}: ${act.details} (${act.deviceType})",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
