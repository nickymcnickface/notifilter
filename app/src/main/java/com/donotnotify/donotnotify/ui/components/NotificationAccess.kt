package com.donotnotify.donotnotify.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import com.donotnotify.donotnotify.InboxNotifier
import com.donotnotify.donotnotify.setup.SetupState

/**
 * NotiFilter: one tap to let the Inbox notification reach the shade. Asks for the permission
 * while Android still shows its dialog; once it won't (refused twice, or the user turned
 * notifications off in settings), opens the right settings page instead. [onChecked] runs after
 * the dialog, so the caller can re-read [SetupState.canShowInboxNotification]; a return from
 * the settings page is the caller's resume.
 */
@Composable
fun rememberNotificationAccessRequest(onChecked: () -> Unit = {}): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val activity = context.findActivity()
        val askAgainLater = activity != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ActivityCompat.shouldShowRequestPermissionRationale(activity, android.Manifest.permission.POST_NOTIFICATIONS)
        // Refused for good (or no dialog was shown at all): only the settings page can help now.
        if (!granted && !askAgainLater) openNotificationSettings(context)
        InboxNotifier.requestRefresh(context)
        onChecked()
    }
    return {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !SetupState.isPostNotificationsGranted(context)) {
            launcher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        } else {
            openNotificationSettings(context)
        }
    }
}

private fun openNotificationSettings(context: Context) {
    try {
        context.startActivity(SetupState.notificationSettingsIntent(context))
    } catch (_: Exception) {
        // Some builds lack the channel page: fall back to the app's notification page.
        try {
            context.startActivity(
                android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    .setData(android.net.Uri.parse("package:${context.packageName}"))
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
