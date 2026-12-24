package com.officetrack.domain.model

enum class SyncStatus {
    PENDING,
    UPLOADING,
    SYNCED,
    RETRY,
    CONFLICT,
    FAILED,
}
