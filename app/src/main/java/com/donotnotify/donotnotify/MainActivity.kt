package com.donotnotify.donotnotify

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton // Import IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface // Import Surface
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.donotnotify.donotnotify.ui.components.AutoAddedRulesDialog
import com.donotnotify.donotnotify.ui.components.ConfirmationDialog
import com.donotnotify.donotnotify.ui.components.DeleteConfirmationDialog
import com.donotnotify.donotnotify.ui.components.EditRuleDialog
import com.donotnotify.donotnotify.ui.components.HistoryNotificationDetailsDialog
import com.donotnotify.donotnotify.ui.components.InboxNotificationDetailsDialog
import com.donotnotify.donotnotify.health.HealthCheckWorker
import com.donotnotify.donotnotify.ui.components.TabTitleWithCount
import com.donotnotify.donotnotify.setup.SetupState
import com.donotnotify.donotnotify.ui.screens.HiddenAppsScreen
import com.donotnotify.donotnotify.ui.screens.HistoryScreen
import com.donotnotify.donotnotify.ui.screens.InboxScreen
import com.donotnotify.donotnotify.ui.screens.PrebuiltRulesScreen
import com.donotnotify.donotnotify.ui.screens.RulesScreen
import com.donotnotify.donotnotify.ui.screens.RuleWizardScreen
import com.donotnotify.donotnotify.ui.screens.SettingsScreen
import com.donotnotify.donotnotify.ui.screens.SetupWizardScreen
import com.donotnotify.donotnotify.ui.theme.DoNotNotifyTheme
import com.google.accompanist.systemuicontroller.rememberSystemUiController
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
class MainActivity : ComponentActivity() {
    private lateinit var ruleStorage: RuleStorage
    private lateinit var notificationHistoryStorage: NotificationHistoryStorage
    private lateinit var blockedNotificationHistoryStorage: BlockedNotificationHistoryStorage
    private lateinit var unmonitoredAppsStorage: UnmonitoredAppsStorage
    private lateinit var prebuiltRulesRepository: PrebuiltRulesRepository
    private lateinit var appInfoStorage: AppInfoStorage
    private var isServiceEnabled by mutableStateOf(false)
    private var rulesPaused by mutableStateOf(false)
    private var pastNotifications by mutableStateOf<List<SimpleNotification>>(emptyList())
    private var blockedNotifications by mutableStateOf<List<SimpleNotification>>(emptyList())
    private var rules by mutableStateOf<List<BlockerRule>>(emptyList())
    private var unmonitoredApps by mutableStateOf<Set<String>>(emptySet())
    private var showSettingsScreen by mutableStateOf(false)
    private var showPrebuiltRulesScreen by mutableStateOf(false)
    private var showRuleWizard by mutableStateOf(false)
    // The History notification the wizard was opened from, to prefill it; null from the Rules tab.
    private var ruleWizardNotification by mutableStateOf<SimpleNotification?>(null)
    private var autoAddedApps by mutableStateOf<List<String>>(emptyList())
    private var showAutoAddedDialog by mutableStateOf(false)
    private var showSetupWizard by mutableStateOf(false)
    private var wizardShowsWelcome by mutableStateOf(false)

    // NotiFilter: Inbox state.
    private lateinit var hiddenAppsStorage: HiddenAppsStorage
    private var hiddenApps by mutableStateOf<Map<String, HideMode>>(emptyMap())
    private var inboxPausedUntil by mutableStateOf(0L)
    private var showHiddenAppsScreen by mutableStateOf(false)
    private var openInboxRequests by mutableStateOf(0)

    private companion object {
        // NotiFilter: the Inbox is the first tab.
        const val PAGE_INBOX = 0
        const val PAGE_HISTORY = 1
        const val PAGE_RULES = 2
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        ruleStorage = RuleStorage(this)
        rulesPaused = RulesPause.isPaused(this)
        notificationHistoryStorage = NotificationHistoryStorage(this)
        blockedNotificationHistoryStorage = BlockedNotificationHistoryStorage(this)
        unmonitoredAppsStorage = UnmonitoredAppsStorage(this)
        prebuiltRulesRepository = PrebuiltRulesRepository(this)
        appInfoStorage = AppInfoStorage(this)
        hiddenAppsStorage = HiddenAppsStorage(this)
        if (intent?.getBooleanExtra(InboxNotifier.EXTRA_OPEN_INBOX, false) == true) openInboxRequests++

        val newApps = checkForNewRules()
        if (newApps.isNotEmpty()) {
            autoAddedApps = newApps
            val sharedPreferences = getSharedPreferences("settings", Context.MODE_PRIVATE)
            if (sharedPreferences.getBoolean("show_auto_add_dialog", true)) {
                showAutoAddedDialog = true
            }
        }

        isServiceEnabled = isNotificationServiceEnabled()
        wizardShowsWelcome = !isServiceEnabled && SetupState.lastSeenSetupVersion(this) == 0
        showSetupWizard = SetupState.shouldShowSetupWizard(this) ||
            intent?.getBooleanExtra(HealthCheckWorker.EXTRA_OPEN_WIZARD, false) == true
        setContent {
            DoNotNotifyTheme {
                val systemUiController = rememberSystemUiController()
                val useDarkIcons = MaterialTheme.colorScheme.background.luminance() > 0.5f
                SideEffect {
                    systemUiController.setSystemBarsColor(
                        color = Color.Transparent,
                        darkIcons = useDarkIcons
                    )
                }
                MainScreen()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(InboxNotifier.EXTRA_OPEN_INBOX, false)) {
            // Tapped the Inbox notification: show the Inbox whatever screen was open.
            showSettingsScreen = false
            showHiddenAppsScreen = false
            showPrebuiltRulesScreen = false
            showRuleWizard = false
            openInboxRequests++
        }
    }

    override fun onResume() {
        super.onResume()
        isServiceEnabled = isNotificationServiceEnabled()
        if (!isServiceEnabled) {
            showSetupWizard = true
        }
        pastNotifications = notificationHistoryStorage.getHistory()
        blockedNotifications = blockedNotificationHistoryStorage.getHistory()
        rules = ruleStorage.getRules()
        unmonitoredApps = unmonitoredAppsStorage.getUnmonitoredApps()
        hiddenApps = hiddenAppsStorage.getAll()
        inboxPausedUntil = InboxPause.pausedUntil(this)
        // Draws the Inbox notification once notification access or permission has just been granted.
        InboxNotifier.requestRefresh(this)
    }

    /** NotiFilter: fires the notification's own action if still cached, else opens its app. */
    private fun openNotification(context: Context, notification: SimpleNotification) {
        val action = notification.id?.let { NotificationActionRepository.getAction(it) }
        if (action != null) {
            try {
                val options = android.app.ActivityOptions.makeBasic()
                if (android.os.Build.VERSION.SDK_INT >= 34) {
                    options.setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS)
                }
                action.send(context, 0, Intent().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), null, null, null, options.toBundle())
                return
            } catch (e: Exception) {
                // Fall through to launching the app.
            }
        }
        val launch = notification.packageName?.let { packageManager.getLaunchIntentForPackage(it) }
        if (launch != null) {
            startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } else {
            Toast.makeText(context, context.getString(R.string.toast_action_unavailable), Toast.LENGTH_SHORT).show()
        }
    }

    private fun refreshInbox(context: Context) {
        blockedNotifications = blockedNotificationHistoryStorage.getHistory()
        InboxNotifier.requestRefresh(context)
    }

    private fun checkForNewRules(): List<String> {
        val sharedPreferences = getSharedPreferences("settings", Context.MODE_PRIVATE)
        val processedPackages = sharedPreferences.getStringSet("processed_packages", emptySet()) ?: emptySet()
        val installedPackages = packageManager.getInstalledPackages(0).map { it.packageName }.toSet()
        val prebuiltRules = prebuiltRulesRepository.getPrebuiltRules()
        val existingRules = ruleStorage.getRules()

        val newRules = prebuiltRules.filter { rule ->
            val packageName = rule.packageName ?: return@filter false
            packageName in installedPackages &&
                    packageName !in processedPackages &&
                    existingRules.none { it.packageName == packageName }
        }

        if (newRules.isNotEmpty()) {
            ruleStorage.addRules(newRules)

            val newProcessedPackages = processedPackages + newRules.mapNotNull { it.packageName }
            with(sharedPreferences.edit()) {
                putStringSet("processed_packages", newProcessedPackages)
                apply()
            }
            // Record the locale these rules were installed under, so a later language change
            // can be detected and stale fail-closed allowlists reconciled.
            PrebuiltRuleReconciler.stampCurrentLocale(this)
            return newRules.mapNotNull { it.appName }
        }
        return emptyList()
    }

    @Composable
    private fun MainScreen() {
        val context = LocalContext.current
        var notificationToShowDetailsDialog by remember { mutableStateOf<SimpleNotification?>(null) }
        var notificationToShowHistoryDetailsDialog by remember { mutableStateOf<SimpleNotification?>(null) }
        var ruleToEdit by remember { mutableStateOf<BlockerRule?>(null) }
        var notificationToDelete by remember { mutableStateOf<SimpleNotification?>(null) }
        val pagerState = rememberPagerState(pageCount = { 3 })
        val coroutineScope = rememberCoroutineScope()

        LaunchedEffect(openInboxRequests) {
            if (openInboxRequests > 0) pagerState.scrollToPage(PAGE_INBOX)
        }

        DisposableEffect(Unit) {
            val historyUpdateReceiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    if (intent?.action == NotificationBlockerService.ACTION_HISTORY_UPDATED) {
                        pastNotifications = notificationHistoryStorage.getHistory()
                        blockedNotifications = blockedNotificationHistoryStorage.getHistory()
                    }
                }
            }
            ContextCompat.registerReceiver(
                context,
                historyUpdateReceiver,
                IntentFilter(NotificationBlockerService.ACTION_HISTORY_UPDATED),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            onDispose {
                context.unregisterReceiver(historyUpdateReceiver)
            }
        }

        if (showAutoAddedDialog && pagerState.currentPage == PAGE_RULES) {
            AutoAddedRulesDialog(
                addedApps = autoAddedApps,
                onDismiss = { showAutoAddedDialog = false },
                onDoNotShowAgain = {
                    showAutoAddedDialog = false
                    val sharedPreferences = getSharedPreferences("settings", Context.MODE_PRIVATE)
                    with(sharedPreferences.edit()) {
                        putBoolean("show_auto_add_dialog", false)
                        apply()
                    }
                }
            )
        }

        if (showSetupWizard) {
            SetupWizardScreen(
                showWelcome = wizardShowsWelcome,
                onFinish = {
                    showSetupWizard = false
                    isServiceEnabled = isNotificationServiceEnabled()
                },
            )
        } else if (showHiddenAppsScreen) {
            BackHandler { showHiddenAppsScreen = false }
            HiddenAppsScreen(
                hiddenApps = hiddenApps,
                onSetMode = { packageName, mode ->
                    hiddenAppsStorage.set(packageName, mode)
                    hiddenApps = hiddenAppsStorage.getAll()
                },
                onClose = { showHiddenAppsScreen = false }
            )
        } else if (showSettingsScreen) {
            BackHandler {
                showSettingsScreen = false
                rules = ruleStorage.getRules()
            }
            SettingsScreen(
                onClose = {
                    showSettingsScreen = false
                    rules = ruleStorage.getRules()
                },
                hiddenAppsCount = hiddenApps.size,
                onOpenHiddenApps = { showHiddenAppsScreen = true },
                onImported = {
                    hiddenApps = hiddenAppsStorage.getAll()
                    rules = ruleStorage.getRules()
                }
            )
        } else if (showPrebuiltRulesScreen) {
            BackHandler { showPrebuiltRulesScreen = false }
            PrebuiltRulesScreen(
                userRules = rules,
                onClose = { showPrebuiltRulesScreen = false },
                onAddRule = { rule ->
                    rules = ruleStorage.addRules(listOf(rule))
                    StackChannelsAndroid.sync(context)
                    Toast.makeText(context, context.getString(R.string.toast_rule_added), Toast.LENGTH_SHORT).show()
                }
            )
        } else if (showRuleWizard) {
            // No BackHandler here: the wizard owns back (keyboard first, then
            // step-back, then close).
            RuleWizardScreen(
                existingRules = rules,
                pastNotifications = pastNotifications,
                blockedNotifications = blockedNotifications,
                onClose = { showRuleWizard = false },
                onCreateRule = { rule ->
                    rules = ruleStorage.addRules(listOf(rule))
                    StackChannelsAndroid.sync(context)
                    showRuleWizard = false
                    Toast.makeText(context, context.getString(R.string.toast_rule_added), Toast.LENGTH_SHORT).show()
                    coroutineScope.launch { pagerState.animateScrollToPage(PAGE_RULES) }
                },
                initialNotification = ruleWizardNotification,
            )
        } else {
            TabbedScreen(
                pagerState = pagerState,
                pastNotifications = pastNotifications,
                blockedNotifications = blockedNotifications,
                rules = rules,
                unmonitoredApps = unmonitoredApps,
                onNotificationClick = { notification -> notificationToShowHistoryDetailsDialog = notification },
                onBlockedNotificationClick = { notification ->
                    notificationToShowDetailsDialog = notification
                },
                onClearHistory = {
                    notificationHistoryStorage.clearHistory()
                    appInfoStorage.clearAllAppInfo()
                    pastNotifications = emptyList()
                    Toast.makeText(context, context.getString(R.string.toast_history_cleared), Toast.LENGTH_SHORT).show()
                },
                onClearBlockedHistory = {
                    blockedNotificationHistoryStorage.clearHistory()
                    refreshInbox(context)
                    Toast.makeText(context, context.getString(R.string.nf_toast_inbox_cleared), Toast.LENGTH_SHORT).show()
                },
                onRuleClick = { rule -> ruleToEdit = rule },
                onCreateRuleClick = {
                    ruleWizardNotification = null
                    showRuleWizard = true
                },
                onDeleteNotificationClick = { notification -> notificationToDelete = notification },
                onDeleteHistoryNotificationClick = { notification ->
                    notificationHistoryStorage.deleteNotification(notification)
                    pastNotifications = notificationHistoryStorage.getHistory()
                    Toast.makeText(context, context.getString(R.string.toast_notification_deleted), Toast.LENGTH_SHORT).show()
                },
                onSettingsClick = { showSettingsScreen = true },
                onBrowsePrebuiltRulesClick = { showPrebuiltRulesScreen = true },
                rulesPaused = rulesPaused,
                onRulesPausedChange = { paused ->
                    RulesPause.setPaused(context, paused)
                    rulesPaused = paused
                },
                onStopMonitoring = { packageName, appName ->
                    unmonitoredAppsStorage.addApp(packageName)
                    unmonitoredApps = unmonitoredAppsStorage.getUnmonitoredApps()
                    notificationHistoryStorage.deleteNotificationsFromPackage(packageName)
                    pastNotifications = notificationHistoryStorage.getHistory()
                    appInfoStorage.deleteAppInfo(packageName)
                    Toast.makeText(context, context.getString(R.string.toast_stopped_monitoring, appName), Toast.LENGTH_SHORT).show()
                },
                onResumeMonitoring = { packageName ->
                    unmonitoredAppsStorage.removeApp(packageName)
                    unmonitoredApps = unmonitoredAppsStorage.getUnmonitoredApps()
                    Toast.makeText(context, context.getString(R.string.toast_resumed_monitoring, packageName), Toast.LENGTH_SHORT).show()
                }
            )
        }

        notificationToShowDetailsDialog?.let { notification ->
            val actualBlockingRule = remember(notification, rules, hiddenApps) {
                // NotiFilter: an entry from a hidden app was not blocked by any rule.
                if (notification.packageName in hiddenApps) return@remember null
                // The app's own rules, then all-apps ones: the order the listener judges them in.
                val rulesForPackage = rules
                    .filter { it.appliesTo(notification.packageName) && it.isEnabled }
                    .sortedBy { it.isAllApps }
                // STACK rules are intentionally excluded: they do not block, so a
                // stack-only match correctly leaves the blocking-rule resolution null.
                // THROTTLE rules come last: they only block repeats.
                val allowlistRules = rulesForPackage.filter { it.ruleType == RuleType.ALLOWLIST }
                val denylistRules = rulesForPackage.filter { it.ruleType == RuleType.DENYLIST }

                var result: BlockerRule? = null

                // Check if blocked by a denylist rule
                for (rule in denylistRules) {
                    if (RuleMatcher.matches(rule, notification.packageName, notification.title, notification.text)) {
                        result = rule
                        break
                    }
                }

                // If not blocked by a denylist rule, and there are allowlist rules, show the first allowlist rule.
                if (result == null && allowlistRules.isNotEmpty()) {
                    result = allowlistRules.firstOrNull()
                }

                // Otherwise it was a repeat held back by a THROTTLE rule.
                if (result == null) {
                    result = rulesForPackage.firstOrNull {
                        it.ruleType == RuleType.THROTTLE &&
                            RuleMatcher.matches(it, notification.packageName, notification.title, notification.text)
                    }
                }
                result
            }

            InboxNotificationDetailsDialog(
                notification = notification,
                onDismiss = { notificationToShowDetailsDialog = null },
                onOpen = {
                    notificationToShowDetailsDialog = null
                    openNotification(context, notification)
                },
                onDelete = {
                    notificationToShowDetailsDialog = null
                    blockedNotificationHistoryStorage.deleteNotification(notification)
                    refreshInbox(context)
                    Toast.makeText(context, context.getString(R.string.toast_notification_deleted), Toast.LENGTH_SHORT).show()
                },
                onViewRule = actualBlockingRule?.let { rule ->
                    {
                        notificationToShowDetailsDialog = null
                        ruleToEdit = rule
                    }
                }
            )
        }
        
        notificationToShowHistoryDetailsDialog?.let { notification ->
            val isActionAvailable = if (notification.id != null) {
                NotificationActionRepository.getAction(notification.id) != null
            } else {
                false
            }
            HistoryNotificationDetailsDialog(
                notification = notification,
                isActionAvailable = isActionAvailable,
                onDismiss = { notificationToShowHistoryDetailsDialog = null },
                onTriggerAction = {
                    val intent = if (notification.id != null) NotificationActionRepository.getAction(notification.id) else null
                    if (intent != null) {
                        try {
                            val options = android.app.ActivityOptions.makeBasic()
                            if (android.os.Build.VERSION.SDK_INT >= 34) {
                                options.setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS)
                            }

                            val actionIntent = Intent()
                            actionIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

                            intent.send(context, 0, actionIntent, null, null, null, options.toBundle())
                        } catch (e: Exception) {
                            Toast.makeText(context, context.getString(R.string.toast_failed_to_trigger), Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        Toast.makeText(context, context.getString(R.string.toast_action_unavailable), Toast.LENGTH_SHORT).show()
                    }
                    notificationToShowHistoryDetailsDialog = null
                },
                onCreateRule = {
                    notificationToShowHistoryDetailsDialog = null
                    ruleWizardNotification = notification
                    showRuleWizard = true
                }
            )
        }

        ruleToEdit?.let { rule ->
            EditRuleDialog(
                rule = rule,
                onDismiss = { ruleToEdit = null },
                onUpdateRule = { oldRule, newRule ->
                    // Id-keyed: storage re-reads current state and forces the committed rule back
                    // onto oldRule.id. The old indexOf() compared hitCount, so a listener writeback
                    // racing this dialog returned -1 and the edit was silently dropped.
                    ruleStorage.updateRuleById(oldRule.id, newRule)?.let { rules = it }
                    // The stack's group key is derived from rule *content*, so an edit that changes
                    // any matched field strands the old stack under the pre-edit key. Tear it down
                    // — but only when the key actually moved, so a cosmetic edit (e.g. renaming the
                    // rule) doesn't needlessly dismiss the user's live stack. An all-apps rule may
                    // have a stack per source app; cancelStacksForRule finds them all.
                    if (oldRule.ruleType == RuleType.STACK &&
                        (StackedNotificationManager.stackKeyChanged(oldRule, newRule) || newRule.ruleType != RuleType.STACK)
                    ) {
                        StackedNotificationManager.cancelStacksForRule(context, oldRule)
                    }
                    StackChannelsAndroid.sync(context)
                    ruleToEdit = null
                    Toast.makeText(context, context.getString(R.string.toast_rule_updated), Toast.LENGTH_SHORT).show()
                    coroutineScope.launch { pagerState.animateScrollToPage(PAGE_RULES) }
                },
                onDeleteRule = { deleted ->
                    rules = ruleStorage.deleteRuleById(deleted.id)
                    if (deleted.ruleType == RuleType.STACK) {
                        StackedNotificationManager.cancelStacksForRule(context, deleted)
                    }
                    StackChannelsAndroid.sync(context)
                    ruleToEdit = null
                    Toast.makeText(context, context.getString(R.string.toast_rule_deleted), Toast.LENGTH_SHORT).show()
                    coroutineScope.launch { pagerState.animateScrollToPage(PAGE_RULES) }
                }
            )
        }

        notificationToDelete?.let { notification ->
            DeleteConfirmationDialog(
                itemName = context.getString(R.string.blocked_notification_from, notification.appLabel.orEmpty()),
                onDismiss = { notificationToDelete = null },
                onConfirm = {
                    blockedNotificationHistoryStorage.deleteNotification(notification)
                    blockedNotifications = blockedNotificationHistoryStorage.getHistory()
                    notificationToDelete = null
                    Toast.makeText(context, context.getString(R.string.toast_notification_deleted), Toast.LENGTH_SHORT).show()
                }
            )
        }
    }

    @Composable
    private fun TabbedScreen(
        pagerState: PagerState,
        pastNotifications: List<SimpleNotification>,
        blockedNotifications: List<SimpleNotification>,
        rules: List<BlockerRule>,
        unmonitoredApps: Set<String>,
        onNotificationClick: (SimpleNotification) -> Unit,
        onBlockedNotificationClick: (SimpleNotification) -> Unit,
        onClearHistory: () -> Unit,
        onClearBlockedHistory: () -> Unit,
        onRuleClick: (BlockerRule) -> Unit,
        onCreateRuleClick: () -> Unit,
        onDeleteNotificationClick: (SimpleNotification) -> Unit,
        onDeleteHistoryNotificationClick: (SimpleNotification) -> Unit,
        onSettingsClick: () -> Unit,
        onBrowsePrebuiltRulesClick: () -> Unit,
        rulesPaused: Boolean,
        onRulesPausedChange: (Boolean) -> Unit,
        onStopMonitoring: (String, String) -> Unit,
        onResumeMonitoring: (String) -> Unit
    ) {
        val coroutineScope = rememberCoroutineScope()
        var menuExpanded by remember { mutableStateOf(false) }
        var showClearHistoryDialog by remember { mutableStateOf(false) }
        var showClearBlockedHistoryDialog by remember { mutableStateOf(false) }

        if (showClearHistoryDialog) {
            ConfirmationDialog(
                title = stringResource(R.string.clear_history_title),
                text = stringResource(R.string.clear_history_confirm),
                confirmLabel = stringResource(R.string.clear),
                onConfirm = {
                    onClearHistory()
                    showClearHistoryDialog = false
                },
                onDismiss = { showClearHistoryDialog = false }
            )
        }
        if (showClearBlockedHistoryDialog) {
            ConfirmationDialog(
                title = stringResource(R.string.nf_clear_inbox_title),
                text = androidx.compose.ui.res.pluralStringResource(
                    R.plurals.nf_clear_inbox_confirm, blockedNotifications.size, blockedNotifications.size
                ),
                confirmLabel = stringResource(R.string.nf_clear_inbox),
                onConfirm = {
                    onClearBlockedHistory()
                    showClearBlockedHistoryDialog = false
                },
                onDismiss = { showClearBlockedHistoryDialog = false }
            )
        }

        val tabs = listOf(
            stringResource(R.string.nf_tab_inbox) to blockedNotifications.size,
            stringResource(R.string.tab_history) to pastNotifications.size,
            stringResource(R.string.tab_rules) to rules.count { it.isEnabled }
        )

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.app_name)) },
                    actions = {
                        IconButton(onClick = onSettingsClick) {
                            Icon(
                                Icons.Default.Settings,
                                contentDescription = stringResource(R.string.settings)
                            )
                        }
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(
                                Icons.Default.MoreVert,
                                contentDescription = stringResource(R.string.more_options)
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.clear_history)) },
                                enabled = pastNotifications.isNotEmpty(),
                                onClick = {
                                    menuExpanded = false
                                    showClearHistoryDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.nf_clear_inbox)) },
                                enabled = blockedNotifications.isNotEmpty(),
                                onClick = {
                                    menuExpanded = false
                                    showClearBlockedHistoryDialog = true
                                }
                            )
                        }
                    }
                )
            }
        ) { innerPadding ->
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
                Column(modifier = Modifier.padding(innerPadding)) {
                    PrimaryTabRow(
                        selectedTabIndex = pagerState.currentPage,
                    ) {
                        tabs.forEachIndexed { index, (title, count) ->
                            val selected = pagerState.currentPage == index
                            Tab(
                                selected = selected,
                                onClick = { coroutineScope.launch { pagerState.animateScrollToPage(index) } },
                                text = { TabTitleWithCount(title, count, selected) },
                                selectedContentColor = MaterialTheme.colorScheme.onSurface,
                                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f) // Adjust alpha for unselected tab text
                            )
                        }
                    }
                    HorizontalPager(state = pagerState) {
                        PagerScreenContent(
                            page = it,
                            pastNotifications = pastNotifications,
                            blockedNotifications = blockedNotifications,
                            rules = rules,
                            unmonitoredApps = unmonitoredApps,
                            onNotificationClick = onNotificationClick,
                            onBlockedNotificationClick = onBlockedNotificationClick,
                            onRuleClick = onRuleClick,
                            onCreateRuleClick = onCreateRuleClick,
                            onDeleteNotificationClick = onDeleteNotificationClick,
                            onDeleteHistoryNotificationClick = onDeleteHistoryNotificationClick,
                            onBrowsePrebuiltRulesClick = onBrowsePrebuiltRulesClick,
                            rulesPaused = rulesPaused,
                            onRulesPausedChange = onRulesPausedChange,
                            onStopMonitoring = onStopMonitoring,
                            onResumeMonitoring = onResumeMonitoring
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun PagerScreenContent(
        page: Int,
        pastNotifications: List<SimpleNotification>,
        blockedNotifications: List<SimpleNotification>,
        rules: List<BlockerRule>,
        unmonitoredApps: Set<String>,
        onNotificationClick: (SimpleNotification) -> Unit,
        onBlockedNotificationClick: (SimpleNotification) -> Unit,
        onRuleClick: (BlockerRule) -> Unit,
        onCreateRuleClick: () -> Unit,
        onDeleteNotificationClick: (SimpleNotification) -> Unit,
        onDeleteHistoryNotificationClick: (SimpleNotification) -> Unit,
        onBrowsePrebuiltRulesClick: () -> Unit,
        rulesPaused: Boolean,
        onRulesPausedChange: (Boolean) -> Unit,
        onStopMonitoring: (String, String) -> Unit,
        onResumeMonitoring: (String) -> Unit
    ) {
        val context = LocalContext.current
        when (page) {
            PAGE_INBOX -> InboxScreen(
                notifications = blockedNotifications,
                hiddenApps = hiddenApps,
                pausedUntil = inboxPausedUntil,
                onNotificationClick = onBlockedNotificationClick,
                onDeleteNotification = { notification ->
                    blockedNotificationHistoryStorage.deleteNotification(notification)
                    refreshInbox(context)
                },
                onRestoreNotification = { notification ->
                    blockedNotificationHistoryStorage.restoreNotification(notification)
                    refreshInbox(context)
                },
                onDeleteApp = { packageName ->
                    blockedNotificationHistoryStorage.deleteNotificationsFromPackage(packageName)
                    refreshInbox(context)
                },
                onUnhideApp = { packageName ->
                    hiddenAppsStorage.set(packageName, null)
                    hiddenApps = hiddenAppsStorage.getAll()
                    Toast.makeText(context, context.getString(R.string.nf_toast_app_unhidden), Toast.LENGTH_SHORT).show()
                },
                onClearInbox = {
                    blockedNotificationHistoryStorage.clearHistory()
                    refreshInbox(context)
                },
                onOpenHiddenApps = { showHiddenAppsScreen = true },
                onResumeHiding = {
                    InboxPause.resume(context)
                    InboxRefreshWorker.cancel(context)
                    InboxNotifier.onPauseChanged(context)
                    inboxPausedUntil = 0L
                }
            )

            PAGE_HISTORY -> HistoryScreen(
                pastNotifications,
                unmonitoredApps,
                onNotificationClick,
                onDeleteHistoryNotificationClick,
                onStopMonitoring,
                onResumeMonitoring,
                onHideApp = { packageName, appName ->
                    hiddenAppsStorage.set(packageName, HideMode.ALL)
                    hiddenApps = hiddenAppsStorage.getAll()
                    Toast.makeText(context, context.getString(R.string.nf_toast_app_hidden, appName), Toast.LENGTH_SHORT).show()
                },
                hiddenApps = hiddenApps.keys
            )

            PAGE_RULES -> RulesScreen(rules, onRuleClick, onCreateRuleClick, onBrowsePrebuiltRulesClick, rulesPaused, onRulesPausedChange)
        }
    }

    private fun isNotificationServiceEnabled(): Boolean {
        val enabledListeners = NotificationManagerCompat.getEnabledListenerPackages(this)
        return enabledListeners.contains(packageName)
    }
}

fun Color.luminance(): Float {
    return (this.red * 0.2126f + this.green * 0.7152f + this.blue * 0.0722f)
}