package `in`.ewrpkgp.cdc.data.erp

import `in`.ewrpkgp.cdc.data.security.SecureStorage
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import java.util.concurrent.ConcurrentHashMap

@Serializable
private data class PersistedCookie(
    val name: String,
    val value: String,
    val expiresAt: Long,
    val domain: String,
    val path: String,
    val secure: Boolean,
    val httpOnly: Boolean,
    val hostOnly: Boolean,
    val persistent: Boolean,
)

/**
 * Strictly host-scoped CookieJar for `erp.iitkgp.ac.in`.
 *
 * Loads lazily on the first network thread call so Application.onCreate() never stalls on
 * Android Keystore decryption, and only persists when cookie values actually change.
 */
class ErpCookieJar(
    private val secureStorage: SecureStorage? = null,
) : CookieJar {

    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Any()
    private val store = ConcurrentHashMap<String, Cookie>()

    @Volatile
    private var loadedFromDisk = false

    @Volatile
    private var lastPersistedSignature: String = ""

    private fun ensureLoaded() {
        if (loadedFromDisk) return
        synchronized(lock) {
            if (loadedFromDisk) return
            loadedFromDisk = true
            val raw = secureStorage?.loadSerializedCookies() ?: return
            val list = runCatching { json.decodeFromString<List<PersistedCookie>>(raw) }.getOrNull()
                ?: return
            val now = System.currentTimeMillis()
            for (pc in list) {
                if (pc.expiresAt <= now) continue
                val builder = Cookie.Builder()
                    .name(pc.name)
                    .value(pc.value)
                    .path(pc.path)
                    .expiresAt(pc.expiresAt)
                if (pc.hostOnly) builder.hostOnlyDomain(pc.domain) else builder.domain(pc.domain)
                if (pc.secure) builder.secure()
                if (pc.httpOnly) builder.httpOnly()
                val cookie = builder.build()
                if (isErpHost(cookie.domain)) {
                    store[keyOf(cookie)] = cookie
                }
            }
            lastPersistedSignature = computeSignature()
        }
    }

    private fun keyOf(cookie: Cookie): String =
        "${cookie.name}|${cookie.domain}|${cookie.path}"

    private fun isErpHost(host: String): Boolean =
        host.equals(ERP_HOST, ignoreCase = true) ||
            host.endsWith(".iitkgp.ac.in", ignoreCase = true)

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (!isErpHost(url.host) || cookies.isEmpty()) return
        ensureLoaded()
        val now = System.currentTimeMillis()
        synchronized(lock) {
            var changed = false
            for (cookie in cookies) {
                val key = keyOf(cookie)
                // Expired or empty Set-Cookie is a deletion. Drop every stored
                // cookie of that name so a logout cannot keep sending ssoToken.
                if (cookie.expiresAt <= now || cookie.value.isEmpty()) {
                    val stale = store.keys.filter { it.substringBefore('|') == cookie.name }
                    if (store.remove(key) != null || stale.isNotEmpty()) {
                        stale.forEach { store.remove(it) }
                        changed = true
                    }
                } else {
                    val prev = store[key]
                    if (prev == null || prev.value != cookie.value || prev.expiresAt != cookie.expiresAt) {
                        store[key] = cookie
                        changed = true
                    }
                }
            }
            if (changed) {
                persistToDiskLocked()
            }
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        if (!isErpHost(url.host)) return emptyList()
        ensureLoaded()
        val now = System.currentTimeMillis()
        val matched = mutableListOf<Cookie>()
        var pruned = false
        synchronized(lock) {
            val it = store.entries.iterator()
            while (it.hasNext()) {
                val entry = it.next()
                val cookie = entry.value
                if (cookie.expiresAt <= now) {
                    it.remove()
                    pruned = true
                    continue
                }
                if (cookie.matches(url)) {
                    matched.add(cookie)
                }
            }
            if (pruned) {
                persistToDiskLocked()
            }
        }
        return matched
    }

    fun hasAnyCookie(): Boolean {
        ensureLoaded()
        val now = System.currentTimeMillis()
        synchronized(lock) {
            return store.values.any { it.expiresAt > now }
        }
    }

    fun clearAll() {
        synchronized(lock) {
            loadedFromDisk = true
            store.clear()
            lastPersistedSignature = ""
            secureStorage?.clearSerializedCookies()
        }
    }

    private fun computeSignature(): String =
        store.entries
            .sortedBy { it.key }
            .joinToString(";") { "${it.key}=${it.value.value}" }

    private fun persistToDiskLocked() {
        val storage = secureStorage ?: return
        val sig = computeSignature()
        if (sig == lastPersistedSignature) return
        lastPersistedSignature = sig

        val now = System.currentTimeMillis()
        val eightHoursFromNow = now + 8L * 3600L * 1000L
        val snapshot = store.values.map { c ->
            val effectiveExpiry = if (c.persistent) c.expiresAt else minOf(c.expiresAt, eightHoursFromNow)
            PersistedCookie(
                name = c.name,
                value = c.value,
                expiresAt = effectiveExpiry,
                domain = c.domain,
                path = c.path,
                secure = c.secure,
                httpOnly = c.httpOnly,
                hostOnly = c.hostOnly,
                persistent = c.persistent,
            )
        }
        storage.saveSerializedCookies(json.encodeToString(snapshot))
    }

    companion object {
        const val ERP_HOST = "erp.iitkgp.ac.in"
    }
}
