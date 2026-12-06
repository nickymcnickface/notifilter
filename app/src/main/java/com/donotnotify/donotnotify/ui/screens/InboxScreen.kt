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
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Inbox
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
import com.donotnotify.donotnotify.HideMode
import com.donotnotify.donotnotify.InboxPause
import com.donotnotify.donotnotify.R
import com.donotnotify.donotnotify.SimpleNotification
import com.donotnotify.donotnotify.ui.components.ConfirmationDialog
import com.donotnotify.donotnotify.ui.components.EmptyState
import com.donotnotify.donotnotify.ui.components.NotificationSearchField
import com.donotnotify.donotnotify.ui.components.filterNotifications
import com.donotnotify.donotnotify.ui.components.groupNotificationsByApp
import com.donotnotify.donotnotify.ui.components.notificationGroups
import kotlinx.coroutines.launch
import java.util.Date

/**
 * NotiFilter (F3): the Inbox. Notifications from hidden apps and those blocked by a rule,
 * grouped by app. An entry leaves only when it is swiped away (with "Annuler") or deleted;
 * "Vider l'inbox" removes everything after confirmation. Opening or leaving the screen never
 * removes anything.
 */
@Composable
fun InboxScreen(
    notifications: List<SimpleNotification>,
    hiddenApps: Map<String, HideMode>,
    pausedUntil: Long,
    onNotificationClick: (SimpleNotification) -> Unit,
    onDeleteNotification: (SimpleNotification) -> Unit,
    onRestoreNotification: (SimpleNotification) -> Unit,
    onDeleteApp: (packageName: String) -> Unit,
    onUnhideApp: (packageName: String) -> Unit,
    onClearInbox: () -> Unit,
    onOpenHiddenApps: () -> Unit,
    onResumeHiding: () -> Unit,
) {
    var expandedApps by remember { mutableStateOf(setOf<String>()) }
    var searchQuery by remember { mutableStateOf("") }
    var confirmClear by remember { mutableStateOf(false) }
    var confirmDeleteApp by remember { mutableStateOf<Pair<String, String>?>(null) }

    val filtered = remember(notifications, searchQuery) { filterNotifications(notifications, searchQuery) }
    val groups = remember(filtered) { groupNotificationsByApp(filtered) }
    val context = LocalContext.current
    val appInfoStorage = remember { AppInfoStorage(context) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val ongoingMessage = stringResource(R.string.ongoing_notification_partially_blocked)
    val deleteDescription = stringResource(R.string.nf_delete_entry)
    val deletedMessage = stringResource(R.string.nf_entry_deleted)
    val undoLabel = stringResource(R.string.nf_undo)
    val paused = InboxPause.isPausedAt(pausedUntil, System.currentTimeMillis())

    fun deleteWithUndo(notification: SimpleNotification) {
        onDeleteNotification(notification)
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                message = deletedMessage,
                actionLabel = undoLabel,
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) onRestoreNotification(notification)
        }
    }

    if (confirmClear) {
        ConfirmationDialog(
            title = stringResource(R.string.nf_clear_inbox_title),
            text = pluralStringResource(R.plurals.nf_clear_inbox_confirm, notifications.size, notifications.size),
            confirmLabel = stringResource(R.string.nf_clear_inbox),
            onConfirm = {
                onClearInbox()
                confirmClear = false
            },
            onDismiss = { confirmClear = false }
        )
    }

    confirmDeleteApp?.let { (packageName, appName) ->
        ConfirmationDialog(
            title = stringResource(R.string.nf_delete_app_entries_title),
            text = stringResource(R.string.nf_delete_app_entries_confirm, appName),
            confirmLabel = stringResource(R.string.delete),
            onConfirm = {
                onDeleteApp(packageName)
                confirmDeleteApp = null
            },
            onDismiss = { confirmDeleteApp = null }
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            contentPadding = WindowInsets.navigationBars.asPaddingValues()
        ) {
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
                    TextButton(onClick = onOpenHiddenApps) {
                        Icon(Icons.Outlined.VisibilityOff, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(
                            text = stringResource(R.string.nf_hidden_apps_count, hiddenApps.size),
                            modifier = Modifier.padding(start = 6.dp)
                        )
                    }
                    TextButton(onClick = { confirmClear = true }, enabled = notifications.isNotEmpty()) {
                        Icon(Icons.Outlined.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(
                            text = stringResource(R.string.nf_clear_inbox),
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
                    deleteContentDescription = deleteDescription,
                    onNotificationClick = onNotificationClick,
                    onDeleteNotification = { deleteWithUndo(it) },
                    swipeToDelete = true,
                    groupAction = { group ->
                        val packageName = group.packageName
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp),
                            horizontalArrangement = Arrangement.Center
                        ) {
                            if (packageName != null) {
                                TextButton(onClick = { confirmDeleteApp = packageName to group.appName }) {
                                    Text(stringResource(R.string.nf_delete_app_entries))
                                }
                            }
                            if (packageName != null && packageName in hiddenApps) {
                                Box(modifier = Modifier.width(8.dp))
                                TextButton(onClick = { onUnhideApp(packageName) }) {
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
