package com.officetrack.data.attendance

import com.officetrack.domain.model.LocationFix
import com.officetrack.domain.repository.LocationProvider
import com.officetrack.domain.repository.PhotoStorage
import java.io.File
import java.security.MessageDigest

class FakeLocationProvider : LocationProvider {
    override suspend fun getCurrentLocation(): LocationFix =
        LocationFix(
            latitude = 12.9716,
            longitude = 77.5946,
            accuracyMeters = 8f,
            timestamp = 1_700_000_000_000L,
        )
}

class FakePhotoStorage : PhotoStorage {
    override fun createPhotoFile(): File =
        File.createTempFile("attendance-", ".jpg")

    override fun checksum(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(file.readBytes())
        return digest.digest().joinToString("") {
            "%02x".format(it)
        }
    }

    override fun delete(file: File) {
        file.delete()
    }
}
