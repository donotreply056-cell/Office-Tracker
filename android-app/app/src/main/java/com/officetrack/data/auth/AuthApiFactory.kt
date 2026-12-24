package com.officetrack.data.auth

import com.officetrack.domain.repository.Clock
import com.officetrack.domain.repository.SessionStore
import com.officetrack.domain.repository.TokenRefresher
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

data class AuthComponents(
    val authApi: AuthApi,
    val tokenRefresher: TokenRefresher,
    val authenticatedRetrofit: Retrofit,
)

object AuthApiFactory {
    fun create(
        baseUrl: String,
        sessionStore: SessionStore,
        clock: Clock,
        json: Json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        },
    ): AuthComponents {
        val converterFactory = json.asConverterFactory(
            "application/json".toMediaType(),
        )
        val plainClient = OkHttpClient.Builder().build()
        val refreshRetrofit = Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(plainClient)
            .addConverterFactory(converterFactory)
            .build()
        val refreshApi = refreshRetrofit.create(RefreshApi::class.java)
        val tokenRefresher = TokenRefresherImpl(
            refreshApi = refreshApi,
            sessionStore = sessionStore,
            clock = clock,
        )

        val authenticatedClient = OkHttpClient.Builder()
            .addInterceptor(AuthInterceptor(sessionStore))
            .authenticator(AuthAuthenticator(sessionStore, tokenRefresher))
            .build()
        val authRetrofit = Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(authenticatedClient)
            .addConverterFactory(converterFactory)
            .build()

        return AuthComponents(
            authApi = authRetrofit.create(AuthApi::class.java),
            tokenRefresher = tokenRefresher,
            authenticatedRetrofit = authRetrofit,
        )
    }
}
