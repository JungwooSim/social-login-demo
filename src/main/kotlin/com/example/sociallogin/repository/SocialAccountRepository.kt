package com.example.sociallogin.repository

import com.example.sociallogin.domain.Provider
import com.example.sociallogin.domain.SocialAccount
import org.springframework.data.jpa.repository.JpaRepository
import java.util.UUID

interface SocialAccountRepository : JpaRepository<SocialAccount, UUID> {
    fun findByProviderAndProviderSub(provider: Provider, providerSub: String): SocialAccount?
    fun findByUserId(userId: UUID): SocialAccount?
}
