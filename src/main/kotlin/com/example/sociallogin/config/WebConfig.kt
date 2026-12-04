package com.example.sociallogin.config

import com.example.sociallogin.common.AuthInterceptor
import com.example.sociallogin.common.RateLimitInterceptor
import org.springframework.context.annotation.Configuration
import org.springframework.web.servlet.config.annotation.InterceptorRegistry
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer

@Configuration
class WebConfig(
    private val rateLimitInterceptor: RateLimitInterceptor,
    private val authInterceptor: AuthInterceptor,
) : WebMvcConfigurer {
    override fun addInterceptors(registry: InterceptorRegistry) {
        registry.addInterceptor(rateLimitInterceptor).addPathPatterns("/v1/auth/**")
        registry.addInterceptor(authInterceptor).addPathPatterns("/v1/**")
    }
}
