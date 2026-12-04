package com.example.sociallogin.controller

import com.example.sociallogin.dto.DevLoginRequest
import com.example.sociallogin.dto.LoginResponse
import com.example.sociallogin.service.AuthService
import com.example.sociallogin.service.MemberService
import com.example.sociallogin.service.SocialIdentity
import jakarta.annotation.PostConstruct
import jakarta.validation.Valid
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

/**
 * 로컬 개발 전용 가짜 로그인. ID 토큰 확인 없이 provider + sub 로 로그인한다.
 * app.dev-login.enabled=true 일 때만 켜진다 (local 프로필). 운영에서는 절대 켜지 않는다.
 */
@RestController
@RequestMapping("/v1/dev")
@ConditionalOnProperty("app.dev-login.enabled", havingValue = "true")
class DevLoginController(private val memberService: MemberService) {

    @PostConstruct
    fun warn() = LoggerFactory.getLogger(javaClass).warn("가짜 로그인(/v1/dev/login)이 켜져 있어요. 로컬에서만 쓰세요.")

    @PostMapping("/login")
    fun login(@Valid @RequestBody request: DevLoginRequest): LoginResponse {
        val identity = SocialIdentity(
            provider = request.provider!!,
            sub = request.sub!!,
            email = request.email,
            isPrivateEmail = request.email?.endsWith(AuthService.PRIVATE_RELAY_DOMAIN) == true,
            name = request.name,
            picture = null,
        )
        return memberService.loginOrSignup(identity, request.device!!.toDevice())
    }
}
