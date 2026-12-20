package com.coowatch.push.mobile.data

import android.app.Activity
import android.content.Context
import android.provider.Settings
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import com.coowatch.push.core.api.CoowatchApiClient
import com.coowatch.push.core.model.AuthSession
import com.coowatch.push.core.model.Entitlements
import com.coowatch.push.core.model.MeResponse
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Snapshot of the signed-in Coowatch member and their backend-authoritative entitlements.
 */
data class AuthState(
    val isAuthenticated: Boolean = false,
    val userId: String? = null,
    val displayName: String? = null,
    val tokenExpiresAt: String? = null,
    val entitlements: Entitlements = Entitlements(),
)

/**
 * Handles Google Sign-In via Android Credential Manager, DEBUG-only demo login,
 * member logout, and `GET /api/v1/mobile/me` entitlement refreshes.
 */
class AuthRepository(
    private val context: Context,
    private val apiClient: CoowatchApiClient,
    private val tokenStore: SecureTokenStore,
    private val googleWebClientId: String,
    private val enableDemoLogin: Boolean,
) {
    private val appContext = context.applicationContext
    private val credentialManager by lazy { CredentialManager.create(appContext) }

    private val _authState = MutableStateFlow(
        AuthState(
            isAuthenticated = !tokenStore.getToken().isNullOrBlank(),
            tokenExpiresAt = tokenStore.getExpiresAt(),
        ),
    )
    val authState: StateFlow<AuthState> = _authState.asStateFlow()

    /**
     * Launches Android Credential Manager to retrieve a Google ID token and exchanges it
     * with `POST /api/v1/mobile/auth/google`.
     */
    suspend fun signInWithGoogle(activity: Activity): Result<AuthSession> {
        if (googleWebClientId.isBlank()) {
            return Result.failure(
                IllegalStateException(
                    "Google Sign-In is not configured. Set COOWATCH_GOOGLE_WEB_CLIENT_ID.",
                ),
            )
        }
        val idToken = requestGoogleIdToken(activity).getOrElse { return Result.failure(it) }
        return exchangeGoogleIdToken(idToken)
    }

    /**
     * Exchanges a pre-fetched Google ID token with the Coowatch backend.
     */
    suspend fun exchangeGoogleIdToken(idToken: String): Result<AuthSession> {
        return runCatching {
            val session = apiClient.authWithGoogle(
                idToken = idToken.trim(),
                deviceId = deviceId(),
            )
            _authState.value = _authState.value.copy(
                isAuthenticated = true,
                userId = session.user.id,
                displayName = session.user.name,
                tokenExpiresAt = session.expiresAt,
            )
            session
        }
    }

    /**
     * Signs in with the backend's DEBUG demo endpoint (`POST /api/v1/mobile/auth/demo`).
     * Gated by BuildConfig flag on the client and `DEBUG && DEMO_LOGIN` on the server.
     */
    suspend fun signInDemo(): Result<AuthSession> {
        if (!enableDemoLogin) {
            return Result.failure(
                IllegalStateException("Demo login is disabled in this build."),
            )
        }
        return runCatching {
            val session = apiClient.authDemo(deviceId = deviceId())
            _authState.value = _authState.value.copy(
                isAuthenticated = true,
                userId = session.user.id,
                displayName = session.user.name,
                tokenExpiresAt = session.expiresAt,
            )
            session
        }
    }

    /**
     * Refreshes profile and entitlements from `GET /api/v1/mobile/me`.
     * On HTTP 401, clears local session so the UI returns to the sign-in screen.
     */
    suspend fun refreshMe(): Result<MeResponse> {
        if (tokenStore.getToken().isNullOrBlank()) {
            _authState.value = AuthState()
            return Result.failure(IllegalStateException("Not signed in."))
        }
        return runCatching {
            val me = apiClient.getMe()
            _authState.value = AuthState(
                isAuthenticated = true,
                userId = me.id,
                displayName = me.name,
                tokenExpiresAt = tokenStore.getExpiresAt(),
                entitlements = me.entitlements,
            )
            me
        }.onFailure { error ->
            if (error is com.coowatch.push.core.model.CoowatchApiException && error.isUnauthorized) {
                tokenStore.clear()
                _authState.value = AuthState()
            }
        }
    }

    /**
     * Updates cached entitlements directly (e.g., after backend billing verification).
     */
    fun updateEntitlements(entitlements: Entitlements) {
        _authState.value = _authState.value.copy(entitlements = entitlements)
    }

    /**
     * Decrements local remaining AI quota optimistically when a job is accepted,
     * until the next `/me` refresh reconciles with the backend.
     */
    fun decrementAiQuotaOptimistic() {
        val current = _authState.value.entitlements
        val q = current.aiPushQuota
        if (q.remaining <= 0) return
        _authState.value = _authState.value.copy(
            entitlements = current.copy(
                aiPushQuota = q.copy(
                    used = q.used + 1,
                    remaining = (q.remaining - 1).coerceAtLeast(0),
                ),
            ),
        )
    }

    /**
     * Revokes the current Bearer token on the backend and clears local credentials.
     */
    suspend fun logout(): Result<Unit> {
        return runCatching {
            try {
                apiClient.logout()
            } finally {
                tokenStore.clear()
                _authState.value = AuthState()
                runCatching {
                    credentialManager.clearCredentialState(ClearCredentialStateRequest())
                }
            }
        }
    }

    private suspend fun requestGoogleIdToken(activity: Activity): Result<String> {
        val googleIdOption = GetGoogleIdOption.Builder()
            .setServerClientId(googleWebClientId)
            .setFilterByAuthorizedAccounts(false)
            .setAutoSelectEnabled(false)
            .build()

        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()

        return try {
            val response = credentialManager.getCredential(
                context = activity,
                request = request,
            )
            val credential = response.credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
                Result.success(googleCred.idToken)
            } else {
                Result.failure(IllegalStateException("Unexpected credential type returned."))
            }
        } catch (cancel: GetCredentialCancellationException) {
            Result.failure(cancel)
        } catch (parseError: GoogleIdTokenParsingException) {
            Result.failure(IllegalStateException("Failed to parse Google ID token.", parseError))
        } catch (credError: GetCredentialException) {
            Result.failure(IllegalStateException(credError.message ?: "Google Sign-In failed.", credError))
        }
    }

    private fun deviceId(): String {
        return runCatching {
            Settings.Secure.getString(appContext.contentResolver, Settings.Secure.ANDROID_ID)
                .orEmpty()
                .take(128)
        }.getOrDefault("")
    }
}
