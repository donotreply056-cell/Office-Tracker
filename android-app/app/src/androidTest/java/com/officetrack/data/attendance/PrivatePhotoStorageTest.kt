package com.officetrack.data.attendance

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PrivatePhotoStorageTest {
    private lateinit var storage: PrivatePhotoStorage

    @Before
    fun setUp() {
        val context: Context = ApplicationProvider.getApplicationContext()
        storage = PrivatePhotoStorage(context)
    }

    @Test
    fun createsPrivateFileAndChecksum() {
        val file = storage.createPhotoFile()
        file.writeText("attendance-photo")

        assertTrue(file.exists())
        assertTrue(file.absolutePath.contains("attendance_photos"))
        assertEquals(64, storage.checksum(file).length)

        storage.delete(file)
        assertFalse(file.exists())
    }
}
