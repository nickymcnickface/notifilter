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
import com.donotnotify.donotnotify.ui.components.ConfirmationDialog
import com.donotnotify.donotnotify.ui.components.DeleteConfirmationDialog
import com.donotnotify.donotnotify.ui.components.EditRuleDialog
import com.donotnotify.donotnotify.ui.components.HistoryNotificationDetailsDialog
import com.donotnotify.donotnotify.ui.components.InboxNotificationDetailsDialog
import com.donotnotify.donotnotify.health.HealthCheckWorker
import com.donotnotify.donotnotify.ui.components.TabTitleWithCount
import com.donotnotify.donotnotify.setup.SetupState
import com.donotnotify.donotnotify.ui.components.HideAppDialog
import com.donotnotify.donotnotify.ui.screens.HideRuleWizardScreen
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
    private var showSetupWizard by mutableStateOf(false)
    private var wizardShowsWelcome by mutableStateOf(false)

    // NotiFilter: "Masquer" rules and Inbox state.
    private lateinit var hideRuleStorage: HideRuleStorage
    private var hideRules by mutableStateOf<List<HideRule>>(emptyList())
    private var inboxPausedUntil by mutableStateOf(0L)
    // NotiFilter: whether Android lets the Inbox notification reach the shade.
    private var inboxNotificationShown by mutableStateOf(true)
    private var hideRuleWizard by mutableStateOf<HideRuleWizardRequest?>(null)
    private var openInboxRequests by mutableStateOf(0)
    private var openRulesRequests by mutableStateOf(0)
    // "Masquer cette appli" from History: package to name, while its dialog is open.
    private var appToHide by mutableStateOf<Pair<String, String>?>(null)

    /** The hide-rule wizard to show: an existing rule to edit, or a new one with starting apps. */
    private data class HideRuleWizardRequest(val rule: HideRule?, val packages: List<String> = emptyList())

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
        appInfoStorage = AppInfoStorage(this)
        hideRuleStorage = HideRuleStorage(this)
        if (intent?.getBooleanExtra(InboxNotifier.EXTRA_OPEN_INBOX, false) == true) openInboxRequests++
        // NotiFilter (G3): prebuilt rules are never added by themselves; they stay one tap away
        // under Rules → Avancé.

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
            hideRuleWizard = null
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
        // NotiFilter (G5): what waited too long in the Inbox moves to History.
        InboxArchive.autoArchiveExpired(this)
        pastNotifications = notificationHistoryStorage.getHistory()
        blockedNotifications = blockedNotificationHistoryStorage.getHistory()
        rules = ruleStorage.getRules()
        unmonitoredApps = unmonitoredAppsStorage.getUnmonitoredApps()
        hideRules = hideRuleStorage.getAll()
        rulesPaused = RulesPause.isPaused(this)
        inboxPausedUntil = InboxPause.pausedUntil(this)
        inboxNotificationShown = SetupState.canShowInboxNotification(this)
        // Draws the Inbox notification once notification access or permission has just been granted.
        InboxNotifier.requestRefresh(this)
    }

    /**
     * NotiFilter: fires the notification's own action if still cached, else opens its app.
     * False when neither could be done (the user is told so).
     */
    private fun openNotification(context: Context, notification: SimpleNotification): Boolean {
        val action = notification.id?.let { NotificationActionRepository.getAction(it) }
        if (action != null) {
            try {
                val options = android.app.ActivityOptions.makeBasic()
                if (android.os.Build.VERSION.SDK_INT >= 34) {
                    options.setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS)
                }
                action.send(context, 0, Intent().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), null, null, null, options.toBundle())
                return true
            } catch (e: Exception) {
                // Fall through to launching the app.
            }
        }
        val launch = notification.packageName?.let { packageManager.getLaunchIntentForPackage(it) }
        if (launch != null) {
            try {
                startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return true
            } catch (e: Exception) {
                // Reported below.
            }
        }
        Toast.makeText(context, context.getString(R.string.toast_action_unavailable), Toast.LENGTH_SHORT).show()
        return false
    }

    /**
     * NotiFilter (7.4-nf.4): opening an Inbox entry also archives it. Nothing is archived when
     * the app could not be opened. Returns what was archived, for "Annuler".
     */
    private fun openAndArchive(context: Context, notification: SimpleNotification): List<SimpleNotification> {
        if (!openNotification(context, notification)) return emptyList()
        return InboxArchive.archive(context, notification).also { refreshInbox(context) }
    }

    private fun refreshInbox(context: Context) {
        blockedNotifications = blockedNotificationHistoryStorage.getHistory()
        pastNotifications = notificationHistoryStorage.getHistory()
        InboxNotifier.requestRefresh(context)
    }

    /** NotiFilter: the enabled "Masquer" rule that sent this entry to the Inbox, if one can tell. */
    private fun hidingRuleFor(notification: SimpleNotification): HideRule? {
        val pkg = notification.packageName ?: return null
        return hideRules.firstOrNull { rule ->
            rule.isEnabled && rule.covers(pkg) &&
                (rule.keywords.isEmpty() || HidingPolicy.matchesPriorityKeyword(rule.keywords, notification.title, notification.text))
        }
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
        LaunchedEffect(openRulesRequests) {
            if (openRulesRequests > 0) pagerState.animateScrollToPage(PAGE_RULES)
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

        if (showSetupWizard) {
            SetupWizardScreen(
                showWelcome = wizardShowsWelcome,
                onFinish = {
                    showSetupWizard = false
                    isServiceEnabled = isNotificationServiceEnabled()
                },
            )
        } else if (hideRuleWizard != null) {
            val request = hideRuleWizard!!
            // The wizard owns back (one step at a time, then close).
            HideRuleWizardScreen(
                rule = request.rule,
                initialPackages = request.packages,
                onSave = { rule ->
                    hideRuleStorage.save(rule)
                    hideRules = hideRuleStorage.getAll()
                    hideRuleWizard = null
                    Toast.makeText(
                        context,
                        context.getString(if (request.rule == null) R.string.toast_rule_added else R.string.toast_rule_updated),
                        Toast.LENGTH_SHORT
                    ).show()
                    openRulesRequests++
                },
                onDelete = { rule ->
                    hideRuleStorage.delete(rule.id)
                    hideRules = hideRuleStorage.getAll()
                    hideRuleWizard = null
                    Toast.makeText(context, context.getString(R.string.toast_rule_deleted), Toast.LENGTH_SHORT).show()
                    openRulesRequests++
                },
                onClose = { hideRuleWizard = null }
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
                onImported = {
                    hideRules = hideRuleStorage.getAll()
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
                    val archived = InboxArchive.archiveAll(context)
                    refreshInbox(context)
                    Toast.makeText(
                        context,
                        context.resources.getQuantityString(R.plurals.nf_archived_count, archived.size, archived.size),
                        Toast.LENGTH_SHORT
                    ).show()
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
            // NotiFilter: a "Masquer" rule is judged before the upstream rules.
            val hidingRule = remember(notification, hideRules) { hidingRuleFor(notification) }
            val actualBlockingRule = remember(notification, rules, hidingRule) {
                if (hidingRule != null) return@remember null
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
                    val archived = openAndArchive(context, notification)
                    if (archived.isNotEmpty()) {
                        Toast.makeText(
                            context,
                            context.resources.getQuantityString(R.plurals.nf_archived_count, archived.size, archived.size),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                },
                onArchive = {
                    notificationToShowDetailsDialog = null
                    val archived = InboxArchive.archive(context, notification)
                    refreshInbox(context)
                    Toast.makeText(
                        context,
                        context.resources.getQuantityString(R.plurals.nf_archived_count, archived.size, archived.size),
                        Toast.LENGTH_SHORT
                    ).show()
                },
                onViewRule = when {
                    hidingRule != null -> {
                        {
                            notificationToShowDetailsDialog = null
                            hideRuleWizard = HideRuleWizardRequest(hidingRule)
                        }
                    }
                    actualBlockingRule != null -> {
                        {
                            notificationToShowDetailsDialog = null
                            ruleToEdit = actualBlockingRule
                        }
                    }
                    else -> null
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
                },
                onHideApp = notification.packageName
                    ?.takeIf { pkg -> pkg != packageName && pkg !in hideRuleStorage.hiddenPackages() }
                    ?.let { pkg ->
                        {
                            notificationToShowHistoryDetailsDialog = null
                            appToHide = pkg to (notification.appLabel ?: pkg)
                        }
                    },
                onUnarchive = if (notification.archivedAt != null) {
                    {
                        notificationToShowHistoryDetailsDialog = null
                        InboxArchive.unarchive(context, listOf(notification))
                        refreshInbox(context)
                        Toast.makeText(context, context.getString(R.string.nf_toast_unarchived), Toast.LENGTH_SHORT).show()
                    }
                } else {
                    null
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

        appToHide?.let { (pkg, appName) ->
            HideAppDialog(
                appName = appName,
                rules = hideRules,
                onAddToRule = { rule ->
                    hideRuleStorage.addPackage(rule.id, pkg)
                    hideRules = hideRuleStorage.getAll()
                    appToHide = null
                    Toast.makeText(context, context.getString(R.string.nf_toast_app_hidden, appName), Toast.LENGTH_SHORT).show()
                },
                onNewRule = {
                    appToHide = null
                    hideRuleWizard = HideRuleWizardRequest(rule = null, packages = listOf(pkg))
                },
                onDismiss = { appToHide = null }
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
                title = stringResource(R.string.nf_archive_all_title),
                text = androidx.compose.ui.res.pluralStringResource(
                    R.plurals.nf_archive_all_confirm, blockedNotifications.size, blockedNotifications.size
                ),
                confirmLabel = stringResource(R.string.nf_archive_all),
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
            stringResource(R.string.tab_rules) to rules.count { it.isEnabled } + hideRules.count { it.isEnabled }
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
                                text = { Text(stringResource(R.string.nf_archive_inbox_menu)) },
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
                hiddenPackages = hideRules.filter { it.isEnabled }.flatMap { it.packages }.toSet(),
                hideRuleCount = hideRules.size,
                pausedUntil = inboxPausedUntil,
                onNotificationClick = onBlockedNotificationClick,
                // Read on each composition: the Settings screen replaces this one while it is open.
                confirmBeforeOpen = InboxSettings.confirmBeforeOpen(context),
                onOpen = { notification -> openAndArchive(context, notification) },
                onArchive = { notification ->
                    InboxArchive.archive(context, notification).also { refreshInbox(context) }
                },
                onArchiveApp = { packageName ->
                    InboxArchive.archivePackage(context, packageName).also { refreshInbox(context) }
                },
                onArchiveAll = {
                    InboxArchive.archiveAll(context).also { refreshInbox(context) }
                },
                onUnarchive = { archived ->
                    InboxArchive.unarchive(context, archived)
                    refreshInbox(context)
                },
                onUnhideApp = { packageName, appName ->
                    hideRuleStorage.removePackageEverywhere(packageName)
                    hideRules = hideRuleStorage.getAll()
                    Toast.makeText(context, context.getString(R.string.nf_toast_app_unhidden, appName), Toast.LENGTH_SHORT).show()
                },
                onOpenRules = { openRulesRequests++ },
                notificationShown = inboxNotificationShown,
                onNotificationAccessChecked = {
                    inboxNotificationShown = SetupState.canShowInboxNotification(context)
                },
                onResumeHiding = {
                    RulesPause.setPaused(context, false)
                    // The parameter of the same name shadows the activity's state.
                    this@MainActivity.rulesPaused = false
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
                onHideApp = { pkg, appName -> appToHide = pkg to appName },
                hiddenApps = hideRules.filter { it.isEnabled }.flatMap { it.packages }.toSet() + this@MainActivity.packageName
            )

            PAGE_RULES -> RulesScreen(
                hideRules = hideRules,
                rules = rules,
                paused = rulesPaused,
                onPausedChange = { paused ->
                    onRulesPausedChange(paused)
                    inboxPausedUntil = InboxPause.pausedUntil(context)
                },
                onHideRuleClick = { rule -> hideRuleWizard = HideRuleWizardRequest(rule) },
                onHideRuleEnabledChange = { rule, enabled ->
                    hideRuleStorage.setEnabled(rule.id, enabled)
                    hideRules = hideRuleStorage.getAll()
                },
                onCreateHideRuleClick = { hideRuleWizard = HideRuleWizardRequest(rule = null) },
                onRuleClick = onRuleClick,
                onCreateAdvancedRuleClick = onCreateRuleClick,
                onBrowsePrebuiltRulesClick = onBrowsePrebuiltRulesClick,
            )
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