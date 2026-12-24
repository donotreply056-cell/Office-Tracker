package com.officetrack.data.auth

import com.officetrack.domain.model.DeviceRegistrationRequest
import com.officetrack.domain.model.EmployeeProfile
import com.officetrack.domain.model.DeviceRevocationRequest
import com.officetrack.domain.model.LoginRequest
import com.officetrack.domain.model.StoredAuthTokens
import com.officetrack.domain.repository.AuthException
import com.officetrack.domain.repository.AuthHttpException
import com.officetrack.domain.repository.Clock
import com.officetrack.domain.repository.LoginRepository
import com.officetrack.domain.repository.SessionStore
import com.officetrack.domain.repository.TokenRefresher
import kotlinx.serialization.SerializationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import java.io.IOException

class AuthRepositoryImpl(
    private val authApi: AuthApi,
    private val tokenRefresher: TokenRefresher,
    private val sessionStore: SessionStore,
    private val clock: Clock,
    private val appVersion: String,
    private val onDeviceRegistered: suspend (EmployeeProfile, String) -> Unit = { _, _ -> },
) : LoginRepository {
    override suspend fun signIn(
        username: String,
        password: String,
    ): Result<Unit> {
        if (username.isBlank() || password.isBlank()) {
            return Result.failure(
                AuthException("Enter both username and password"),
            )
        }

        try {
            sessionStore.clear()
            val response = authApi.login(
                LoginRequest(
                    username = username,
                    password = password,
                    deviceId = sessionStore.getDeviceId(),
                ),
            )
            val now = clock.now()
            sessionStore.saveTokens(
                StoredAuthTokens(
                    accessToken = response.accessToken,
                    refreshToken = response.refreshToken,
                    accessExpiresAt = now +
                        response.accessExpiresInSeconds * 1000L,
                    refreshExpiresAt = now +
                        response.refreshExpiresInSeconds * 1000L,
                ),
            )
            sessionStore.saveProfile(response.profile)
            sessionStore.saveServerAuthAt(now)
            val registration = authApi.registerDevice(
                DeviceRegistrationRequest(
                    deviceId = sessionStore.getDeviceId(),
                    appVersion = appVersion,
                ),
            )
            onDeviceRegistered(response.profile, registration.status)
            return Result.success(Unit)
        } catch (exception: IOException) {
            clearAfterFailure()
            return Result.failure(
                AuthException("Unable to reach OfficeTrack server", exception),
            )
        } catch (exception: HttpException) {
            clearAfterFailure()
            return Result.failure(
                AuthHttpException(
                    statusCode = exception.code(),
                    message = "Sign-in failed with HTTP ${exception.code()}",
                ),
            )
        } catch (exception: SerializationException) {
            clearAfterFailure()
            return Result.failure(
                AuthException("Invalid server response", exception),
            )
        }
    }

    override suspend fun restoreSession(): Boolean {
        if (!sessionStore.hasSession()) {
            return false
        }

        val now = clock.now()
        if (!sessionStore.isOfflineGraceValid(now)) {
            sessionStore.clear()
            return false
        }

        if (sessionStore.isAccessTokenExpired(now)) {
            try {
                withContext(Dispatchers.IO) {
                    tokenRefresher.refresh()
                }
            } catch (exception: IOException) {
                return true
            } catch (exception: AuthHttpException) {
                if (exception.statusCode == 401 || exception.statusCode == 403) {
                    sessionStore.clear()
                }
                return false
            } catch (exception: AuthException) {
                sessionStore.clear()
                return false
            }
        }

        return try {
            val profile = authApi.me()
            sessionStore.saveProfile(profile)
            true
        } catch (exception: IOException) {
            true
        } catch (exception: HttpException) {
            if (exception.code() == 401 || exception.code() == 403) {
                sessionStore.clear()
            }
            false
        } catch (exception: SerializationException) {
            false
        }
    }

    override suspend fun logout(): Result<Unit> {
        return try {
            val response = authApi.logout()
            sessionStore.clear()
            if (response.isSuccessful) {
                Result.success(Unit)
            } else {
                Result.failure(
                    AuthHttpException(
                        statusCode = response.code(),
                        message = "Logout failed with HTTP ${response.code()}",
                    ),
                )
            }
        } catch (exception: IOException) {
            sessionStore.clear()
            Result.failure(
                AuthException("Unable to reach OfficeTrack server", exception),
            )
        } catch (exception: HttpException) {
            sessionStore.clear()
            Result.failure(
                AuthHttpException(
                    statusCode = exception.code(),
                    message = "Logout failed with HTTP ${exception.code()}",
                ),
            )
        }
    }

    override suspend fun revokeDevice(): Result<Unit> {
        return try {
            val response = authApi.revokeDevice(
                DeviceRevocationRequest(sessionStore.getDeviceId()),
            )
            sessionStore.clear()
            if (response.isSuccessful) {
                Result.success(Unit)
            } else {
                Result.failure(
                    AuthHttpException(
                        statusCode = response.code(),
                        message = "Device revoke failed with HTTP ${response.code()}",
                    ),
                )
            }
        } catch (exception: IOException) {
            sessionStore.clear()
            Result.failure(
                AuthException("Unable to reach OfficeTrack server", exception),
            )
        } catch (exception: HttpException) {
            sessionStore.clear()
            Result.failure(
                AuthHttpException(
                    statusCode = exception.code(),
                    message = "Device revoke failed with HTTP ${exception.code()}",
                ),
            )
        }
    }

    private suspend fun clearAfterFailure() {
        sessionStore.clear()
    }
}
