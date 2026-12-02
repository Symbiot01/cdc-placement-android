package `in`.ewrpkgp.cdc.data.gmail

import android.content.Context
import android.content.Intent
import android.net.Uri
import `in`.ewrpkgp.cdc.BuildConfig
import `in`.ewrpkgp.cdc.data.model.GmailOtpAccount
import `in`.ewrpkgp.cdc.data.security.SecureStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import net.openid.appauth.AuthState
import net.openid.appauth.AuthorizationException
import net.openid.appauth.AuthorizationRequest
import net.openid.appauth.AuthorizationResponse
import net.openid.appauth.AuthorizationService
import net.openid.appauth.AuthorizationServiceConfiguration
import net.openid.appauth.ResponseTypeValues
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Native Android Google OAuth 2.0 PKCE manager using AppAuth + Custom Tabs.
 *
 * Security design:
 * - Zero client secret stored in the APK (uses PKCE `S256` code challenge).
 * - OAuth tokens + refresh_token are persisted ONLY inside Android Keystore-backed
 *   EncryptedSharedPreferences (`SecureStorage`).
 * - Scoped strictly to `https://www.googleapis.com/auth/gmail.readonly`.
 */
class GmailAuthManager(
    context: Context,
    private val secureStorage: SecureStorage,
    private val gmailOtpClient: GmailOtpClient,
) {
    private val appContext = context.applicationContext
    private val authService by lazy { AuthorizationService(appContext) }
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val serviceConfig = AuthorizationServiceConfiguration(
        Uri.parse(GOOGLE_AUTH_ENDPOINT),
        Uri.parse(GOOGLE_TOKEN_ENDPOINT),
    )

    fun activeClientId(): String {
        val custom = secureStorage.loadCustomGmailClientId()
        val candidate = custom.ifEmpty { BuildConfig.GMAIL_CLIENT_ID.trim() }
        return if (CLIENT_ID_RE.matches(candidate)) candidate else ""
    }

    fun isConfigured(): Boolean = activeClientId().isNotEmpty()

    fun hasAuthorizedSession(): Boolean {
        val stateJson = secureStorage.loadGmailAuthStateJson() ?: return false
        val authState = runCatching { AuthState.jsonDeserialize(stateJson) }.getOrNull() ?: return false
        return authState.isAuthorized
    }

    private fun redirectUriForClient(clientId: String): Uri {
        val scheme = if (clientId.endsWith(".apps.googleusercontent.com")) {
            "com.googleusercontent.apps." + clientId.removeSuffix(".apps.googleusercontent.com")
        } else {
            BuildConfig.GMAIL_REDIRECT_SCHEME
        }
        return Uri.parse("$scheme:/oauth2redirect")
    }

    fun buildAuthorizationIntent(loginHint: String? = null): Intent {
        val clientId = activeClientId()
        if (clientId.isEmpty()) {
            throw GmailAuthException(
                "Android Google OAuth Client ID is not configured in this build yet."
            )
        }
        val reqBuilder = AuthorizationRequest.Builder(
            serviceConfig,
            clientId,
            ResponseTypeValues.CODE,
            redirectUriForClient(clientId),
        ).setScope(GMAIL_SCOPE)
            .setPrompt("select_account consent")

        if (!loginHint.isNullOrBlank()) {
            reqBuilder.setLoginHint(loginHint.trim())
        }
        return authService.getAuthorizationRequestIntent(reqBuilder.build())
    }

    suspend fun handleAuthorizationResult(intentData: Intent?): GmailOtpAccount {
        if (intentData == null) {
            throw GmailAuthException("Google sign-in was cancelled.")
        }
        val resp = AuthorizationResponse.fromIntent(intentData)
        val ex = AuthorizationException.fromIntent(intentData)
        if (resp == null) {
            throw GmailAuthException(ex?.errorDescription ?: "Google sign-in did not complete.")
        }

        val authState = AuthState(resp, ex)
        val tokenResp = suspendCancellableCoroutine { cont ->
            authService.performTokenRequest(resp.createTokenExchangeRequest()) { tokenResponse, tokenEx ->
                if (tokenResponse != null) {
                    authState.update(tokenResponse, tokenEx)
                    cont.resume(tokenResponse)
                } else {
                    cont.resumeWithException(
                        GmailAuthException(tokenEx?.errorDescription ?: "Failed to exchange Google OAuth token.")
                    )
                }
            }
        }

        val accessToken = tokenResp.accessToken
            ?: throw GmailAuthException("Google did not return an access token.")
        val email = gmailOtpClient.fetchGmailAddress(accessToken)
        secureStorage.saveGmailAuthStateJson(authState.jsonSerializeString())
        return secureStorage.saveGmailAccount(GmailOtpAccount(enabled = true, email = email))
    }

    suspend fun obtainFreshAccessToken(): String {
        val stateJson = secureStorage.loadGmailAuthStateJson()
            ?: throw GmailAuthException("Gmail is not connected yet. Connect Gmail in Edit login.")
        val authState = runCatching { AuthState.jsonDeserialize(stateJson) }.getOrNull()
            ?: throw GmailAuthException("Saved Gmail sign-in could not be read. Reconnect Gmail in Edit login.")

        if (!authState.isAuthorized) {
            throw GmailAuthException("Gmail authorization expired. Reconnect Gmail in Edit login.")
        }

        val freshToken = suspendCancellableCoroutine { cont ->
            authState.performActionWithFreshTokens(authService) { accessToken, _, ex ->
                if (accessToken != null) {
                    secureStorage.saveGmailAuthStateJson(authState.jsonSerializeString())
                    cont.resume(accessToken)
                } else {
                    cont.resumeWithException(
                        GmailAuthException(
                            ex?.errorDescription ?: "Gmail needs re-approval. Open Edit login and reconnect Gmail."
                        )
                    )
                }
            }
        }
        return freshToken
    }

    suspend fun disconnect(): GmailOtpAccount {
        val stateJson = secureStorage.loadGmailAuthStateJson()
        val authState = stateJson?.let { runCatching { AuthState.jsonDeserialize(it) }.getOrNull() }
        val tokenToRevoke = authState?.refreshToken ?: authState?.accessToken

        secureStorage.saveGmailAuthStateJson(null)
        val cleared = secureStorage.saveGmailAccount(GmailOtpAccount(enabled = false, email = ""))

        if (!tokenToRevoke.isNullOrBlank()) {
            withContext(Dispatchers.IO) {
                runCatching {
                    val req = Request.Builder()
                        .url("https://oauth2.googleapis.com/revoke")
                        .post(FormBody.Builder().add("token", tokenToRevoke).build())
                        .build()
                    httpClient.newCall(req).execute().close()
                }
            }
        }
        return cleared
    }

    fun dispose() {
        runCatching { authService.dispose() }
    }

    companion object {
        private const val GOOGLE_AUTH_ENDPOINT = "https://accounts.google.com/o/oauth2/v2/auth"
        private const val GOOGLE_TOKEN_ENDPOINT = "https://oauth2.googleapis.com/token"
        private const val GMAIL_SCOPE = "https://www.googleapis.com/auth/gmail.readonly"
        private val CLIENT_ID_RE = Regex("""^[0-9]{6,}-[a-z0-9-]+\.apps\.googleusercontent\.com$""", RegexOption.IGNORE_CASE)
    }
}
