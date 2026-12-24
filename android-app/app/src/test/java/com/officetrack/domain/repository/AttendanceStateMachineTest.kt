package com.officetrack.domain.repository

import com.officetrack.domain.model.AttendanceEventType
import org.junit.Assert.assertThrows
import org.junit.Test

class AttendanceStateMachineTest {
    @Test
    fun duplicateSignInIsRejected() {
        assertThrows(AttendanceStateException::class.java) {
            AttendanceStateMachine.validate(
                previous = AttendanceEventType.SIGN_IN,
                requested = AttendanceEventType.SIGN_IN,
            )
        }
    }

    @Test
    fun signOutWithoutActiveSignInIsRejected() {
        assertThrows(AttendanceStateException::class.java) {
            AttendanceStateMachine.validate(
                previous = null,
                requested = AttendanceEventType.SIGN_OUT,
            )
        }
    }

    @Test
    fun signOutAfterSignInIsAllowed() {
        AttendanceStateMachine.validate(
            previous = AttendanceEventType.SIGN_IN,
            requested = AttendanceEventType.SIGN_OUT,
        )
    }
}
