package com.neerly.mobile.data.auth

import com.neerly.mobile.data.api.NeerlyApi
import com.neerly.mobile.data.dto.TokenPair
import com.squareup.moshi.Moshi
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class TokenAuthenticatorTest {

    private val api: NeerlyApi = mockk()
    private val tokens: TokenStore = mockk(relaxed = true)
    private var access = "old-access"
    private val expiry = SessionExpiry(tokens)
    private val auth = TokenAuthenticator(tokens, { api }, Moshi.Builder().build(), expiry)

    init {
        every { tokens.accessToken } answers { access }
        every { tokens.refreshToken } returns "refresh-1"
        every { tokens.deviceId() } returns "dev"
        every { tokens.hasSession() } returns true
        every { tokens.updateAfterRefresh(any(), any(), any(), any(), any()) } answers { access = firstArg() }
    }

    private fun <T> ok(body: T): retrofit2.Call<T> = mockk { every { execute() } returns retrofit2.Response.success(body) }

    private fun unauthorized(sentWith: String) = Response.Builder()
        .request(Request.Builder().url("http://x/api/v1/driver/shifts/state").header("Authorization", "Bearer $sentWith").build())
        .protocol(Protocol.HTTP_1_1).code(401).message("Unauthorized").build()

    @Test
    fun parallel401s_refreshOnce_andBothRetryWithTheNewToken() {
        every { api.refreshNow(any()) } answers {
            Thread.sleep(150)
            ok(TokenPair("new-access", "refresh-2", "2026-01-01T00:00:00Z", "2026-01-08T00:00:00Z"))
        }
        val pool = Executors.newFixedThreadPool(2)
        val start = CountDownLatch(1)
        val results = (1..2).map { pool.submit<Request?> { start.await(); auth.authenticate(null, unauthorized("old-access")) } }
        start.countDown()
        val retried = results.map { it.get(5, TimeUnit.SECONDS) }
        pool.shutdown()

        verify(exactly = 1) { api.refreshNow(any()) }
        retried.forEach { assertEquals("Bearer new-access", it?.header("Authorization")) }
        verify(exactly = 0) { tokens.clear() }
    }

    @Test
    fun refreshComesBackInAnotherRole_switchesBackAndRetriesAsDriver() {
        every { tokens.activeRole } returns "DRIVER"
        every { tokens.grantedRoles } returns listOf("CUSTOMER", "DRIVER")
        every { api.refreshNow(any()) } returns ok(TokenPair("cust-access", "refresh-2", "2026-01-01T00:00:00Z", "2026-01-08T00:00:00Z", activeRole = "CUSTOMER"))
        every { api.switchRoleNow(any()) } returns ok(com.neerly.mobile.data.dto.SwitchRoleResponse(
            accessToken = "driver-access", accessExpiresAt = "2026-01-01T00:15:00Z", activeRole = "DRIVER"))
        val retried = auth.authenticate(null, unauthorized("old-access"))
        assertEquals("Bearer driver-access", retried?.header("Authorization"))
        verify { api.switchRoleNow(match { it.newRole == "DRIVER" && it.refreshToken == "refresh-2" }) }
    }

    @Test
    fun refreshFails_clearsSessionAndGivesUp() {
        every { api.refreshNow(any()) } throws RuntimeException("401")
        assertNull(auth.authenticate(null, unauthorized("old-access")))
        verify { tokens.clear() }
        // …and the app is told, so it goes to sign-in with "Please sign in again".
        org.junit.Assert.assertTrue(expiry.expired.value)
        verify { tokens.sessionEndedNotice = true }
    }

    @Test
    fun refreshAnswers401_isAFailedRefresh_notACrash() {
        val call = mockk<retrofit2.Call<TokenPair>> {
            every { execute() } returns retrofit2.Response.error(401, "{}".toResponseBody(null))
        }
        every { api.refreshNow(any()) } returns call
        assertNull(auth.authenticate(null, unauthorized("old-access")))
        verify { tokens.clear() }
    }

    @Test
    fun signedOut_401_isNotASessionExpiry() {
        every { tokens.hasSession() } returns false
        assertNull(auth.authenticate(null, unauthorized("old-access")))
        org.junit.Assert.assertFalse(expiry.expired.value)
    }
}
