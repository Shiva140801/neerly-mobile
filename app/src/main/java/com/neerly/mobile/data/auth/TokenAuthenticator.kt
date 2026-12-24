package com.neerly.mobile.data.auth

import com.neerly.mobile.data.api.NeerlyApi
import com.neerly.mobile.data.dto.RefreshRequest
import com.squareup.moshi.Moshi
import dagger.Lazy
import okhttp3.Authenticator
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import javax.inject.Inject
import javax.inject.Singleton

/**
 * OkHttp Authenticator — rotates the refresh token when the server returns 401,
 * then retries the original request with the new access token.
 *
 * Guards:
 *   - Don't re-refresh if the *same* request has already been retried (response.priorResponse != null)
 *   - Refuse if refresh token is absent or refresh endpoint itself returned 401
 *     (caller should clear TokenStore + route to Welcome)
 *   - One refresh at a time. Refresh tokens are single-use: when several calls 401
 *     together, only the first may spend the token; the rest wait, see the access
 *     token has changed, and just retry with it. Before, each spent the same token,
 *     the losers failed and wiped the session ("Your session expired").
 *
 * Uses `Lazy<NeerlyApi>` because Retrofit needs the OkHttpClient, which needs
 * the Authenticator, which needs Retrofit — circular without laziness.
 */
@Singleton
class TokenAuthenticator @Inject constructor(
    private val tokens: TokenStore,
    private val apiLazy: Lazy<NeerlyApi>,
    private val moshi: Moshi,
    private val expiry: SessionExpiry
) : Authenticator {

    override fun authenticate(route: Route?, response: Response): Request? {
        // Already retried once — give up.
        if (response.priorResponse != null) return null

        // Refresh endpoint itself returning 401 means our refresh token is bad — bail.
        if (response.request.url.encodedPath.endsWith("/api/v1/auth/refresh")) return null
        // A call made while signed out (Welcome, OTP) isn't a lost session.
        if (!tokens.hasSession()) return null

        synchronized(this) {
            // Someone else refreshed while this call was in flight: use their token.
            val sent = response.request.header("Authorization")?.removePrefix("Bearer ")
            val current = tokens.accessToken
            if (!current.isNullOrBlank() && current != sent) {
                return response.request.newBuilder().header("Authorization", "Bearer $current").build()
            }
            return refreshAndRetry(response)
        }
    }

    private fun refreshAndRetry(response: Response): Request? {
        val refresh = tokens.refreshToken ?: return null
        if (refresh.isBlank()) return null

        val deviceId = tokens.deviceId()
        val wanted = tokens.activeRole
        val newAccess = runCatching {
            val pair = apiLazy.get().refreshNow(RefreshRequest(refreshToken = refresh, deviceId = deviceId)).bodyOrThrow()
            tokens.updateAfterRefresh(
                accessToken = pair.accessToken,
                refreshToken = pair.refreshToken,
                accessExpiresAt = pair.accessExpiresAt,
                refreshExpiresAt = pair.refreshExpiresAt,
                activeRole = pair.activeRole
            )
            // A session from before the server remembered switches comes back in the
            // sign-in role: switch straight back to the one on screen, or every driver /
            // shop call 403s ("Your session expired").
            if (wanted != null && pair.activeRole != null && pair.activeRole != wanted) {
                runCatching {
                    val sw = apiLazy.get().switchRoleNow(com.neerly.mobile.data.dto.SwitchRoleRequest(wanted, pair.refreshToken, deviceId)).bodyOrThrow()
                    tokens.updateAfterSwitch(sw.accessToken, sw.accessExpiresAt, sw.activeRole, sw.grantedRoles ?: tokens.grantedRoles)
                    sw.accessToken
                }.getOrDefault(pair.accessToken)
            } else pair.accessToken
        }.getOrNull() ?: run {
            // Refresh failed — the server has ended this session. Clear it and tell the UI,
            // so every role lands on sign-in instead of a screen of "Try again".
            tokens.clear()
            expiry.raise()
            return null
        }

        return response.request.newBuilder()
            .header("Authorization", "Bearer $newAccess")
            .build()
    }
}

/** Synchronous Retrofit call: the body, or an exception for an HTTP error / empty body. */
private fun <T> retrofit2.Call<T>.bodyOrThrow(): T {
    val r = execute()
    if (!r.isSuccessful) throw retrofit2.HttpException(r)
    return r.body() ?: throw IllegalStateException("empty body")
}
