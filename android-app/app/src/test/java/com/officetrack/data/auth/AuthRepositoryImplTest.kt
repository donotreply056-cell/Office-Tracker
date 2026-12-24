package com.officetrack.data.auth

import com.officetrack.domain.model.DeviceRegistrationRequest
import com.officetrack.domain.model.DeviceRegistrationResponse
import com.officetrack.domain.model.DeviceRevocationRequest
import com.officetrack.domain.model.EmployeeProfile
import com.officetrack.domain.model.LoginRequest
import com.officetrack.domain.model.LoginResponse
import com.officetrack.domain.repository.TokenRefresher
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException

class AuthRepositoryImplTest {
    private val profile = EmployeeProfile(
        id = "employee-1",
        name = "Demo Employee",
        email = "employee@example.test",
        role = "EMPLOYEE",
    )

    @Test
    fun signInSavesSessionAndRegistersDevice() = runBlocking {
        val sessionStore = FakeSessionStore()
        val authApi = FakeAuthApi(
            loginResponse = LoginResponse(
                accessToken = "access",
                refreshToken = "refresh",
                accessExpiresInSeconds = 900,
                refreshExpiresInSeconds = 2_592_000,
                profile = profile,
            ),
        )
        val repository = repository(
            authApi = authApi,
            sessionStore = sessionStore,
        )

        val result = repository.signIn("employee", "secret")

        assertTrue(result.isSuccess)
        assertEquals("access", sessionStore.accessToken)
        assertEquals(profile, sessionStore.profile)
        assertEquals("device-1", authApi.registeredDeviceId)
        assertEquals(1_700_000_000_000L, sessionStore.serverAuthAt)
    }

    @Test
    fun signInReportsDeviceApprovalStateAfterRegistration() = runBlocking {
        val sessionStore = FakeSessionStore()
        val authApi = FakeAuthApi(
            loginResponse = LoginResponse(
                accessToken = "access",
                refreshToken = "refresh",
                accessExpiresInSeconds = 900,
                refreshExpiresInSeconds = 2_592_000,
                profile = profile,
            ),
            registrationStatus = "PENDING",
        )
        var registeredStatus: String? = null
        val repository = AuthRepositoryImpl(
            authApi = authApi,
            tokenRefresher = FakeTokenRefresher(),
            sessionStore = sessionStore,
            clock = FakeClock(time = 1_700_000_000_000L),
            appVersion = "0.1.0",
            onDeviceRegistered = { registeredProfile, status ->
                assertEquals(profile, registeredProfile)
                registeredStatus = status
            },
        )

        assertTrue(repository.signIn("employee", "secret").isSuccess)
        assertEquals("PENDING", registeredStatus)
    }

    @Test
    fun signInInvalidCredentialsClearsLocalSession() = runBlocking {
        val sessionStore = FakeSessionStore(
            accessToken = "old-access",
            refreshToken = "old-refresh",
        )
        val authApi = FakeAuthApi(
            loginException = HttpException(
                Response.error<LoginResponse>(
                    401,
                    """{"detail":"invalid"}""".toResponseBody(
                        "application/json".toMediaType(),
                    ),
                ),
            ),
        )
        val repository = repository(
            authApi = authApi,
            sessionStore = sessionStore,
        )

        val result = repository.signIn("employee", "bad")

        assertTrue(result.isFailure)
        assertEquals(2, sessionStore.clearCount)
        assertEquals(null, sessionStore.accessToken)
    }

    @Test
    fun restoreSessionAllowsOfflineGraceWhenServerIsUnavailable() =
        runBlocking {
            val sessionStore = FakeSessionStore(
                accessToken = "access",
                refreshToken = "refresh",
                offlineGraceValid = true,
            )
            val authApi = FakeAuthApi(meException = IOException("offline"))
            val repository = repository(
                authApi = authApi,
                sessionStore = sessionStore,
            )

            assertTrue(repository.restoreSession())
        }

    @Test
    fun restoreSessionRefreshesExpiredAccessToken() = runBlocking {
        val sessionStore = FakeSessionStore(
            accessToken = "expired",
            refreshToken = "refresh",
            accessExpired = true,
        )
        val tokenRefresher = FakeTokenRefresher()
        val repository = AuthRepositoryImpl(
            authApi = FakeAuthApi(),
            tokenRefresher = tokenRefresher,
            sessionStore = sessionStore,
            clock = FakeClock(time = 1_700_000_000_000L),
            appVersion = "0.1.0",
        )

        assertTrue(repository.restoreSession())
        assertEquals(1, tokenRefresher.refreshCount)
    }

    @Test
    fun restoreSessionAllowsOfflineGraceWhenRefreshIsUnavailable() =
        runBlocking {
            val sessionStore = FakeSessionStore(
                accessToken = "expired",
                refreshToken = "refresh",
                accessExpired = true,
            )
            val tokenRefresher = FakeTokenRefresher(
                exception = IOException("offline"),
            )
            val repository = AuthRepositoryImpl(
                authApi = FakeAuthApi(),
                tokenRefresher = tokenRefresher,
                sessionStore = sessionStore,
                clock = FakeClock(time = 1_700_000_000_000L),
                appVersion = "0.1.0",
            )

            assertTrue(repository.restoreSession())
            assertEquals(1, tokenRefresher.refreshCount)
        }

    @Test
    fun restoreSessionRejectsExpiredOfflineGrace() = runBlocking {
        val sessionStore = FakeSessionStore(
            accessToken = "access",
            refreshToken = "refresh",
            offlineGraceValid = false,
        )
        val repository = repository(
            authApi = FakeAuthApi(),
            sessionStore = sessionStore,
        )

        assertFalse(repository.restoreSession())
        assertEquals(1, sessionStore.clearCount)
    }

    @Test
    fun restoreSessionClearsRevokedDevice() = runBlocking {
        val sessionStore = FakeSessionStore(
            accessToken = "access",
            refreshToken = "refresh",
        )
        val authApi = FakeAuthApi(
            meException = HttpException(
                Response.error<EmployeeProfile>(
                    401,
                    """{"detail":"revoked"}""".toResponseBody(
                        "application/json".toMediaType(),
                    ),
                ),
            ),
        )
        val repository = repository(
            authApi = authApi,
            sessionStore = sessionStore,
        )

        assertFalse(repository.restoreSession())
        assertEquals(1, sessionStore.clearCount)
    }

    @Test
    fun logoutClearsLocalSession() = runBlocking {
        val sessionStore = FakeSessionStore(
            accessToken = "access",
            refreshToken = "refresh",
        )
        val repository = repository(
            authApi = FakeAuthApi(),
            sessionStore = sessionStore,
        )

        assertTrue(repository.logout().isSuccess)
        assertEquals(1, sessionStore.clearCount)
        assertEquals(null, sessionStore.accessToken)
    }

    @Test
    fun revokeDeviceClearsLocalSession() = runBlocking {
        val sessionStore = FakeSessionStore(
            accessToken = "access",
            refreshToken = "refresh",
        )
        val repository = repository(
            authApi = FakeAuthApi(),
            sessionStore = sessionStore,
        )

        assertTrue(repository.revokeDevice().isSuccess)
        assertEquals(1, sessionStore.clearCount)
        assertEquals(null, sessionStore.accessToken)
    }

    private fun repository(
        authApi: FakeAuthApi,
        sessionStore: FakeSessionStore,
    ): AuthRepositoryImpl {
        return AuthRepositoryImpl(
            authApi = authApi,
            tokenRefresher = FakeTokenRefresher(),
            sessionStore = sessionStore,
            clock = FakeClock(time = 1_700_000_000_000L),
            appVersion = "0.1.0",
        )
    }

    private class FakeTokenRefresher(
        private val exception: Throwable? = null,
    ) : TokenRefresher {
        var refreshCount: Int = 0

        override fun refresh(): String? {
            refreshCount++
            exception?.let { throw it }
            return "access"
        }
    }

    private class FakeAuthApi(
        private val loginResponse: LoginResponse? = null,
        private val loginException: Throwable? = null,
        private val meException: Throwable? = null,
        private val registrationStatus: String = "ACTIVE",
    ) : AuthApi {
        var registeredDeviceId: String? = null

        override suspend fun login(request: LoginRequest): LoginResponse {
            loginException?.let { throw it }
            return loginResponse ?: error("No login response")
        }

        override suspend fun logout(): Response<Unit> =
            Response.success(Unit)

        override suspend fun me(): EmployeeProfile {
            meException?.let { throw it }
            return EmployeeProfile(
                id = "employee-1",
                name = "Demo Employee",
                email = "employee@example.test",
                role = "EMPLOYEE",
            )
        }

        override suspend fun registerDevice(
            request: DeviceRegistrationRequest,
        ): DeviceRegistrationResponse {
            registeredDeviceId = request.deviceId
            return DeviceRegistrationResponse(
                deviceId = request.deviceId,
                status = registrationStatus,
            )
        }

        override suspend fun revokeDevice(
            request: DeviceRevocationRequest,
        ): Response<Unit> = Response.success(Unit)
    }
}
