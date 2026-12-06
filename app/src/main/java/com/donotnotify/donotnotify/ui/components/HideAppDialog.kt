package com.donotnotify.donotnotify.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.donotnotify.donotnotify.HideMode
import com.donotnotify.donotnotify.HideRule
import com.donotnotify.donotnotify.R

/**
 * NotiFilter (G4): "Masquer cette appli" from History. The app joins an existing "Masquer" rule
 * (one that names apps; an all-apps rule already covers it) or starts a new one in the wizard.
 */
@Composable
fun HideAppDialog(
    appName: String,
    rules: List<HideRule>,
    onAddToRule: (HideRule) -> Unit,
    onNewRule: () -> Unit,
    onDismiss: () -> Unit,
) {
    val candidates = rules.filterNot { it.isAllApps }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.nf_hide_app_title, appName)) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 400.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = stringResource(R.string.nf_hide_app_desc, appName),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                candidates.forEach { rule ->
                    ChoiceRow(
                        icon = { Icon(Icons.Outlined.VisibilityOff, contentDescription = null) },
                        title = stringResource(R.string.nf_hide_app_add_to, rule.name),
                        subtitle = pluralStringResource(R.plurals.nf_apps_count, rule.packages.size, rule.packages.size) +
                            " · " + stringResource(if (rule.mode == HideMode.ALL) R.string.nf_mode_all else R.string.nf_mode_groups_only),
                        onClick = { onAddToRule(rule) }
                    )
                    HorizontalDivider()
                }
                ChoiceRow(
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    title = stringResource(R.string.nf_hide_app_new_rule),
                    subtitle = stringResource(R.string.nf_hide_app_new_rule_desc),
                    onClick = onNewRule
                )
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

@Composable
private fun ChoiceRow(icon: @Composable () -> Unit, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        icon()
        Column(modifier = Modifier.padding(start = 16.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
