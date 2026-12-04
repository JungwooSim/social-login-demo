package com.example.sociallogin.controller

import com.example.sociallogin.common.AuthInterceptor
import com.example.sociallogin.common.AuthPrincipal
import com.example.sociallogin.common.Authenticated
import com.example.sociallogin.dto.LoginResponse
import com.example.sociallogin.dto.MeResponse
import com.example.sociallogin.dto.RestoreRequest
import com.example.sociallogin.dto.WithdrawResponse
import com.example.sociallogin.service.UserService
import jakarta.validation.Valid
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestAttribute
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/v1/users")
class UserController(private val userService: UserService) {

    @Authenticated
    @GetMapping("/me")
    fun me(@RequestAttribute(AuthInterceptor.PRINCIPAL) principal: AuthPrincipal): MeResponse = userService.me(principal)

    /** 회원 탈퇴. 30일 동안은 되돌릴 수 있다. */
    @Authenticated
    @DeleteMapping("/me")
    fun withdraw(@RequestAttribute(AuthInterceptor.PRINCIPAL) principal: AuthPrincipal): WithdrawResponse =
        userService.withdraw(principal)

    /** 탈퇴 취소. 로그인 때 받은 restore_token 으로 부른다. */
    @PostMapping("/me/restore")
    fun restore(@Valid @RequestBody request: RestoreRequest): LoginResponse = userService.restore(request)
}
