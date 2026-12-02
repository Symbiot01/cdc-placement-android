package `in`.ewrpkgp.cdc.data.security

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import `in`.ewrpkgp.cdc.data.model.GmailOtpAccount
import `in`.ewrpkgp.cdc.data.model.LocalAiCacheState
import `in`.ewrpkgp.cdc.data.model.LoginProfile
import `in`.ewrpkgp.cdc.data.model.SecuritySlot
import `in`.ewrpkgp.cdc.data.poller.PollerStateStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Hardware-backed Android Keystore storage for ERP credentials, Gmail OAuth state,
 * ERP session cookies, AI session tokens, and background-poller alert ledgers.
 *
 * Uses a dedicated single-thread IO writer with `commit()` instead of `apply()` so
 * Android's `QueuedWork.waitToFinish()` never blocks the Main thread.
 */
class SecureStorage(context: Context) : PollerStateStore {

    private val appContext = context.applicationContext
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val ioExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "cdc-storage-io").apply { isDaemon = true }
    }
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val masterKey: MasterKey by lazy {
        MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
    }

    private val securePrefs: SharedPreferences by lazy {
        EncryptedSharedPreferences.create(
            appContext,
            SECURE_PREFS_FILE,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    private val cookiePrefs: SharedPreferences by lazy {
        EncryptedSharedPreferences.create(
            appContext,
            COOKIE_PREFS_FILE,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    private val appPrefs: SharedPreferences by lazy {
        appContext.getSharedPreferences(APP_PREFS_FILE, Context.MODE_PRIVATE)
    }

    @Volatile
    private var memoryProfile: LoginProfile? = null

    private fun writeAsync(prefsProvider: () -> SharedPreferences, block: SharedPreferences.Editor.() -> Unit) {
        ioExecutor.execute {
            runCatching {
                prefsProvider().edit().apply(block).commit()
            }
        }
    }

    fun loadRememberSecrets(): Boolean =
        appPrefs.getBoolean(KEY_REMEMBER_SECRETS, true)

    override fun loadLoginProfile(): LoginProfile {
        memoryProfile?.let { return it }

        val nonSecretJson = appPrefs.getString(KEY_PUBLIC_PROFILE, null)
        val publicProfile = nonSecretJson?.let {
            runCatching { json.decodeFromString<LoginProfile>(it) }.getOrNull()
        }

        val encryptedJson = securePrefs.getString(KEY_SECURE_PROFILE, null)
        val secretProfile = encryptedJson?.let {
            runCatching { json.decodeFromString<LoginProfile>(it) }.getOrNull()
        }

        if (secretProfile != null && loadRememberSecrets()) {
            return normalizeProfile(secretProfile)
        }
        if (publicProfile != null) {
            return normalizeProfile(publicProfile.copy(password = "", slots = publicProfile.slots.map {
                it.copy(answer = "")
            }))
        }
        return LoginProfile()
    }

    fun saveLoginProfile(profile: LoginProfile, rememberSecrets: Boolean): LoginProfile {
        val clean = normalizeProfile(profile)
        memoryProfile = clean

        val publicOnly = clean.copy(
            password = "",
            slots = clean.slots.map { it.copy(answer = "") },
        )
        val publicJson = json.encodeToString(publicOnly)
        val fullJson = if (rememberSecrets) json.encodeToString(clean) else null

        writeAsync({ appPrefs }) {
            putBoolean(KEY_REMEMBER_SECRETS, rememberSecrets)
            putString(KEY_PUBLIC_PROFILE, publicJson)
        }
        writeAsync({ securePrefs }) {
            if (fullJson != null) putString(KEY_SECURE_PROFILE, fullJson)
            else remove(KEY_SECURE_PROFILE)
        }
        return clean
    }

    fun clearAllLoginSecrets() {
        memoryProfile = null
        writeAsync({ securePrefs }) { remove(KEY_SECURE_PROFILE) }
        writeAsync({ appPrefs }) {
            remove(KEY_PUBLIC_PROFILE)
            remove(KEY_REMEMBER_SECRETS)
        }
    }

    private fun normalizeProfile(profile: LoginProfile): LoginProfile {
        val cleaned = profile.slots.map { slot ->
            SecuritySlot(
                question = slot.question.replace(MULTI_WS_RE, " ").trim(),
                answer = slot.answer.trim(),
                use = slot.use,
            )
        }.toMutableList()
        while (cleaned.size < 3) cleaned.add(SecuritySlot())
        return LoginProfile(
            rollno = profile.rollno.trim().uppercase(Locale.US),
            password = profile.password,
            slots = cleaned.take(3),
        )
    }

    // ---- Gmail OAuth State (Encrypted) ----

    fun loadGmailAccount(): GmailOtpAccount {
        val raw = appPrefs.getString(KEY_GMAIL_ACCOUNT, null) ?: return GmailOtpAccount()
        return runCatching { json.decodeFromString<GmailOtpAccount>(raw) }
            .getOrDefault(GmailOtpAccount())
    }

    fun saveGmailAccount(account: GmailOtpAccount): GmailOtpAccount {
        val cleanEmail = account.email.trim().lowercase(Locale.US)
        val valid = EMAIL_RE.matches(cleanEmail)
        val clean = GmailOtpAccount(
            enabled = account.enabled,
            email = if (valid) cleanEmail else "",
        )
        val encoded = json.encodeToString(clean)
        writeAsync({ appPrefs }) { putString(KEY_GMAIL_ACCOUNT, encoded) }
        return clean
    }

    fun loadGmailAuthStateJson(): String? = securePrefs.getString(KEY_GMAIL_AUTH_STATE, null)

    fun saveGmailAuthStateJson(authStateJson: String?) {
        writeAsync({ securePrefs }) {
            if (authStateJson.isNullOrBlank()) remove(KEY_GMAIL_AUTH_STATE)
            else putString(KEY_GMAIL_AUTH_STATE, authStateJson)
        }
    }

    fun loadCustomGmailClientId(): String =
        appPrefs.getString(KEY_CUSTOM_GMAIL_CLIENT_ID, "")?.trim().orEmpty()

    fun saveCustomGmailClientId(clientId: String) {
        val clean = clientId.trim()
        writeAsync({ appPrefs }) { putString(KEY_CUSTOM_GMAIL_CLIENT_ID, clean) }
    }

    fun loadConsumedOtpMessageIds(): Set<String> =
        appPrefs.getStringSet(KEY_CONSUMED_OTP_IDS, emptySet())?.toSet() ?: emptySet()

    fun markOtpMessageConsumed(id: String) {
        if (!MESSAGE_ID_RE.matches(id)) return
        val next = loadConsumedOtpMessageIds().toMutableList()
        next.remove(id)
        next.add(id)
        val trimmed = next.takeLast(25).toSet()
        writeAsync({ appPrefs }) { putStringSet(KEY_CONSUMED_OTP_IDS, trimmed) }
    }

    // ---- ERP Encrypted Cookie Jar Persistence ----

    fun loadSerializedCookies(): String? = cookiePrefs.getString(KEY_COOKIES_JSON, null)

    fun saveSerializedCookies(cookiesJson: String) {
        writeAsync({ cookiePrefs }) { putString(KEY_COOKIES_JSON, cookiesJson) }
    }

    fun clearSerializedCookies() {
        writeAsync({ cookiePrefs }) { remove(KEY_COOKIES_JSON) }
    }

    // ---- Background Notice Poller & Alert Ledger ----

    private val ledgerLock = Any()
    private var notifiedLedgerCache: MutableMap<String, Long>? = null

    @Volatile
    private var readNoticeIdsCache: Set<String>? = null

    override fun loadBackgroundSyncEnabled(): Boolean =
        appPrefs.getBoolean(KEY_BG_SYNC_ENABLED, true)

    fun saveBackgroundSyncEnabled(enabled: Boolean) {
        writeAsync({ appPrefs }) { putBoolean(KEY_BG_SYNC_ENABLED, enabled) }
    }

    private fun loadOrMigrateLedgerLocked(): MutableMap<String, Long> {
        notifiedLedgerCache?.let { return it }
        val rawLedger = appPrefs.getString(KEY_NOTIFIED_LEDGER_JSON, null)
        if (rawLedger != null) {
            val decoded = NoticeLedgerLogic.decodeLedger(
                rawJson = rawLedger,
                legacyIds = appPrefs.getStringSet(KEY_NOTIFIED_NOTICE_IDS, null)?.toSet(),
                json = json,
            )
            notifiedLedgerCache = decoded
            return decoded
        }

        val legacyIds = appPrefs.getStringSet(KEY_NOTIFIED_NOTICE_IDS, null)?.toSet()
        val migrated = NoticeLedgerLogic.decodeLedger(
            rawJson = null,
            legacyIds = legacyIds,
            json = json,
        )
        notifiedLedgerCache = migrated
        if (migrated.isNotEmpty()) {
            val encoded = NoticeLedgerLogic.encodeLedger(migrated, json)
            appPrefs.edit()
                .putString(KEY_NOTIFIED_LEDGER_JSON, encoded)
                .commit()
        }
        return migrated
    }

    override fun isNoticePollerSeeded(): Boolean = synchronized(ledgerLock) {
        appPrefs.getBoolean(KEY_POLLER_SEEDED, false)
    }

    override fun loadNotifiedNoticeIds(): Set<String> = synchronized(ledgerLock) {
        loadOrMigrateLedgerLocked().keys.toSet()
    }

    override fun markNoticesNotified(ids: Collection<String>, markSeeded: Boolean) {
        if (ids.isEmpty() && !markSeeded) return
        claimUnnotifiedNoticeKeys(
            keys = ids,
            nowMs = System.currentTimeMillis(),
            markSeeded = markSeeded,
        )
    }

    override fun claimUnnotifiedNoticeKeys(
        keys: Collection<String>,
        nowMs: Long,
        markSeeded: Boolean,
    ): Set<String> = synchronized(ledgerLock) {
        val current = loadOrMigrateLedgerLocked()
        val readIds = loadReadNoticeIds()
        val result = NoticeLedgerLogic.applyClaim(
            currentLedger = current,
            readNoticeIds = readIds,
            candidateKeys = keys,
            nowMs = nowMs,
        )
        notifiedLedgerCache = result.updatedLedger
        val alreadySeeded = appPrefs.getBoolean(KEY_POLLER_SEEDED, false)
        if (result.mutated || (markSeeded && !alreadySeeded)) {
            val encoded = NoticeLedgerLogic.encodeLedger(result.updatedLedger, json)
            appPrefs.edit()
                .putString(KEY_NOTIFIED_LEDGER_JSON, encoded)
                .apply { if (markSeeded) putBoolean(KEY_POLLER_SEEDED, true) }
                .commit()
        }
        result.newlyClaimed
    }

    fun resetNotifiedNoticesLedger() {
        synchronized(ledgerLock) {
            notifiedLedgerCache = null
            appPrefs.edit()
                .remove(KEY_NOTIFIED_LEDGER_JSON)
                .remove(KEY_NOTIFIED_NOTICE_IDS)
                .remove(KEY_POLLER_SEEDED)
                .remove(KEY_LAST_AUTH_ALERT_MS)
                .commit()
        }
    }

    fun loadLastPollEpochMs(): Long = appPrefs.getLong(KEY_LAST_POLL_EPOCH_MS, 0L)

    fun loadLastPollSummary(): String = appPrefs.getString(KEY_LAST_POLL_SUMMARY, "").orEmpty()

    override fun saveLastPollStatus(epochMs: Long, summary: String) {
        appPrefs.edit()
            .putLong(KEY_LAST_POLL_EPOCH_MS, epochMs)
            .putString(KEY_LAST_POLL_SUMMARY, summary.take(180))
            .commit()
    }

    override fun loadLastAuthAlertEpochMs(): Long = appPrefs.getLong(KEY_LAST_AUTH_ALERT_MS, 0L)

    override fun saveLastAuthAlertEpochMs(epochMs: Long) {
        writeAsync({ appPrefs }) { putLong(KEY_LAST_AUTH_ALERT_MS, epochMs) }
    }

    // ---- Non-sensitive App Preferences & AI Cache ----

    fun loadReadNoticeIds(): Set<String> {
        readNoticeIdsCache?.let { return it }
        val loaded = appPrefs.getStringSet(KEY_READ_NOTICES, emptySet())?.toSet() ?: emptySet()
        readNoticeIdsCache = loaded
        return loaded
    }

    fun saveReadNoticeIds(ids: Set<String>) {
        val copy = ids.toSet()
        readNoticeIdsCache = copy
        writeAsync({ appPrefs }) { putStringSet(KEY_READ_NOTICES, copy) }
    }

    fun loadAppliedCvMap(): Map<String, Int> {
        val raw = appPrefs.getString(KEY_APPLIED_CV_MAP, null) ?: return emptyMap()
        return runCatching { json.decodeFromString<Map<String, Int>>(raw) }.getOrDefault(emptyMap())
    }

    fun saveAppliedCvMap(map: Map<String, Int>) {
        val copy = map.toMap()
        ioScope.launch {
            val encoded = json.encodeToString(copy)
            writeAsync({ appPrefs }) { putString(KEY_APPLIED_CV_MAP, encoded) }
        }
    }

    fun loadSwitchedFromMap(): Map<String, Int> {
        val raw = appPrefs.getString(KEY_SWITCHED_FROM_MAP, null) ?: return emptyMap()
        val parsed = runCatching { json.decodeFromString<Map<String, Int>>(raw) }.getOrDefault(emptyMap())
        return NoticeLedgerLogic.sanitizeSwitchedFromMap(parsed)
    }

    fun saveSwitchedFromMap(map: Map<String, Int>) {
        val clean = NoticeLedgerLogic.sanitizeSwitchedFromMap(map)
        ioScope.launch {
            val encoded = json.encodeToString(clean)
            writeAsync({ appPrefs }) { putString(KEY_SWITCHED_FROM_MAP, encoded) }
        }
    }

    fun isNotifBannerDismissed(): Boolean =
        appPrefs.getBoolean(KEY_NOTIF_BANNER_DISMISSED, false)

    fun setNotifBannerDismissed(dismissed: Boolean) {
        writeAsync({ appPrefs }) { putBoolean(KEY_NOTIF_BANNER_DISMISSED, dismissed) }
    }

    fun loadServerDataConsent(): Boolean? {
        return when (appPrefs.getString(KEY_SERVER_CONSENT, null)) {
            "granted" -> true
            "denied" -> false
            else -> null
        }
    }

    fun saveServerDataConsent(granted: Boolean) {
        writeAsync({ appPrefs }) {
            putString(KEY_SERVER_CONSENT, if (granted) "granted" else "denied")
        }
    }

    fun loadAiCache(): LocalAiCacheState {
        val raw = appPrefs.getString(KEY_AI_CACHE, null) ?: return LocalAiCacheState()
        val parsed = runCatching { json.decodeFromString<LocalAiCacheState>(raw) }
            .getOrDefault(LocalAiCacheState())
        val token = securePrefs.getString(KEY_AI_SESSION_TOKEN, null)
        return parsed.copy(sessionToken = token ?: parsed.sessionToken)
    }

    fun saveAiCache(state: LocalAiCacheState) {
        val token = state.sessionToken
        val withoutSecretToken = state.copy(sessionToken = null)
        ioScope.launch {
            if (!token.isNullOrBlank()) {
                writeAsync({ securePrefs }) { putString(KEY_AI_SESSION_TOKEN, token) }
            }
            val encoded = json.encodeToString(withoutSecretToken)
            writeAsync({ appPrefs }) { putString(KEY_AI_CACHE, encoded) }
        }
    }

    companion object {
        private const val SECURE_PREFS_FILE = "cdc_secure_prefs"
        private const val COOKIE_PREFS_FILE = "cdc_erp_cookies_secure"
        private const val APP_PREFS_FILE = "cdc_app_prefs"

        private const val KEY_REMEMBER_SECRETS = "remember_secrets"
        private const val KEY_PUBLIC_PROFILE = "public_profile_v1"
        private const val KEY_SECURE_PROFILE = "secure_profile_v1"
        private const val KEY_GMAIL_ACCOUNT = "gmail_account_v1"
        private const val KEY_GMAIL_AUTH_STATE = "gmail_auth_state_v1"
        private const val KEY_CUSTOM_GMAIL_CLIENT_ID = "custom_gmail_client_id_v1"
        private const val KEY_CONSUMED_OTP_IDS = "consumed_otp_ids_v1"
        private const val KEY_COOKIES_JSON = "erp_cookies_v1"
        private const val KEY_BG_SYNC_ENABLED = "bg_sync_enabled_v1"
        private const val KEY_POLLER_SEEDED = "notice_poller_seeded_v1"
        private const val KEY_NOTIFIED_NOTICE_IDS = "notified_notice_ids_v1"
        private const val KEY_NOTIFIED_LEDGER_JSON = "notified_notice_ledger_v2"
        private const val KEY_LAST_POLL_EPOCH_MS = "last_poll_epoch_ms_v1"
        private const val KEY_LAST_POLL_SUMMARY = "last_poll_summary_v1"
        private const val KEY_LAST_AUTH_ALERT_MS = "last_auth_alert_ms_v1"
        private const val KEY_READ_NOTICES = "read_notice_ids_v1"
        private const val KEY_APPLIED_CV_MAP = "applied_cv_map_v1"
        private const val KEY_SWITCHED_FROM_MAP = "switched_from_cv_map_v1"
        private const val KEY_NOTIF_BANNER_DISMISSED = "notif_banner_dismissed_v1"
        private const val KEY_SERVER_CONSENT = "server_data_consent_v1"
        private const val KEY_AI_CACHE = "ai_cache_v1"
        private const val KEY_AI_SESSION_TOKEN = "ai_session_token_v1"

        private val EMAIL_RE = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")
        private val MESSAGE_ID_RE = Regex("^[A-Za-z0-9]{1,64}$")
        private val MULTI_WS_RE = Regex("\\s+")
    }
}

/**
 * Pure, JVM-testable notification ledger logic:
 * - Deterministic timestamp-descending eviction capped at [MAX_LEDGER_ENTRIES] (oldest evicted first)
 * - One-time migration from legacy unordered `StringSet` with baseline timestamp [LEGACY_MIGRATION_TIMESTAMP_MS]
 * - Read-notice suppression so already-read notices are recorded without re-alerting
 * - Strict sanitization for CV switch tracking maps
 */
object NoticeLedgerLogic {
    const val MAX_LEDGER_ENTRIES = 1_000
    const val LEGACY_MIGRATION_TIMESTAMP_MS = 1L
    const val MAX_SWITCHED_KEY_LEN = 100

    private val defaultJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    data class LedgerClaimResult(
        val newlyClaimed: Set<String>,
        val updatedLedger: LinkedHashMap<String, Long>,
        val mutated: Boolean,
    )

    fun decodeLedger(
        rawJson: String?,
        legacyIds: Set<String>? = null,
        maxEntries: Int = MAX_LEDGER_ENTRIES,
        json: Json = defaultJson,
    ): LinkedHashMap<String, Long> {
        if (!rawJson.isNullOrBlank()) {
            val decoded = runCatching { json.decodeFromString<Map<String, Long>>(rawJson) }.getOrNull()
            if (decoded != null) {
                val clean = LinkedHashMap<String, Long>(decoded.size)
                for ((k, ts) in decoded) {
                    val trimmed = k.trim()
                    if (trimmed.isNotEmpty()) {
                        val existing = clean[trimmed]
                        clean[trimmed] = if (existing != null) maxOf(existing, ts) else ts
                    }
                }
                return pruneLedger(clean, maxEntries)
            }
        }
        if (!legacyIds.isNullOrEmpty()) {
            val migrated = LinkedHashMap<String, Long>(legacyIds.size)
            for (rawId in legacyIds) {
                val trimmed = rawId.trim()
                if (trimmed.isNotEmpty()) {
                    migrated[trimmed] = LEGACY_MIGRATION_TIMESTAMP_MS
                }
            }
            return pruneLedger(migrated, maxEntries)
        }
        return linkedMapOf()
    }

    fun encodeLedger(
        ledger: Map<String, Long>,
        json: Json = defaultJson,
    ): String = json.encodeToString(ledger)

    fun pruneLedger(
        ledger: Map<String, Long>,
        maxEntries: Int = MAX_LEDGER_ENTRIES,
    ): LinkedHashMap<String, Long> {
        if (maxEntries <= 0 || ledger.isEmpty()) return linkedMapOf()
        if (ledger.size <= maxEntries) {
            return LinkedHashMap(ledger)
        }
        val sorted = ledger.entries.sortedWith(
            compareByDescending<Map.Entry<String, Long>> { it.value }
                .thenBy { it.key }
        )
        val out = LinkedHashMap<String, Long>(maxEntries)
        for (i in 0 until minOf(maxEntries, sorted.size)) {
            val entry = sorted[i]
            out[entry.key] = entry.value
        }
        return out
    }

    fun applyClaim(
        currentLedger: Map<String, Long>,
        readNoticeIds: Set<String>,
        candidateKeys: Collection<String>,
        nowMs: Long,
        maxEntries: Int = MAX_LEDGER_ENTRIES,
    ): LedgerClaimResult {
        val cleanReadIds = readNoticeIds.mapNotNull { it.trim().takeIf(String::isNotEmpty) }.toSet()
        val cleanKeys = candidateKeys.mapNotNull { it.trim().takeIf(String::isNotEmpty) }.distinct()

        val working = LinkedHashMap<String, Long>(currentLedger.size + cleanKeys.size)
        for ((k, ts) in currentLedger) {
            val trimmed = k.trim()
            if (trimmed.isNotEmpty()) {
                val prev = working[trimmed]
                working[trimmed] = if (prev != null) maxOf(prev, ts) else ts
            }
        }

        val newlyClaimed = LinkedHashSet<String>()
        var mutated = working.size != currentLedger.size

        for (key in cleanKeys) {
            val existingTs = working[key]
            if (existingTs == null) {
                if (key !in cleanReadIds) {
                    newlyClaimed.add(key)
                }
                working[key] = nowMs
                mutated = true
            } else if (nowMs > existingTs) {
                working[key] = nowMs
                mutated = true
            }
        }

        val pruned = pruneLedger(working, maxEntries)
        if (pruned.size != working.size) {
            mutated = true
        }
        return LedgerClaimResult(
            newlyClaimed = newlyClaimed,
            updatedLedger = pruned,
            mutated = mutated,
        )
    }

    fun sanitizeSwitchedFromMap(raw: Map<String, Int>): Map<String, Int> {
        val clean = LinkedHashMap<String, Int>()
        for ((k, v) in raw) {
            val key = k.trim()
            if (key.isNotEmpty() && key.length <= MAX_SWITCHED_KEY_LEN && v in 1..3) {
                clean[key] = v
            }
        }
        return clean
    }
}

/**
 * Thread-safe, JVM-testable atomic ledger backed by [NoticeLedgerLogic].
 */
class AtomicNoticeLedger(
    private val maxEntries: Int = NoticeLedgerLogic.MAX_LEDGER_ENTRIES,
    private val readNoticeIdsProvider: () -> Set<String> = { emptySet() },
    initialLedger: Map<String, Long> = emptyMap(),
    initialSeeded: Boolean = false,
) {
    private val lock = Any()
    private var ledger: LinkedHashMap<String, Long> = NoticeLedgerLogic.pruneLedger(initialLedger, maxEntries)
    private var seeded: Boolean = initialSeeded

    fun isSeeded(): Boolean = synchronized(lock) { seeded }

    fun snapshot(): Map<String, Long> = synchronized(lock) { LinkedHashMap(ledger) }

    fun keys(): Set<String> = synchronized(lock) { ledger.keys.toSet() }

    fun claimUnnotifiedNoticeKeys(
        keys: Collection<String>,
        nowMs: Long = System.currentTimeMillis(),
        markSeeded: Boolean = true,
    ): Set<String> = synchronized(lock) {
        val result = NoticeLedgerLogic.applyClaim(
            currentLedger = ledger,
            readNoticeIds = readNoticeIdsProvider(),
            candidateKeys = keys,
            nowMs = nowMs,
            maxEntries = maxEntries,
        )
        ledger = result.updatedLedger
        if (markSeeded) seeded = true
        result.newlyClaimed
    }

    fun reset() = synchronized(lock) {
        ledger = linkedMapOf()
        seeded = false
    }
}
