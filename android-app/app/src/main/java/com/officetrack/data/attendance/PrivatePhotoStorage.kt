package com.officetrack.data.attendance

import android.content.Context
import com.officetrack.domain.repository.PhotoStorage
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.UUID

class PrivatePhotoStorage(
    context: Context,
    directoryName: String = "attendance_photos",
    private val filePrefix: String = "attendance",
) : PhotoStorage {
    private val directory = File(context.filesDir, directoryName).apply {
        if (!exists() && !mkdirs()) {
            throw IllegalStateException("Unable to create attendance photo directory")
        }
    }

    override fun createPhotoFile(): File =
        File(directory, "$filePrefix-${UUID.randomUUID()}.jpg")

    override fun checksum(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count == -1) {
                    break
                }
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") {
            "%02x".format(it)
        }
    }

    override fun delete(file: File) {
        if (file.exists() && !file.delete()) {
            throw IllegalStateException("Unable to delete attendance photo")
        }
    }
}
