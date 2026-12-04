package com.example.sociallogin.domain

import com.example.sociallogin.common.ApiException
import com.example.sociallogin.common.ErrorCode

enum class Provider {
    GOOGLE, APPLE, LINE;

    companion object {
        fun fromPath(value: String): Provider =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) }
                ?: throw ApiException(ErrorCode.INVALID_REQUEST, "지원하지 않는 로그인 방법이에요: $value")
    }
}

enum class UserStatus { ACTIVE, PENDING_DELETION }

enum class DeviceType { PHONE, TABLET }

enum class SessionStatus { ACTIVE, REPLACED, LOGGED_OUT, REVOKED, EXPIRED }

enum class RefreshTokenStatus { ACTIVE, ROTATED, REVOKED }

enum class LoginEvent { LOGIN, LOGIN_FAILED, SIGNUP, REFRESH_REUSE, LOGOUT, WITHDRAW, RESTORE, SESSION_REPLACED }

enum class NoncePurpose { LOGIN, APPLE_WEB }
