package com.donotnotify.donotnotify.ui.components

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.donotnotify.donotnotify.AppInfoStorage
import com.donotnotify.donotnotify.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One app the user can pick for a "Masquer" rule. */
data class AppChoice(val packageName: String, val label: String)

/**
 * Apps that can go in a rule: launchable apps, apps already seen posting notifications, and
 * [alwaysInclude] (a rule's apps, even if uninstalled since). NotiFilter itself is never offered.
 */
fun loadAppChoices(context: Context, alwaysInclude: Collection<String>): List<AppChoice> {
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
    alwaysInclude.forEach { pkg -> byPackage.getOrPut(pkg) { resolveAppLabel(context, pkg) } }
    byPackage.remove(context.packageName)
    return byPackage.map { (pkg, label) -> AppChoice(pkg, label) }
}

/** The app's name: from the system if it is installed and visible, else as last seen, else the package. */
fun resolveAppLabel(context: Context, packageName: String): String {
    val pm = context.packageManager
    return try {
        pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
    } catch (_: Exception) {
        AppInfoStorage(context).getAppName(packageName) ?: packageName
    }
}

/** Names of [packages], resolved off the main thread; packages show until their name arrives. */
@Composable
fun rememberAppLabels(packages: Collection<String>): Map<String, String> {
    val context = LocalContext.current
    val key = packages.toSortedSet().toList()
    val labels by produceState(initialValue = key.associateWith { it }, key) {
        value = withContext(Dispatchers.IO) { key.associateWith { resolveAppLabel(context, it) } }
    }
    return labels
}

/**
 * "WhatsApp", "WhatsApp and Signal", "WhatsApp, Signal and 4 others", or "All apps" for a rule
 * without apps. Labels are sorted so the summary doesn't depend on the order apps were ticked.
 */
@Composable
fun appsSummary(packages: List<String>, labels: Map<String, String>): String {
    if (packages.isEmpty()) return stringResource(R.string.nf_all_apps)
    val names = packages.map { labels[it] ?: it }.sortedBy { it.lowercase() }
    return when (names.size) {
        1 -> names[0]
        2 -> stringResource(R.string.nf_apps_two, names[0], names[1])
        else -> pluralStringResource(R.plurals.nf_apps_many, names.size - 2, names[0], names[1], names.size - 2)
    }
}

@Composable
fun AppIcon(packageName: String, size: Dp = 36.dp) {
    val context = LocalContext.current
    val icon by produceState<Bitmap?>(initialValue = null, key1 = packageName) {
        value = withContext(Dispatchers.IO) {
            try {
                context.packageManager.getApplicationIcon(packageName).toBitmap(96, 96)
            } catch (_: Exception) {
                AppInfoStorage(context).getAppIcon(packageName)
            }
        }
    }
    Box(modifier = Modifier.size(size + 4.dp), contentAlignment = Alignment.Center) {
        icon?.let { Image(bitmap = it.asImageBitmap(), contentDescription = null, modifier = Modifier.size(size)) }
    }
}

/** A tickable app row: icon, name, package. */
@Composable
fun AppCheckRow(app: AppChoice, checked: Boolean, enabled: Boolean = true, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppIcon(app.packageName)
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
        Checkbox(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}
