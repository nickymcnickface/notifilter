package com.donotnotify.donotnotify.ui.screens

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.donotnotify.donotnotify.AppInfoStorage
import com.donotnotify.donotnotify.InboxPause
import com.donotnotify.donotnotify.R
import com.donotnotify.donotnotify.SimpleNotification
import com.donotnotify.donotnotify.ui.components.ConfirmationDialog
import com.donotnotify.donotnotify.ui.components.EmptyState
import com.donotnotify.donotnotify.ui.components.NotificationSearchField
import com.donotnotify.donotnotify.ui.components.rememberNotificationAccessRequest
import com.donotnotify.donotnotify.ui.components.filterNotifications
import com.donotnotify.donotnotify.ui.components.groupNotificationsByApp
import com.donotnotify.donotnotify.ui.components.notificationGroups
import kotlinx.coroutines.launch
import java.util.Date

/**
 * NotiFilter: the Inbox. Notifications hidden by a "Masquer" rule, grouped by app. An entry
 * leaves only when it is archived (swipe or button, with "Annuler"), a whole app at once by
 * swiping its header (7.4-nf.4), everything with "Tout archiver", when it is opened (7.4-nf.4),
 * or by itself after [com.donotnotify.donotnotify.InboxArchive.AUTO_ARCHIVE_DAYS] days.
 * Archived entries stay in History. Showing or leaving the screen never removes anything.
 *
 * A tap opens the entry's app and archives the entry, unless [confirmBeforeOpen] asks for its
 * details first ([onNotificationClick]).
 */
@Composable
fun InboxScreen(
    notifications: List<SimpleNotification>,
    /** Apps some enabled rule hides by name: their group offers "Ne plus masquer". */
    hiddenPackages: Set<String>,
    hideRuleCount: Int,
    pausedUntil: Long,
    onNotificationClick: (SimpleNotification) -> Unit,
    confirmBeforeOpen: Boolean,
    /** Opens the entry's app and archives the entry; returns what was archived. */
    onOpen: (SimpleNotification) -> List<SimpleNotification>,
    onArchive: (SimpleNotification) -> List<SimpleNotification>,
    onArchiveApp: (packageName: String) -> List<SimpleNotification>,
    onArchiveAll: () -> List<SimpleNotification>,
    onUnarchive: (List<SimpleNotification>) -> Unit,
    onUnhideApp: (packageName: String, appName: String) -> Unit,
    onOpenRules: () -> Unit,
    onResumeHiding: () -> Unit,
    /** False when Android keeps the Inbox notification out of the shade (see SetupState). */
    notificationShown: Boolean = true,
    onNotificationAccessChecked: () -> Unit = {},
) {
    var expandedApps by remember { mutableStateOf(setOf<String>()) }
    var searchQuery by remember { mutableStateOf("") }
    var confirmArchiveAll by remember { mutableStateOf(false) }
    var confirmUnhide by remember { mutableStateOf<Pair<String, String>?>(null) }

    val filtered = remember(notifications, searchQuery) { filterNotifications(notifications, searchQuery) }
    val groups = remember(filtered) { groupNotificationsByApp(filtered) }
    val context = LocalContext.current
    val appInfoStorage = remember { AppInfoStorage(context) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val ongoingMessage = stringResource(R.string.ongoing_notification_partially_blocked)
    val archiveDescription = stringResource(R.string.nf_archive)
    val undoLabel = stringResource(R.string.nf_undo)
    val paused = InboxPause.isPausedAt(pausedUntil, System.currentTimeMillis())
    val requestNotificationAccess = rememberNotificationAccessRequest(onNotificationAccessChecked)

    /** Archives, then offers "Annuler" for exactly what was archived. */
    fun archiveWithUndo(archive: () -> List<SimpleNotification>) {
        val archived = archive()
        if (archived.isEmpty()) return
        val message = context.resources.getQuantityString(R.plurals.nf_archived_count, archived.size, archived.size)
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                message = message,
                actionLabel = undoLabel,
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) onUnarchive(archived)
        }
    }

    if (confirmArchiveAll) {
        ConfirmationDialog(
            title = stringResource(R.string.nf_archive_all_title),
            text = pluralStringResource(R.plurals.nf_archive_all_confirm, notifications.size, notifications.size),
            confirmLabel = stringResource(R.string.nf_archive_all),
            onConfirm = {
                confirmArchiveAll = false
                archiveWithUndo(onArchiveAll)
            },
            onDismiss = { confirmArchiveAll = false }
        )
    }

    confirmUnhide?.let { (packageName, appName) ->
        ConfirmationDialog(
            title = stringResource(R.string.nf_unhide_app_title, appName),
            text = stringResource(R.string.nf_unhide_app_confirm, appName),
            confirmLabel = stringResource(R.string.nf_unhide_app),
            onConfirm = {
                onUnhideApp(packageName, appName)
                confirmUnhide = null
            },
            onDismiss = { confirmUnhide = null }
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            contentPadding = WindowInsets.navigationBars.asPaddingValues()
        ) {
            if (!notificationShown) {
                item(contentType = "notificationBanner") {
                    NotificationOffBanner(onAllow = requestNotificationAccess)
                }
            }

            if (paused) {
                item(contentType = "pauseBanner") {
                    PauseBanner(pausedUntil = pausedUntil, onResume = onResumeHiding)
                }
            }

            item(contentType = "inboxActions") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onOpenRules) {
                        Icon(Icons.Outlined.VisibilityOff, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(
                            text = pluralStringResource(R.plurals.nf_hide_rules_count, hideRuleCount, hideRuleCount),
                            modifier = Modifier.padding(start = 6.dp)
                        )
                    }
                    TextButton(onClick = { confirmArchiveAll = true }, enabled = notifications.isNotEmpty()) {
                        Icon(Icons.Outlined.Archive, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(
                            text = stringResource(R.string.nf_archive_all),
                            modifier = Modifier.padding(start = 6.dp)
                        )
                    }
                }
            }

            item(contentType = "search") {
                NotificationSearchField(query = searchQuery, onQueryChange = { searchQuery = it })
            }

            if (notifications.isEmpty()) {
                item(contentType = "emptyMessage") {
                    EmptyState(
                        icon = Icons.Outlined.Inbox,
                        title = stringResource(R.string.nf_inbox_empty_title),
                        description = stringResource(R.string.nf_inbox_empty_desc)
                    )
                }
            } else if (filtered.isEmpty()) {
                item(contentType = "emptyMessage") {
                    EmptyState(
                        icon = Icons.Outlined.SearchOff,
                        title = stringResource(R.string.no_results_found),
                        description = stringResource(R.string.no_results_found_desc)
                    )
                }
            } else {
                notificationGroups(
                    groups = groups,
                    expandedApps = expandedApps,
                    onToggleApp = { app ->
                        expandedApps = if (app in expandedApps) expandedApps - app else expandedApps + app
                    },
                    appInfoStorage = appInfoStorage,
                    ongoingMessage = ongoingMessage,
                    deleteContentDescription = archiveDescription,
                    onNotificationClick = { notification ->
                        if (confirmBeforeOpen) {
                            onNotificationClick(notification)
                        } else {
                            archiveWithUndo { onOpen(notification) }
                        }
                    },
                    onDeleteNotification = { notification -> archiveWithUndo { onArchive(notification) } },
                    archiveMode = true,
                    onArchiveGroup = { group ->
                        group.packageName?.let { packageName -> archiveWithUndo { onArchiveApp(packageName) } }
                    },
                    groupAction = { group ->
                        val packageName = group.packageName
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp),
                            horizontalArrangement = Arrangement.Center
                        ) {
                            if (packageName != null) {
                                TextButton(onClick = { archiveWithUndo { onArchiveApp(packageName) } }) {
                                    Text(stringResource(R.string.nf_archive_app))
                                }
                            }
                            if (packageName != null && packageName in hiddenPackages) {
                                Box(modifier = Modifier.width(8.dp))
                                TextButton(onClick = { confirmUnhide = packageName to group.appName }) {
                                    Text(stringResource(R.string.nf_unhide_app))
                                }
                            }
                        }
                    }
                )
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp)
        )
    }
}

@Composable
private fun PauseBanner(pausedUntil: Long, onResume: () -> Unit) {
    val context = LocalContext.current
    val text = if (pausedUntil == Long.MAX_VALUE) {
        stringResource(R.string.nf_inbox_paused)
    } else {
        stringResource(R.string.nf_inbox_paused_until, DateFormat.getTimeFormat(context).format(Date(pausedUntil)))
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Outlined.PauseCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer
            )
            Column(modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp)) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
            }
            TextButton(onClick = onResume) {
                Text(stringResource(R.string.nf_action_resume))
            }
        }
    }
}

/** NotiFilter: says so when the Inbox notification can't reach the shade, with the fix one tap away. */
@Composable
private fun NotificationOffBanner(onAllow: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Outlined.NotificationsOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer
            )
            Text(
                text = stringResource(R.string.nf_inbox_notification_off),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp)
            )
            TextButton(onClick = onAllow) {
                Text(stringResource(R.string.nf_inbox_notification_allow))
            }
        }
    }
}
