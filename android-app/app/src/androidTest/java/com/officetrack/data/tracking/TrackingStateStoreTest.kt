package com.officetrack.data.tracking

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TrackingStateStoreTest {
    private lateinit var store: TrackingStateStore

    @Before
    fun setUp() = runBlocking {
        val context: Context = ApplicationProvider.getApplicationContext()
        store = TrackingStateStore(context)
        store.clear()
    }

    @Test
    fun persistsAndClearsActiveSession() = runBlocking {
        store.setActive(
            ActiveTrackingState(
                sessionId = "session-1",
                employeeId = "employee-1",
                deviceId = "device-1",
                startedAt = 1_700_000_000_000L,
            ),
        )

        assertEquals(
            "session-1",
            store.getActive()?.sessionId,
        )

        store.clear()
        assertNull(store.getActive())
    }
}
