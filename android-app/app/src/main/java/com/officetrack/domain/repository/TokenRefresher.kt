package com.officetrack.domain.repository

interface TokenRefresher {
    fun refresh(): String?
}
