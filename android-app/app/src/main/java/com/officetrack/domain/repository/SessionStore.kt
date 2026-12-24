package com.officetrack.domain.repository

import com.officetrack.domain.model.EmployeeProfile
import com.officetrack.domain.model.StoredAuthTokens

interface SessionStore {
    fun getAccessToken(): String?
    fun getRefreshToken(): String?
    fun getDeviceId(): String
    fun getProfile(): EmployeeProfile?
    fun hasSession(): Boolean
    fun isAccessTokenExpired(now: Long): Boolean
    fun saveTokens(tokens: StoredAuthTokens)
    fun saveProfile(profile: EmployeeProfile)
    fun clearCredentials()
    suspend fun saveServerAuthAt(timestamp: Long)
    suspend fun isOfflineGraceValid(now: Long): Boolean
    suspend fun clear()
}
