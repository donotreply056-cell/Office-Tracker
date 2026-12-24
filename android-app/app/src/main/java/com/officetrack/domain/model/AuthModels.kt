package com.officetrack.domain.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class EmployeeProfile(
    @SerialName("id") val id: String,
    @SerialName("name") val name: String,
    @SerialName("email") val email: String,
    @SerialName("role") val role: String,
)

@Serializable
data class LoginRequest(
    @SerialName("username") val username: String,
    @SerialName("password") val password: String,
    @SerialName("device_id") val deviceId: String,
)

@Serializable
data class LoginResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("access_expires_in") val accessExpiresInSeconds: Long,
    @SerialName("refresh_expires_in") val refreshExpiresInSeconds: Long,
    @SerialName("profile") val profile: EmployeeProfile,
)

@Serializable
data class RefreshRequest(
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("device_id") val deviceId: String,
)

@Serializable
data class RefreshResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("access_expires_in") val accessExpiresInSeconds: Long,
    @SerialName("refresh_expires_in") val refreshExpiresInSeconds: Long,
)

@Serializable
data class DeviceRegistrationRequest(
    @SerialName("device_id") val deviceId: String,
    @SerialName("platform") val platform: String = "Android",
    @SerialName("app_version") val appVersion: String,
)

@Serializable
data class DeviceRegistrationResponse(
    @SerialName("device_id") val deviceId: String,
    @SerialName("status") val status: String,
)

@Serializable
data class DeviceRevocationRequest(
    @SerialName("device_id") val deviceId: String,
)

data class StoredAuthTokens(
    val accessToken: String,
    val refreshToken: String,
    val accessExpiresAt: Long,
    val refreshExpiresAt: Long,
)
