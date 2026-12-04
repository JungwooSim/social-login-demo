package com.example.sociallogin.controller

import com.example.sociallogin.common.ApiException
import com.example.sociallogin.common.AuthInterceptor
import com.example.sociallogin.common.AuthPrincipal
import com.example.sociallogin.common.Authenticated
import com.example.sociallogin.domain.LoginEvent
import com.example.sociallogin.domain.Provider
import com.example.sociallogin.dto.LoginResponse
import com.example.sociallogin.dto.NonceRequest
import com.example.sociallogin.dto.NonceResponse
import com.example.sociallogin.dto.RefreshRequest
import com.example.sociallogin.dto.SocialLoginRequest
import com.example.sociallogin.dto.TokenResponse
import com.example.sociallogin.event.AuthEventPublisher
import com.example.sociallogin.service.AuthService
import com.example.sociallogin.service.SessionService
import jakarta.validation.Valid
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestAttribute
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/v1/auth")
class AuthController(
    private val authService: AuthService,
    private val sessionService: SessionService,
    private val events: AuthEventPublisher,
) {

    /** 로그인 버튼을 누를 때 nonce 받기 (10분 유효) */
    @PostMapping("/nonce")
    fun nonce(@RequestBody(required = false) request: NonceRequest?): NonceResponse =
        authService.issueNonce((request ?: NonceRequest()).purpose)

    /** 로그인 / 가입. provider: google, apple, line */
    @PostMapping("/{provider}")
    fun login(@PathVariable provider: String, @Valid @RequestBody request: SocialLoginRequest): LoginResponse {
        val p = Provider.fromPath(provider)
        return try {
            authService.login(p, request)
        } catch (e: ApiException) {
            events.loginHistory(LoginEvent.LOGIN_FAILED, null, p, request.device?.type)
            throw e
        }
    }

    /** Android Apple 로그인 결과 받기. Apple 이 form_post 로 보내고, 우리는 303 으로 앱 주소로 돌려보낸다. */
    @PostMapping("/apple/callback", consumes = [MediaType.APPLICATION_FORM_URLENCODED_VALUE])
    fun appleCallback(
        @RequestParam(required = false) code: String?,
        @RequestParam("id_token", required = false) idToken: String?,
        @RequestParam(required = false) state: String?,
        @RequestParam(required = false) user: String?,
        @RequestParam(required = false) error: String?,
    ): ResponseEntity<Void> {
        val location = authService.appleCallback(code, idToken, state, user, error)
        return ResponseEntity.status(HttpStatus.SEE_OTHER).header(HttpHeaders.LOCATION, location).build()
    }

    /** 로그인 연장. 리프레시 토큰을 새것으로 바꾼다. */
    @PostMapping("/refresh")
    fun refresh(@Valid @RequestBody request: RefreshRequest): TokenResponse = sessionService.refresh(request.refreshToken!!)

    /** 지금 기기만 로그아웃 */
    @Authenticated(allowEndedSession = true)
    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun logout(@RequestAttribute(AuthInterceptor.PRINCIPAL) principal: AuthPrincipal) = sessionService.logout(principal)
}
