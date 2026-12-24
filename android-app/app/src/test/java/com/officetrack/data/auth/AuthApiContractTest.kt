package com.officetrack.data.auth

import com.officetrack.domain.model.LoginRequest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.HttpException

class AuthApiContractTest {
    private lateinit var server: MockWebServer
    private lateinit var sessionStore: FakeSessionStore
    private lateinit var clock: FakeClock

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        sessionStore = FakeSessionStore()
        clock = FakeClock(time = 1_700_000_000_000L)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun loginPostsTypedRequestAndReadsResponse() {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "access_token": "access",
                      "refresh_token": "refresh",
                      "access_expires_in": 900,
                      "refresh_expires_in": 2592000,
                      "profile": {
                        "id": "employee-1",
                        "name": "Demo Employee",
                        "email": "employee@example.test",
                        "role": "EMPLOYEE"
                      }
                    }
                    """.trimIndent(),
                ),
        )
        val components = AuthApiFactory.create(
            baseUrl = server.url("/api/v1/").toString(),
            sessionStore = sessionStore,
            clock = clock,
        )

        val response = kotlinx.coroutines.runBlocking {
            components.authApi.login(
                LoginRequest(
                    username = "employee",
                    password = "secret",
                    deviceId = "device-1",
                ),
            )
        }

        assertEquals("access", response.accessToken)
        assertEquals("Demo Employee", response.profile.name)
        val request = server.takeRequest()
        assertEquals("/api/v1/auth/login", request.path)
        val requestBody = request.body.readUtf8()
        assertTrue(requestBody.contains("\"username\":\"employee\""))
        assertTrue(requestBody.contains("\"device_id\":\"device-1\""))
    }

    @Test
    fun refreshOnUnauthorizedRetriesAuthenticatedRequest() {
        sessionStore.accessToken = "expired-access"
        sessionStore.refreshToken = "refresh"
        server.enqueue(
            MockResponse()
                .setResponseCode(401)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"detail":"expired"}"""),
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "access_token": "new-access",
                      "refresh_token": "new-refresh",
                      "access_expires_in": 900,
                      "refresh_expires_in": 2592000
                    }
                    """.trimIndent(),
                ),
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "id": "employee-1",
                      "name": "Demo Employee",
                      "email": "employee@example.test",
                      "role": "EMPLOYEE"
                    }
                    """.trimIndent(),
                ),
        )
        val components = AuthApiFactory.create(
            baseUrl = server.url("/api/v1/").toString(),
            sessionStore = sessionStore,
            clock = clock,
        )

        val profile = kotlinx.coroutines.runBlocking {
            components.authApi.me()
        }

        assertEquals("Demo Employee", profile.name)
        assertEquals("new-access", sessionStore.accessToken)
        assertEquals("/api/v1/auth/me", server.takeRequest().path)
        assertEquals("/api/v1/auth/refresh", server.takeRequest().path)
        assertEquals("/api/v1/auth/me", server.takeRequest().path)
    }

    @Test
    fun unauthorizedRefreshClearsCredentialsAndReturnsUnauthorizedResponse() {
        sessionStore.accessToken = "expired-access"
        sessionStore.refreshToken = "revoked-refresh"
        server.enqueue(
            MockResponse()
                .setResponseCode(401)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"detail":"expired"}"""),
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(401)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"detail":"invalid refresh token"}"""),
        )
        val components = AuthApiFactory.create(
            baseUrl = server.url("/api/v1/").toString(),
            sessionStore = sessionStore,
            clock = clock,
        )

        val failure = try {
            kotlinx.coroutines.runBlocking {
                components.authApi.me()
            }
            null
        } catch (exception: HttpException) {
            exception
        }

        assertEquals(401, requireNotNull(failure).code())
        assertNull(sessionStore.accessToken)
        assertNull(sessionStore.refreshToken)
        assertEquals("device-1", sessionStore.deviceId)
        assertEquals("/api/v1/auth/me", server.takeRequest().path)
        assertEquals("/api/v1/auth/refresh", server.takeRequest().path)
    }
}
