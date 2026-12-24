package com.officetrack.domain.repository

import com.officetrack.domain.model.AttendanceEventType

class AttendanceStateException(
    message: String,
) : Exception(message)

object AttendanceStateMachine {
    fun validate(
        previous: AttendanceEventType?,
        requested: AttendanceEventType,
    ) {
        if (
            requested == AttendanceEventType.SIGN_IN &&
            previous == AttendanceEventType.SIGN_IN
        ) {
            throw AttendanceStateException("Already signed in")
        }

        if (
            requested == AttendanceEventType.SIGN_OUT &&
            previous != AttendanceEventType.SIGN_IN
        ) {
            throw AttendanceStateException("No active sign-in session")
        }
    }
}
