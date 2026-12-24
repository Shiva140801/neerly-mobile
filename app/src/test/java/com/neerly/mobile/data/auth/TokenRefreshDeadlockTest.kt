package com.neerly.mobile.data.auth

import com.neerly.mobile.data.api.BigDecimalAdapter
import com.neerly.mobile.data.api.NeerlyApi
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path
import java.math.BigDecimal
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * A screen opens with several calls at once; the access token has expired, so every one
 * gets a 401 together. The refresh must not wait for a dispatcher slot those very calls hold
 * (OkHttp: 5 per host) — on a shop phone the whole app sat on spinners until it was killed.
 * Real OkHttp + Retrofit against a local server; no mocks on the HTTP path.
 */
class TokenRefreshDeadlockTest {

    private interface Screen { @GET("api/v1/thing/{n}") suspend fun thing(@Path("n") n: Int): Map<String, Any> }

    private val refreshes = AtomicInteger()
    private val pool = Executors.newFixedThreadPool(16)
    private val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))

    init {
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val sock = runCatching { server.accept() }.getOrNull() ?: break
                pool.execute { sock.use { answer(it) } }
            }
        }
    }

    /** One HTTP/1.1 exchange, then close. */
    private fun answer(sock: Socket) {
        val input = sock.getInputStream().bufferedReader()
        val path = input.readLine()?.split(' ')?.getOrNull(1) ?: return
        var auth: String? = null
        var length = 0
        while (true) {
            val line = input.readLine() ?: break
            if (line.isEmpty()) break
            val (k, v) = line.split(':', limit = 2).let { it[0].trim().lowercase() to it.getOrElse(1) { "" }.trim() }
            if (k == "authorization") auth = v
            if (k == "content-length") length = v.toInt()
        }
        repeat(length) { input.read() }
        val (code, body) = if (path.startsWith("/api/v1/auth/refresh")) {
            refreshes.incrementAndGet()
            200 to """{"accessToken":"new","refreshToken":"r2","accessExpiresAt":"2030-01-01T00:00:00Z","refreshExpiresAt":"2030-01-08T00:00:00Z"}"""
        } else {
            Thread.sleep(50) // all of them in flight at once
            if (auth == "Bearer new") 200 to """{"ok":true}""" else 401 to """{"error":{"code":"AUTH_TOKEN_EXPIRED"}}"""
        }
        val out = sock.getOutputStream()
        out.write(("HTTP/1.1 $code X\r\nContent-Type: application/json\r\nContent-Length: ${body.length}\r\n" +
            "Connection: close\r\n\r\n$body").toByteArray())
        out.flush()
    }

    @After fun stop() { server.close(); pool.shutdownNow() }

    @Test
    fun eightCallsExpireTogether_refreshOnce_andAllComeBack() {
        var access = "expired"
        val tokens: TokenStore = mockk(relaxed = true) {
            every { accessToken } answers { access }
            every { refreshToken } returns "r1"
            every { deviceId() } returns "dev"
            every { hasSession() } returns true
            every { activeRole } returns null
            every { updateAfterRefresh(any(), any(), any(), any(), any()) } answers { access = firstArg() }
        }
        val moshi = Moshi.Builder().add(BigDecimal::class.java, BigDecimalAdapter.nullSafe()).add(KotlinJsonAdapterFactory()).build()
        lateinit var retrofit: Retrofit
        val client = OkHttpClient.Builder()
            .addInterceptor { c -> c.proceed(c.request().newBuilder().header("Authorization", "Bearer ${tokens.accessToken}").build()) }
            .authenticator(TokenAuthenticator(tokens, { retrofit.create(NeerlyApi::class.java) }, moshi, SessionExpiry(tokens)))
            .build()
        retrofit = Retrofit.Builder().baseUrl("http://127.0.0.1:${server.localPort}/").client(client)
            .addConverterFactory(MoshiConverterFactory.create(moshi)).build()
        val screen = retrofit.create(Screen::class.java)

        val answers = runBlocking {
            withTimeout(10_000) { (1..8).map { n -> async { screen.thing(n) } }.awaitAll() }
        }
        assertEquals(8, answers.count { it["ok"] == true })
        assertEquals(1, refreshes.get())
        client.dispatcher.executorService.shutdown()
    }
}
