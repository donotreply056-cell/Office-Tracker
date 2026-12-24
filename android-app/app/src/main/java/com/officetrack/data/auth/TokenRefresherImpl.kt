package com.officetrack.data.auth

import com.officetrack.domain.model.StoredAuthTokens
import com.officetrack.domain.repository.AuthException
import com.officetrack.domain.repository.AuthHttpException
import com.officetrack.domain.repository.Clock
import com.officetrack.domain.repository.SessionStore
import com.officetrack.domain.repository.TokenRefresher
import java.io.IOException

class TokenRefresherImpl(
    private val refreshApi: RefreshApi,
    private val sessionStore: SessionStore,
    private val clock: Clock,
) : TokenRefresher {
    override fun refresh(): String? {
        val refreshToken = sessionStore.getRefreshToken() ?: return null
        val response = try {
            refreshApi.refresh(
                com.officetrack.domain.model.RefreshRequest(
                    refreshToken = refreshToken,
                    deviceId = sessionStore.getDeviceId(),
                ),
            ).execute()
        } catch (exception: IOException) {
            throw exception
        }

        if (!response.isSuccessful) {
            if (response.code() == 401 || response.code() == 403) {
                sessionStore.clearCredentials()
            }
            throw AuthHttpException(
                statusCode = response.code(),
                message = "Token refresh failed with HTTP ${response.code()}",
            )
        }

        val body = response.body()
            ?: throw AuthException("Token refresh returned no response body")

        val now = clock.now()
        sessionStore.saveTokens(
            StoredAuthTokens(
                accessToken = body.accessToken,
                refreshToken = body.refreshToken,
                accessExpiresAt = now + body.accessExpiresInSeconds * 1000L,
                refreshExpiresAt = now + body.refreshExpiresInSeconds * 1000L,
            ),
        )
        return body.accessToken
    }
}
