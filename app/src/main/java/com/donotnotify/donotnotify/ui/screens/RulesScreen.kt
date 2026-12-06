package com.donotnotify.donotnotify.ui.screens

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.donotnotify.donotnotify.BlockerRule
import com.donotnotify.donotnotify.HideMode
import com.donotnotify.donotnotify.HideRule
import com.donotnotify.donotnotify.MatchType
import com.donotnotify.donotnotify.R
import com.donotnotify.donotnotify.isAllApps
import com.donotnotify.donotnotify.RuleType
import com.donotnotify.donotnotify.StackChannels
import com.donotnotify.donotnotify.StackedNotificationManager
import com.donotnotify.donotnotify.ui.components.EmptyState
import com.donotnotify.donotnotify.ui.components.RuleOptionIcons
import com.donotnotify.donotnotify.ui.components.appLabel
import com.donotnotify.donotnotify.ui.components.appsSummary
import com.donotnotify.donotnotify.ui.components.icon
import com.donotnotify.donotnotify.ui.components.label
import com.donotnotify.donotnotify.ui.components.rememberAppLabels
import com.donotnotify.donotnotify.ui.components.throttleSummary

/**
 * NotiFilter (G4, G8): the Rules tab. The master switch pauses all hiding; "Masquer" lists the
 * hide rules (NotiFilter's, plus upstream denylist rules, which also send to the Inbox); the
 * collapsible "Avancé" section holds upstream's content rules (allowlist, stack, throttle), the
 * upstream rule wizard and the prebuilt rules.
 */
@Composable
fun RulesScreen(
    hideRules: List<HideRule>,
    rules: List<BlockerRule>,
    paused: Boolean,
    onPausedChange: (Boolean) -> Unit,
    onHideRuleClick: (HideRule) -> Unit,
    onHideRuleEnabledChange: (HideRule, Boolean) -> Unit,
    onCreateHideRuleClick: () -> Unit,
    onRuleClick: (BlockerRule) -> Unit,
    onCreateAdvancedRuleClick: () -> Unit,
    onBrowsePrebuiltRulesClick: () -> Unit,
) {
    // All-apps rules first: they act on every app below.
    val denylistRules = rules.filter { it.ruleType == RuleType.DENYLIST }.sortedBy { !it.isAllApps }
    val advancedRules = rules.filter { it.ruleType != RuleType.DENYLIST }.sortedBy { !it.isAllApps }
    var advancedExpanded by rememberSaveable { mutableStateOf(false) }
    val labels = rememberAppLabels(hideRules.flatMap { it.packages })

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = WindowInsets.navigationBars.asPaddingValues()
    ) {
        item(key = "master") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.rules_master_switch_label),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.weight(1f))
                Switch(
                    checked = !paused,
                    onCheckedChange = { onPausedChange(!it) }
                )
            }
            HorizontalDivider()
            Text(
                text = stringResource(R.string.rules_auto_block_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp)
            )
        }

        item(key = "hide_header") { SectionHeader(stringResource(R.string.nf_rules_section_hide)) }

        if (hideRules.isEmpty() && denylistRules.isEmpty()) {
            item(key = "empty") {
                EmptyState(
                    icon = Icons.Outlined.VisibilityOff,
                    title = stringResource(R.string.no_rules_created),
                    description = stringResource(R.string.no_rules_created_desc),
                )
            }
        }
        items(hideRules, key = { "hide_${it.id}" }) { rule ->
            HideRuleCard(
                rule = rule,
                labels = labels,
                dimmed = paused,
                onClick = { onHideRuleClick(rule) },
                onEnabledChange = { onHideRuleEnabledChange(rule, it) },
            )
        }
        items(denylistRules, key = { "rule_${it.id}" }) { rule ->
            RuleCard(rule = rule, showAppName = true, dimmed = paused, onClick = { onRuleClick(rule) })
        }
        item(key = "new_rule") {
            Button(
                onClick = onCreateHideRuleClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.add_new_rule), modifier = Modifier.padding(start = 8.dp))
            }
        }

        item(key = "advanced_header") {
            HorizontalDivider(modifier = Modifier.padding(top = 20.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { advancedExpanded = !advancedExpanded }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (advancedRules.isEmpty()) {
                        stringResource(R.string.nf_rules_section_advanced)
                    } else {
                        stringResource(R.string.nf_rules_section_advanced_count, advancedRules.size)
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { advancedExpanded = !advancedExpanded }) {
                    Icon(
                        imageVector = if (advancedExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = stringResource(if (advancedExpanded) R.string.collapse else R.string.expand)
                    )
                }
            }
        }
        if (advancedExpanded) {
            item(key = "advanced_desc") {
                Text(
                    text = stringResource(R.string.nf_rules_advanced_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }
            items(advancedRules, key = { "rule_${it.id}" }) { rule ->
                RuleCard(rule = rule, showAppName = true, dimmed = paused, onClick = { onRuleClick(rule) })
            }
            item(key = "advanced_actions") {
                OutlinedButton(
                    onClick = onCreateAdvancedRuleClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                ) {
                    Text(stringResource(R.string.nf_rules_new_advanced))
                }
                OutlinedButton(
                    onClick = onBrowsePrebuiltRulesClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 16.dp)
                ) {
                    Text(stringResource(R.string.browse_prebuilt_rules))
                }
            }
        } else {
            item(key = "advanced_spacer") { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 4.dp)
    )
}

/** NotiFilter: a "Masquer" rule — its name, what it hides, its apps and words, and a switch. */
@Composable
private fun HideRuleCard(
    rule: HideRule,
    labels: Map<String, String>,
    dimmed: Boolean,
    onClick: () -> Unit,
    onEnabledChange: (Boolean) -> Unit,
) {
    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .alpha(if (rule.isEnabled && !dimmed) 1f else 0.5f)
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 12.dp)
            ) {
                Text(
                    text = rule.name.ifBlank { appsSummary(rule.packages, labels) },
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textDecoration = if (rule.isEnabled) null else TextDecoration.LineThrough
                )
                val scope = if (rule.isAllApps) {
                    stringResource(R.string.nf_all_apps)
                } else {
                    pluralStringResource(R.plurals.nf_apps_count, rule.packages.size, rule.packages.size)
                }
                val what = stringResource(if (rule.mode == HideMode.ALL) R.string.nf_mode_all else R.string.nf_mode_groups_only)
                Text(
                    text = stringResource(R.string.nf_rule_card_kind, scope, what),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                if (!rule.isAllApps) {
                    Text(
                        text = appsSummary(rule.packages, labels),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (rule.keywords.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.nf_rule_card_words, rule.keywords.joinToString(", ")),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Switch(checked = rule.isEnabled, onCheckedChange = onEnabledChange)
        }
    }
}

@Composable
private fun RuleCard(
    rule: BlockerRule,
    showAppName: Boolean,
    dimmed: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    ElevatedCard(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .alpha(if (rule.isEnabled && !dimmed) 1f else 0.5f)
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 12.dp)
            ) {
                // NotiFilter: says which kind of rule this is; content rules other than
                // denylist live under "Avancé".
                Text(
                    text = if (rule.ruleType == RuleType.DENYLIST) {
                        rule.ruleType.label()
                    } else {
                        stringResource(R.string.nf_rule_card_advanced, rule.ruleType.label())
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                if (showAppName) {
                    Text(
                        text = rule.appLabel(),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textDecoration = if (rule.isEnabled) null else TextDecoration.LineThrough
                    )
                }
                RuleFilterLines(rule)
                if (rule.ruleType == RuleType.THROTTLE) {
                    Text(
                        text = throttleSummary(rule.advancedConfig),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (rule.ruleType == RuleType.STACK) {
                    val context = LocalContext.current
                    // Re-query when the user returns from system settings — otherwise a warning
                    // they just fixed (or newly caused) would be stale until the screen is rebuilt.
                    val lifecycleOwner = LocalLifecycleOwner.current
                    var refreshToken by remember { mutableIntStateOf(0) }
                    DisposableEffect(lifecycleOwner) {
                        val observer = LifecycleEventObserver { _, event ->
                            if (event == Lifecycle.Event.ON_RESUME) refreshToken++
                        }
                        lifecycleOwner.lifecycle.addObserver(observer)
                        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                    }
                    val postBlock = remember(rule.id, refreshToken) {
                        StackedNotificationManager.canPost(context, rule)
                    }
                    if (postBlock != StackedNotificationManager.PostBlock.OK) {
                        val warning = when (postBlock) {
                            StackedNotificationManager.PostBlock.CHANNEL_DISABLED ->
                                stringResource(R.string.stack_warning_channel_disabled)
                            else ->
                                stringResource(R.string.stack_warning_notifications_disabled)
                        }
                        Text(
                            text = warning,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier
                                .padding(top = 4.dp)
                                .clickable {
                                    runCatching {
                                        val intent = when {
                                            postBlock == StackedNotificationManager.PostBlock.CHANNEL_DISABLED &&
                                                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ->
                                                Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                                                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                                    .putExtra(
                                                        Settings.EXTRA_CHANNEL_ID,
                                                        StackChannels.channelIdFor(rule)
                                                    )
                                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ->
                                                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                            else ->
                                                Intent(
                                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                    android.net.Uri.fromParts("package", context.packageName, null)
                                                )
                                        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        context.startActivity(intent)
                                    }
                                }
                        )
                    }
                }
            }
            RuleOptionIcons(rule)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.padding(horizontal = 8.dp)
            ) {
                Icon(
                    imageVector = rule.ruleType.icon(),
                    contentDescription = rule.ruleType.label()
                )
                if (rule.hitCount > 0) {
                    Text(
                        text = stringResource(R.string.hits_count, rule.hitCount),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold
                    )
                } else {
                    Text(
                        text = stringResource(R.string.no_hits),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

/**
 * One line per set filter, phrased as a sentence so the field and match type read without
 * labels; a rule with no filters covers every notification from its app.
 */
@Composable
private fun RuleFilterLines(rule: BlockerRule) {
    val titleLine = rule.titleFilter?.takeIf { it.isNotBlank() }?.let { filter ->
        stringResource(
            if (rule.titleMatchType == MatchType.REGEX) R.string.rule_card_title_regex
            else R.string.rule_card_title_contains,
            filter
        )
    }
    val textLine = rule.textFilter?.takeIf { it.isNotBlank() }?.let { filter ->
        stringResource(
            if (rule.textMatchType == MatchType.REGEX) R.string.rule_card_text_regex
            else R.string.rule_card_text_contains,
            filter
        )
    }
    val lines = listOfNotNull(titleLine, textLine)
    if (lines.isEmpty()) {
        Text(
            text = stringResource(R.string.rule_card_all_notifications),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    } else {
        lines.forEach { line ->
            Text(
                text = line,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
