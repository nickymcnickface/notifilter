package com.donotnotify.donotnotify.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.donotnotify.donotnotify.HideMode
import com.donotnotify.donotnotify.HideRule
import com.donotnotify.donotnotify.HidingPolicy
import com.donotnotify.donotnotify.R
import com.donotnotify.donotnotify.ui.components.AppCheckRow
import com.donotnotify.donotnotify.ui.components.AppChoice
import com.donotnotify.donotnotify.ui.components.ConfirmationDialog
import com.donotnotify.donotnotify.ui.components.NotificationSearchField
import com.donotnotify.donotnotify.ui.components.appsSummary
import com.donotnotify.donotnotify.ui.components.loadAppChoices
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val STEP_APPS = 0
private const val STEP_MODE = 1
private const val STEP_WORDS = 2
private const val STEP_RECAP = 3
private const val STEP_COUNT = 4

/**
 * NotiFilter (G4): makes or edits a "Masquer" rule, as in Spren: the apps (as many as wanted, or
 * every app narrowed by words), what to hide (everything or group conversations only), optional
 * words, then a name and a recap. An existing rule opens on the recap, whose lines lead back to
 * their step; "OK" there returns to the recap.
 */
@Composable
fun HideRuleWizardScreen(
    /** The rule to edit, or null for a new one. */
    rule: HideRule?,
    /** A new rule's starting apps (from History's "Masquer cette appli"). */
    initialPackages: List<String> = emptyList(),
    onSave: (HideRule) -> Unit,
    onDelete: ((HideRule) -> Unit)? = null,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val editing = rule != null
    val startPackages = remember { rule?.packages ?: initialPackages }

    var step by rememberSaveable { mutableIntStateOf(if (editing) STEP_RECAP else STEP_APPS) }
    // Reached from a recap line: the step's buttons lead straight back to the recap.
    var fromRecap by rememberSaveable { mutableStateOf(false) }
    var selected by remember { mutableStateOf(startPackages.toSet()) }
    var allApps by rememberSaveable { mutableStateOf(rule?.isAllApps == true) }
    var mode by rememberSaveable { mutableStateOf(rule?.mode ?: HideMode.ALL) }
    var keywordsText by rememberSaveable { mutableStateOf(rule?.keywords.orEmpty().joinToString(", ")) }
    var name by rememberSaveable { mutableStateOf(rule?.name.orEmpty()) }
    var enabled by rememberSaveable { mutableStateOf(rule?.isEnabled ?: true) }
    var confirmDelete by remember { mutableStateOf(false) }

    val choices by produceState<List<AppChoice>?>(initialValue = null) {
        value = withContext(Dispatchers.IO) { loadAppChoices(context, startPackages) }
    }
    val labels = remember(choices) { choices.orEmpty().associate { it.packageName to it.label } }
    val keywords = remember(keywordsText) { HidingPolicy.parseKeywords(keywordsText) }
    val packages = if (allApps) emptyList() else selected.sortedBy { (labels[it] ?: it).lowercase() }
    val suggestedName = appsSummary(packages, labels)

    val canAdvance = when (step) {
        STEP_APPS -> allApps || selected.isNotEmpty()
        // Every app with no word would hide every notification on the phone.
        STEP_WORDS -> !allApps || keywords.isNotEmpty()
        STEP_RECAP -> (allApps || selected.isNotEmpty()) && (!allApps || keywords.isNotEmpty())
        else -> true
    }

    fun goBack() {
        focusManager.clearFocus()
        when {
            fromRecap -> {
                step = STEP_RECAP
                fromRecap = false
            }
            step == STEP_APPS || (step == STEP_RECAP && editing) -> onClose()
            else -> step--
        }
    }

    fun goNext() {
        focusManager.clearFocus()
        if (step == STEP_RECAP) {
            onSave(
                HideRule(
                    id = rule?.id ?: java.util.UUID.randomUUID().toString(),
                    name = name.trim().ifEmpty { suggestedName }.take(100),
                    packages = packages,
                    mode = mode,
                    keywords = keywords,
                    isEnabled = enabled,
                )
            )
        } else if (fromRecap) {
            step = STEP_RECAP
            fromRecap = false
        } else {
            step++
        }
    }

    BackHandler { goBack() }

    if (confirmDelete && rule != null && onDelete != null) {
        ConfirmationDialog(
            title = stringResource(R.string.nf_rule_delete_title),
            text = stringResource(R.string.nf_rule_delete_confirm),
            confirmLabel = stringResource(R.string.delete),
            onConfirm = {
                confirmDelete = false
                onDelete(rule)
            },
            onDismiss = { confirmDelete = false }
        )
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose, modifier = Modifier.offset(x = (-12).dp)) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.close))
                }
                LinearProgressIndicator(
                    progress = { (step + 1f) / STEP_COUNT },
                    modifier = Modifier.weight(1f),
                )
            }
            Text(
                text = stringResource(R.string.setup_step_indicator, step + 1, STEP_COUNT),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))

            Box(modifier = Modifier
                .fillMaxWidth()
                .weight(1f)) {
                when (step) {
                    STEP_APPS -> AppsStep(
                        choices = choices,
                        pinned = startPackages.toSet(),
                        selected = selected,
                        allApps = allApps,
                        onAllAppsChange = { allApps = it },
                        onToggle = { pkg, checked -> selected = if (checked) selected + pkg else selected - pkg },
                    )
                    STEP_MODE -> ModeStep(mode = mode, onModeChange = { mode = it })
                    STEP_WORDS -> WordsStep(
                        allApps = allApps,
                        text = keywordsText,
                        onTextChange = { keywordsText = it },
                        count = keywords.size,
                    )
                    else -> RecapStep(
                        editing = editing,
                        name = name,
                        suggestedName = suggestedName,
                        onNameChange = { name = it },
                        appsLine = suggestedName,
                        appCount = packages.size,
                        mode = mode,
                        keywords = keywords,
                        enabled = enabled,
                        onEnabledChange = { enabled = it },
                        onEditStep = { target ->
                            fromRecap = true
                            step = target
                        },
                        onDelete = if (editing && onDelete != null) ({ confirmDelete = true }) else null,
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (fromRecap || (step > STEP_APPS && !(step == STEP_RECAP && editing))) {
                    TextButton(onClick = { goBack() }) { Text(stringResource(R.string.setup_back)) }
                }
                Spacer(Modifier.weight(1f))
                Button(onClick = { goNext() }, enabled = canAdvance) {
                    Text(
                        when {
                            step == STEP_RECAP && editing -> stringResource(R.string.save)
                            step == STEP_RECAP -> stringResource(R.string.nf_rule_create)
                            fromRecap -> stringResource(R.string.ok)
                            else -> stringResource(R.string.setup_next)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun StepHeader(title: String, body: String) {
    Text(text = title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    Text(
        text = body,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
    )
}

@Composable
private fun AppsStep(
    choices: List<AppChoice>?,
    /** The rule's apps when the wizard opened: listed first, in a stable order. */
    pinned: Set<String>,
    selected: Set<String>,
    allApps: Boolean,
    onAllAppsChange: (Boolean) -> Unit,
    onToggle: (String, Boolean) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val visible = remember(choices, query) {
        val q = query.trim().lowercase()
        choices.orEmpty()
            .filter { q.isEmpty() || it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q) }
            .sortedWith(compareByDescending<AppChoice> { it.packageName in pinned }.thenBy { it.label.lowercase() })
    }
    Column {
        StepHeader(
            title = stringResource(R.string.nf_wizard_apps_title),
            body = stringResource(R.string.nf_wizard_apps_body),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onAllAppsChange(!allApps) }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.nf_all_apps), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                Text(
                    stringResource(R.string.nf_wizard_all_apps_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Checkbox(checked = allApps, onCheckedChange = onAllAppsChange)
        }
        HorizontalDivider()
        if (!allApps) {
            Text(
                text = pluralStringResource(R.plurals.nf_wizard_selected_count, selected.size, selected.size),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 8.dp)
            )
            NotificationSearchField(query = query, onQueryChange = { query = it })
            if (choices == null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
                LazyColumn {
                    items(visible, key = { it.packageName }) { app ->
                        AppCheckRow(
                            app = app,
                            checked = app.packageName in selected,
                            onCheckedChange = { onToggle(app.packageName, it) }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeStep(mode: HideMode, onModeChange: (HideMode) -> Unit) {
    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
        StepHeader(
            title = stringResource(R.string.nf_wizard_mode_title),
            body = stringResource(R.string.nf_wizard_mode_body),
        )
        ModeOption(
            selected = mode == HideMode.ALL,
            title = stringResource(R.string.nf_mode_all),
            description = stringResource(R.string.nf_mode_all_desc),
            onClick = { onModeChange(HideMode.ALL) },
        )
        ModeOption(
            selected = mode == HideMode.GROUPS_ONLY,
            title = stringResource(R.string.nf_mode_groups_only),
            description = stringResource(R.string.nf_mode_groups_only_desc),
            onClick = { onModeChange(HideMode.GROUPS_ONLY) },
        )
    }
}

@Composable
private fun ModeOption(selected: Boolean, title: String, description: String, onClick: () -> Unit) {
    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = selected, onClick = null)
            Column(modifier = Modifier.padding(start = 12.dp)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun WordsStep(allApps: Boolean, text: String, onTextChange: (String) -> Unit, count: Int) {
    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
        StepHeader(
            title = stringResource(R.string.nf_wizard_words_title),
            body = stringResource(if (allApps) R.string.nf_wizard_words_body_required else R.string.nf_wizard_words_body),
        )
        OutlinedTextField(
            value = text,
            onValueChange = onTextChange,
            placeholder = { Text(stringResource(R.string.nf_wizard_words_placeholder)) },
            minLines = 3,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, imeAction = ImeAction.Default),
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            text = if (count == 0) {
                stringResource(if (allApps) R.string.nf_wizard_words_needed else R.string.nf_wizard_words_none)
            } else {
                pluralStringResource(R.plurals.nf_wizard_words_count, count, count)
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (count == 0 && allApps) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
}

@Composable
private fun RecapStep(
    editing: Boolean,
    name: String,
    suggestedName: String,
    onNameChange: (String) -> Unit,
    appsLine: String,
    appCount: Int,
    mode: HideMode,
    keywords: List<String>,
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    onEditStep: (Int) -> Unit,
    onDelete: (() -> Unit)?,
) {
    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
        StepHeader(
            title = stringResource(if (editing) R.string.nf_wizard_recap_title_edit else R.string.nf_wizard_recap_title),
            body = stringResource(R.string.nf_wizard_recap_body),
        )
        OutlinedTextField(
            value = name,
            onValueChange = onNameChange,
            label = { Text(stringResource(R.string.nf_wizard_name)) },
            placeholder = { Text(suggestedName) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        RecapLine(
            label = stringResource(R.string.nf_wizard_recap_apps),
            value = if (appCount == 0) appsLine else pluralStringResource(R.plurals.nf_apps_count, appCount, appCount) + " · " + appsLine,
            onClick = { onEditStep(STEP_APPS) }
        )
        RecapLine(
            label = stringResource(R.string.nf_wizard_recap_mode),
            value = stringResource(if (mode == HideMode.ALL) R.string.nf_mode_all else R.string.nf_mode_groups_only),
            onClick = { onEditStep(STEP_MODE) }
        )
        RecapLine(
            label = stringResource(R.string.nf_wizard_recap_words),
            value = keywords.joinToString(", ").ifEmpty { stringResource(R.string.nf_wizard_words_none) },
            onClick = { onEditStep(STEP_WORDS) }
        )
        if (editing) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onEnabledChange(!enabled) }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.nf_rule_enabled), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Switch(checked = enabled, onCheckedChange = onEnabledChange)
            }
            HorizontalDivider()
        }
        Text(
            text = stringResource(R.string.nf_wizard_recap_exceptions),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp)
        )
        if (onDelete != null) {
            TextButton(
                onClick = onDelete,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.padding(top = 8.dp)
            ) {
                Text(stringResource(R.string.nf_rule_delete))
            }
        }
    }
}

@Composable
private fun RecapLine(label: String, value: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyLarge)
        }
        Text(stringResource(R.string.nf_wizard_change), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }
    HorizontalDivider()
}
