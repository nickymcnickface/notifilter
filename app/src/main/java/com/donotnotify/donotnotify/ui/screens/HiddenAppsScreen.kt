package com.donotnotify.donotnotify.ui.screens

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.donotnotify.donotnotify.AppInfoStorage
import com.donotnotify.donotnotify.HideMode
import com.donotnotify.donotnotify.R
import com.donotnotify.donotnotify.ui.components.NotificationSearchField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One row of the hidden-apps list. */
data class AppChoice(val packageName: String, val label: String)

/**
 * Apps the user can hide: launchable apps, apps already seen posting notifications, and apps
 * already hidden (even if uninstalled since). NotiFilter itself is never offered.
 */
fun loadAppChoices(context: Context, hidden: Set<String>): List<AppChoice> {
    val pm = context.packageManager
    val byPackage = linkedMapOf<String, String>()
    try {
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        pm.queryIntentActivities(launcher, 0).forEach { info ->
            val pkg = info.activityInfo?.packageName ?: return@forEach
            byPackage.getOrPut(pkg) { info.loadLabel(pm).toString() }
        }
    } catch (_: Exception) {
    }
    AppInfoStorage(context).getAllApps().forEach { (pkg, name) ->
        byPackage.getOrPut(pkg) { name ?: pkg }
    }
    hidden.forEach { pkg -> byPackage.getOrPut(pkg) { pkg } }
    byPackage.remove(context.packageName)
    return byPackage.map { (pkg, label) -> AppChoice(pkg, label) }
}

/**
 * NotiFilter (F1, F4): choose the apps whose notifications go to the Inbox, and for each one
 * whether everything is hidden or only group conversations.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HiddenAppsScreen(
    hiddenApps: Map<String, HideMode>,
    onSetMode: (packageName: String, mode: HideMode?) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }
    // Hidden apps stay on top in the order they had when the screen opened, so ticking a box
    // doesn't make the row jump away from the finger.
    val initiallyHidden = remember { hiddenApps.keys.toSet() }
    val choices by produceState<List<AppChoice>?>(initialValue = null) {
        value = withContext(Dispatchers.IO) { loadAppChoices(context, initiallyHidden) }
    }
    val visible = remember(choices, searchQuery) {
        val q = searchQuery.trim().lowercase()
        choices.orEmpty()
            .filter { q.isEmpty() || it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q) }
            .sortedWith(compareByDescending<AppChoice> { it.packageName in initiallyHidden }.thenBy { it.label.lowercase() })
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.nf_hidden_apps_title)) },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .padding(horizontal = 16.dp)
        ) {
            Text(
                text = stringResource(R.string.nf_hidden_apps_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp)
            )
            NotificationSearchField(query = searchQuery, onQueryChange = { searchQuery = it })
            if (choices == null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
                LazyColumn(contentPadding = WindowInsets.navigationBars.asPaddingValues()) {
                    items(visible, key = { it.packageName }) { app ->
                        HiddenAppRow(
                            app = app,
                            mode = hiddenApps[app.packageName],
                            onSetMode = { mode -> onSetMode(app.packageName, mode) }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun HiddenAppRow(app: AppChoice, mode: HideMode?, onSetMode: (HideMode?) -> Unit) {
    val context = LocalContext.current
    val icon by produceState<Bitmap?>(initialValue = null, key1 = app.packageName) {
        value = withContext(Dispatchers.IO) {
            try {
                context.packageManager.getApplicationIcon(app.packageName).toBitmap(96, 96)
            } catch (_: Exception) {
                AppInfoStorage(context).getAppIcon(app.packageName)
            }
        }
    }
    val hidden = mode != null
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onSetMode(if (hidden) null else HideMode.ALL) }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                icon?.let {
                    Image(bitmap = it.asImageBitmap(), contentDescription = null, modifier = Modifier.size(36.dp))
                }
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp)
            ) {
                Text(app.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    app.packageName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Checkbox(checked = hidden, onCheckedChange = { checked -> onSetMode(if (checked) HideMode.ALL else null) })
        }
        if (hidden) {
            Row(
                modifier = Modifier.padding(start = 52.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = mode == HideMode.ALL,
                    onClick = { onSetMode(HideMode.ALL) },
                    label = { Text(stringResource(R.string.nf_mode_all)) }
                )
                FilterChip(
                    selected = mode == HideMode.GROUPS_ONLY,
                    onClick = { onSetMode(HideMode.GROUPS_ONLY) },
                    label = { Text(stringResource(R.string.nf_mode_groups_only)) }
                )
            }
        }
    }
}
