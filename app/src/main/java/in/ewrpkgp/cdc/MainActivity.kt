package `in`.ewrpkgp.cdc

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import `in`.ewrpkgp.cdc.data.notifications.AndroidNoticeNotifier
import `in`.ewrpkgp.cdc.ui.CdcPortalApp
import `in`.ewrpkgp.cdc.ui.state.PortalViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: PortalViewModel by viewModels {
        PortalViewModel.Factory(application as CdcApplication)
    }

    private val gmailAuthLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        viewModel.handleGmailAuthResult(result.data)
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.updateNotificationPermission(granted)
        if (granted) {
            viewModel.setBackgroundSyncEnabled(true)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleNotificationIntent(intent)
        viewModel.updateNotificationPermission(hasNotificationPermission())
        setContent {
            CdcPortalApp(
                viewModel = viewModel,
                onLaunchGmailAuth = { authIntent -> gmailAuthLauncher.launch(authIntent) },
                onRequestNotificationPermission = { requestNotificationPermissionIfNeeded() },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotificationIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        viewModel.updateNotificationPermission(hasNotificationPermission())
        viewModel.onAppForegrounded()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            viewModel.onAppBackgrounded()
        }
    }

    private fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotificationPermission()) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.updateNotificationPermission(true)
        }
    }

    private fun handleNotificationIntent(intent: Intent?) {
        intent ?: return
        val tab = intent.getStringExtra(AndroidNoticeNotifier.EXTRA_OPEN_TAB) ?: return
        if (tab == "notices") {
            val noticeId = intent.getStringExtra(AndroidNoticeNotifier.EXTRA_NOTICE_ID)
            val query = intent.getStringExtra(AndroidNoticeNotifier.EXTRA_NOTICE_QUERY)
            if (!noticeId.isNullOrBlank()) {
                (application as? CdcApplication)?.noticeNotifier?.cancelNoticeNotification(noticeId)
            }
            viewModel.openNoticesFromNotification(noticeId, query)
            intent.removeExtra(AndroidNoticeNotifier.EXTRA_OPEN_TAB)
            intent.removeExtra(AndroidNoticeNotifier.EXTRA_NOTICE_ID)
            intent.removeExtra(AndroidNoticeNotifier.EXTRA_NOTICE_QUERY)
        }
    }
}
