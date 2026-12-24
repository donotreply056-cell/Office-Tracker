package com.officetrack.data.auth

import com.officetrack.domain.repository.AuthException
import com.officetrack.domain.repository.AuthHttpException
import com.officetrack.domain.repository.SessionStore
import com.officetrack.domain.repository.TokenRefresher
import okhttp3.Authenticator
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import java.io.IOException

class AuthInterceptor(
    private val sessionStore: SessionStore,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request().newBuilder()
            .header(DEVICE_ID_HEADER, sessionStore.getDeviceId())
            .apply {
                sessionStore.getAccessToken()?.let { token ->
                    header(AUTHORIZATION_HEADER, "Bearer $token")
                }
            }
            .build()
        return chain.proceed(request)
    }

    companion object {
        private const val AUTHORIZATION_HEADER = "Authorization"
        private const val DEVICE_ID_HEADER = "X-Device-ID"
    }
}

class AuthAuthenticator(
    private val sessionStore: SessionStore,
    private val tokenRefresher: TokenRefresher,
) : Authenticator {
    private val refreshLock = Any()

    override fun authenticate(route: Route?, response: Response): Request? {
        if (responseCount(response) >= 2) {
            return null
        }

        val previousAccessToken = response.request.header(AUTHORIZATION_HEADER)
            ?.removePrefix("Bearer ")
            ?: return null

        synchronized(refreshLock) {
            val currentAccessToken = sessionStore.getAccessToken()
            if (currentAccessToken != null && currentAccessToken != previousAccessToken) {
                return response.request.newBuilder()
                    .header(AUTHORIZATION_HEADER, "Bearer $currentAccessToken")
                    .build()
            }

            val refreshedAccessToken = try {
                tokenRefresher.refresh()
            } catch (exception: AuthHttpException) {
                if (exception.statusCode == 401 || exception.statusCode == 403) {
                    return null
                }
                throw IOException("Token refresh failed", exception)
            } catch (exception: AuthException) {
                throw IOException("Token refresh failed", exception)
            } ?: return null
            return response.request.newBuilder()
                .header(AUTHORIZATION_HEADER, "Bearer $refreshedAccessToken")
                .build()
        }
    }

    private fun responseCount(response: Response): Int {
        var count = 1
        var prior = response.priorResponse
        while (prior != null) {
            count++
            prior = prior.priorResponse
        }
        return count
    }

    companion object {
        private const val AUTHORIZATION_HEADER = "Authorization"
    }
}
