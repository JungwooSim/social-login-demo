package com.example.sociallogin.common

class ApiException(
    val code: ErrorCode,
    override val message: String = code.message,
    val details: Map<String, Any?> = emptyMap(),
) : RuntimeException(message)
