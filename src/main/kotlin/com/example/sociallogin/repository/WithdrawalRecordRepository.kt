package com.example.sociallogin.repository

import com.example.sociallogin.domain.Provider
import com.example.sociallogin.domain.WithdrawalRecord
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import java.time.Instant
import java.util.UUID

interface WithdrawalRecordRepository : JpaRepository<WithdrawalRecord, UUID> {

    fun findFirstByProviderAndProviderSubHmacAndRejoinAvailableAtAfterOrderByRejoinAvailableAtDesc(
        provider: Provider,
        providerSubHmac: String,
        now: Instant,
    ): WithdrawalRecord?

    @Modifying
    @Query("delete from WithdrawalRecord w where w.provider = :provider and w.providerSubHmac = :hmac")
    fun deleteByProviderAndHmac(provider: Provider, hmac: String): Int
}
