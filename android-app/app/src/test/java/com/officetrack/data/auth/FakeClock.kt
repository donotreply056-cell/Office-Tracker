package com.officetrack.data.auth

import com.officetrack.domain.repository.Clock

class FakeClock(
    var time: Long,
) : Clock {
    override fun now(): Long = time
}
