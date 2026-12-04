package com.example.sociallogin.controller

import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController

/** 상태 확인 주소 (TRD 14장) */
@RestController
class HealthController {
    @GetMapping("/health")
    fun health() = mapOf("status" to "UP")
}
