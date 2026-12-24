package com.officetrack.data.auth

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.officetrack.domain.model.EmployeeProfile
import com.officetrack.domain.model.StoredAuthTokens
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SecureSessionStoreTest {
    private lateinit var context: Context
    private lateinit var store: SecureSessionStore

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        store = SecureSessionStore(context)
        store.clear()
    }

    @Test
    fun storesTokensProfileAndDeviceIdentity() = runBlocking {
        val deviceId = store.getDeviceId()
        store.saveTokens(
            StoredAuthTokens(
                accessToken = "access",
                refreshToken = "refresh",
                accessExpiresAt = 2_000L,
                refreshExpiresAt = 3_000L,
            ),
        )
        store.saveProfile(
            EmployeeProfile(
                id = "employee-1",
                name = "Demo Employee",
                email = "employee@example.test",
                role = "EMPLOYEE",
            ),
        )
        store.saveServerAuthAt(1_000L)

        assertEquals("access", store.getAccessToken())
        assertEquals("refresh", store.getRefreshToken())
        assertEquals(deviceId, store.getDeviceId())
        assertEquals("Demo Employee", store.getProfile()?.name)
        assertTrue(store.isOfflineGraceValid(1_000L))
        assertFalse(store.isOfflineGraceValid(1_000L + SecureSessionStore.OFFLINE_GRACE_MS + 1L))
    }

    @Test
    fun clearPreservesInstallationDeviceId() = runBlocking {
        val deviceId = store.getDeviceId()
        store.saveTokens(
            StoredAuthTokens(
                accessToken = "access",
                refreshToken = "refresh",
                accessExpiresAt = 2_000L,
                refreshExpiresAt = 3_000L,
            ),
        )

        store.clear()

        assertEquals(deviceId, store.getDeviceId())
        assertEquals(null, store.getAccessToken())
        assertEquals(null, store.getRefreshToken())
    }
}
