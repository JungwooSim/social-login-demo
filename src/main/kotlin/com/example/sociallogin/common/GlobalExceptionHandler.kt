package com.example.sociallogin.common

import com.fasterxml.jackson.annotation.JsonInclude
import org.slf4j.LoggerFactory
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.HttpRequestMethodNotSupportedException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.MissingServletRequestParameterException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException
import org.springframework.web.servlet.resource.NoResourceFoundException

/** 오류 응답 형식: { "error": { "code", "message", "details" } } (TRD 8장) */
data class ErrorResponse(val error: ErrorBody) {
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    data class ErrorBody(val code: String, val message: String, val details: Map<String, Any?>? = null)
}

@RestControllerAdvice
class GlobalExceptionHandler {
    private val log = LoggerFactory.getLogger(javaClass)

    @ExceptionHandler(ApiException::class)
    fun handleApi(e: ApiException): ResponseEntity<ErrorResponse> {
        log.info("요청 실패 error_code={}", e.code)
        val builder = ResponseEntity.status(e.code.status)
        (e.details["retry_after"] as? Number)?.let { builder.header(HttpHeaders.RETRY_AFTER, it.toString()) }
        return builder.body(ErrorResponse(ErrorResponse.ErrorBody(e.code.name, e.message, e.details.ifEmpty { null })))
    }

    @ExceptionHandler(
        MethodArgumentNotValidException::class,
        HttpMessageNotReadableException::class,
        MissingServletRequestParameterException::class,
        MethodArgumentTypeMismatchException::class,
    )
    fun handleBadRequest(e: Exception): ResponseEntity<ErrorResponse> {
        val message = when (e) {
            is MethodArgumentNotValidException ->
                e.bindingResult.fieldErrors.joinToString { "${it.field}: ${it.defaultMessage}" }
            else -> ErrorCode.INVALID_REQUEST.message
        }
        log.info("잘못된 요청: {}", e.javaClass.simpleName)
        return body(HttpStatus.BAD_REQUEST, ErrorCode.INVALID_REQUEST, message)
    }

    @ExceptionHandler(NoResourceFoundException::class, HttpRequestMethodNotSupportedException::class)
    fun handleNotFound(e: Exception): ResponseEntity<ErrorResponse> =
        body(HttpStatus.NOT_FOUND, ErrorCode.INVALID_REQUEST, "없는 주소예요")

    @ExceptionHandler(Exception::class)
    fun handleUnknown(e: Exception): ResponseEntity<ErrorResponse> {
        log.error("서버 오류", e)
        return body(HttpStatus.INTERNAL_SERVER_ERROR, ErrorCode.INTERNAL_ERROR, ErrorCode.INTERNAL_ERROR.message)
    }

    private fun body(status: HttpStatus, code: ErrorCode, message: String) =
        ResponseEntity.status(status).body(ErrorResponse(ErrorResponse.ErrorBody(code.name, message)))
}
