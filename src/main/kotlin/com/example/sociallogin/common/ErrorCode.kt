package com.example.sociallogin.common

import org.springframework.http.HttpStatus

/** TRD 12장 에러 코드 16개. 앱은 HTTP 상태가 아니라 이 코드를 보고 화면을 고른다. */
enum class ErrorCode(val status: HttpStatus, val message: String) {
    INVALID_REQUEST(HttpStatus.BAD_REQUEST, "요청 형식이 올바르지 않아요"),
    INVALID_ID_TOKEN(HttpStatus.UNAUTHORIZED, "로그인 정보를 확인하지 못했어요. 다시 로그인해 주세요"),
    INVALID_NONCE(HttpStatus.UNAUTHORIZED, "로그인 요청 시간이 지났어요. 다시 시도해 주세요"),
    APPLE_TICKET_INVALID(HttpStatus.UNAUTHORIZED, "Apple 로그인 시간이 지났어요. 다시 시도해 주세요"),
    RESTORE_TOKEN_INVALID(HttpStatus.UNAUTHORIZED, "탈퇴 취소 시간이 지났어요. 다시 로그인해 주세요"),
    ACCESS_TOKEN_EXPIRED(HttpStatus.UNAUTHORIZED, "액세스 토큰이 만료되었어요"),
    ACCESS_TOKEN_INVALID(HttpStatus.UNAUTHORIZED, "액세스 토큰이 올바르지 않아요"),
    REFRESH_TOKEN_INVALID(HttpStatus.UNAUTHORIZED, "다시 로그인해 주세요"),
    REFRESH_TOKEN_REUSED(HttpStatus.UNAUTHORIZED, "보안을 위해 로그아웃되었어요. 다시 로그인해 주세요"),
    SESSION_REPLACED(HttpStatus.UNAUTHORIZED, "다른 기기에서 로그인되어 로그아웃되었어요"),
    SESSION_ENDED(HttpStatus.UNAUTHORIZED, "로그인이 끝났어요. 다시 로그인해 주세요"),
    REJOIN_RESTRICTED(HttpStatus.FORBIDDEN, "탈퇴 후 60일이 지나야 다시 가입할 수 있어요"),
    RESTORE_PERIOD_OVER(HttpStatus.GONE, "탈퇴 후 30일이 지나 되돌릴 수 없어요"),
    TOO_MANY_REQUESTS(HttpStatus.TOO_MANY_REQUESTS, "요청이 너무 많아요. 잠시 후 다시 시도해 주세요"),
    PROVIDER_UNAVAILABLE(HttpStatus.BAD_GATEWAY, "잠시 후 다시 시도하거나 다른 방법으로 로그인해 주세요"),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "잠시 후 다시 시도해 주세요"),
}
