package `in`.ewrpkgp.cdc

import android.app.Activity
import android.app.Application
import android.os.Bundle
import `in`.ewrpkgp.cdc.data.erp.ErpClient
import `in`.ewrpkgp.cdc.data.erp.ErpCookieJar
import `in`.ewrpkgp.cdc.data.gmail.GmailAuthManager
import `in`.ewrpkgp.cdc.data.gmail.GmailOtpClient
import `in`.ewrpkgp.cdc.data.matcher.MatcherApiClient
import `in`.ewrpkgp.cdc.data.model.ErpStage
import `in`.ewrpkgp.cdc.data.notifications.AndroidNoticeNotifier
import `in`.ewrpkgp.cdc.data.poller.ErpBackgroundPoller
import `in`.ewrpkgp.cdc.data.poller.ErpSyncScheduler
import `in`.ewrpkgp.cdc.data.poller.LiveErpSessionAdapter
import `in`.ewrpkgp.cdc.data.security.SecureStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

class CdcApplication : Application() {

    lateinit var secureStorage: SecureStorage
        private set
    lateinit var erpCookieJar: ErpCookieJar
        private set
    lateinit var erpClient: ErpClient
        private set
    lateinit var gmailOtpClient: GmailOtpClient
        private set
    lateinit var gmailAuthManager: GmailAuthManager
        private set
    lateinit var matcherApiClient: MatcherApiClient
        private set
    lateinit var noticeNotifier: AndroidNoticeNotifier
        private set
    lateinit var backgroundPoller: ErpBackgroundPoller
        private set

    val erpSessionMutex: Mutex = Mutex()

    private val releaseScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val releaseGeneration = AtomicInteger(0)

    private val startedActivities = AtomicInteger(0)
    val isAppInForeground: Boolean
        get() = startedActivities.get() > 0

    fun backgroundPollerSessionActive(): Boolean =
        erpClient.getSessionState().stage == ErpStage.AUTHENTICATED

    /**
     * Leave the single ERP slot when the app is no longer on screen.
     * The short grace covers the lifecycle order where [isAppInForeground] is
     * still true inside `onStop`, and lets a same-moment return cancel the release.
     * WorkManager repeats the logout if this process is killed before it finishes.
     */
    fun scheduleSessionRelease() {
        val generation = releaseGeneration.incrementAndGet()
        ErpSyncScheduler.enqueueSessionRelease(this)
        releaseScope.launch {
            delay(SESSION_RELEASE_GRACE_MS)
            releaseErpSessionIfBackground(generation)
        }
    }

    fun cancelSessionRelease() {
        releaseGeneration.incrementAndGet()
        ErpSyncScheduler.cancelSessionRelease(this)
    }

    suspend fun releaseErpSessionIfBackground(generation: Int? = null): Boolean {
        return withContext(NonCancellable) {
            erpSessionMutex.withLock {
                if (isAppInForeground) return@withLock true
                if (generation != null && generation != releaseGeneration.get()) return@withLock true
                runCatching { erpClient.releaseServerSession() }.getOrDefault(false)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        secureStorage = SecureStorage(this)
        erpCookieJar = ErpCookieJar(secureStorage)
        erpClient = ErpClient(erpCookieJar)
        gmailOtpClient = GmailOtpClient(secureStorage)
        gmailAuthManager = GmailAuthManager(this, secureStorage, gmailOtpClient)
        matcherApiClient = MatcherApiClient()
        noticeNotifier = AndroidNoticeNotifier(this)
        backgroundPoller = ErpBackgroundPoller(
            storage = secureStorage,
            adapter = LiveErpSessionAdapter(erpClient, gmailAuthManager, gmailOtpClient),
            alertSink = noticeNotifier,
            sessionMutex = erpSessionMutex,
            canAutoLoginWithGmail = {
                val acct = secureStorage.loadGmailAccount()
                acct.enabled && acct.email.isNotBlank() &&
                    gmailAuthManager.isConfigured() &&
                    gmailAuthManager.hasAuthorizedSession()
            },
        )

        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityStarted(activity: Activity) {
                startedActivities.incrementAndGet()
            }
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) {
                startedActivities.updateAndGet { cur -> maxOf(0, cur - 1) }
            }
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })

        if (secureStorage.loadBackgroundSyncEnabled() && secureStorage.loadLoginProfile().hasUsableCredentials()) {
            ErpSyncScheduler.syncSchedule(this, true)
        }

        // Clean stale temporary attachment files from previous runs
        runCatching {
            File(cacheDir, "attachments").deleteRecursively()
        }
    }

    override fun onTerminate() {
        super.onTerminate()
        gmailAuthManager.dispose()
    }

    private companion object {
        const val SESSION_RELEASE_GRACE_MS = 400L
    }
}
