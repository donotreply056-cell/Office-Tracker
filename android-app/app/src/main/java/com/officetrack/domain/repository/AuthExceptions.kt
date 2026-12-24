package com.officetrack.domain.repository

class AuthException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

class AuthHttpException(
    val statusCode: Int,
    message: String,
) : Exception(message)
