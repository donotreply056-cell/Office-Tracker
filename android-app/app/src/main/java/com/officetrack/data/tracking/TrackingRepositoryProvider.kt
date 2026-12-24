package com.officetrack.data.tracking

import android.content.Context
import com.officetrack.data.database.OfficeTrackDatabaseProvider
import com.officetrack.data.sync.SyncWorkScheduler

object TrackingRepositoryProvider {
    fun create(context: Context): RoomTrackingRepository =
        RoomTrackingRepository(
            database = OfficeTrackDatabaseProvider.get(context),
            onQueueChanged = { SyncWorkScheduler.enqueue(context) },
        )
}
