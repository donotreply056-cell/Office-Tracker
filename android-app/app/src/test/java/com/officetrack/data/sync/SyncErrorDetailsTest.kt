package com.officetrack.data.sync

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

class SyncErrorDetailsTest {
    @Test
    fun errorDetailUsesBackendDetailInsteadOfGenericHttpMessage() {
        val response = Response.error<String>(
            409,
            """{"detail":"Duty session is already active"}"""
                .toResponseBody("application/json".toMediaType()),
        )

        assertEquals(
            "Duty session is already active",
            HttpException(response).errorDetail(),
        )
    }
}
