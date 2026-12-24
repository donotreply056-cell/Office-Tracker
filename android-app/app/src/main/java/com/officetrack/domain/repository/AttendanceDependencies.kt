package com.officetrack.domain.repository

import com.officetrack.domain.model.LocationFix
import java.io.File

interface LocationProvider {
    suspend fun getCurrentLocation(): LocationFix?
}

interface PhotoStorage {
    fun createPhotoFile(): File
    fun checksum(file: File): String
    fun delete(file: File)
}
