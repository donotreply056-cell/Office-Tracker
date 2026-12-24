package com.officetrack.data.auth

import com.officetrack.domain.model.DeviceRegistrationRequest
import com.officetrack.domain.model.DeviceRegistrationResponse
import com.officetrack.domain.model.DeviceRevocationRequest
import com.officetrack.domain.model.EmployeeProfile
import com.officetrack.domain.model.LoginRequest
import com.officetrack.domain.model.LoginResponse
import com.officetrack.domain.model.RefreshRequest
import com.officetrack.domain.model.RefreshResponse
import retrofit2.Call
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST

interface AuthApi {
    @POST("auth/login")
    suspend fun login(
        @Body request: LoginRequest,
    ): LoginResponse

    @POST("auth/logout")
    suspend fun logout(): Response<Unit>

    @GET("auth/me")
    suspend fun me(): EmployeeProfile

    @POST("devices/register")
    suspend fun registerDevice(
        @Body request: DeviceRegistrationRequest,
    ): DeviceRegistrationResponse

    @POST("devices/revoke")
    suspend fun revokeDevice(
        @Body request: DeviceRevocationRequest,
    ): Response<Unit>
}

interface RefreshApi {
    @POST("auth/refresh")
    fun refresh(
        @Body request: RefreshRequest,
    ): Call<RefreshResponse>
}
