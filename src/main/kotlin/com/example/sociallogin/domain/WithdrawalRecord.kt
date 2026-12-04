package com.example.sociallogin.domain

import com.example.sociallogin.common.UuidV7
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.persistence.Version
import java.time.Instant
import java.util.UUID

/** 다시 가입 제한 확인용 탈퇴 기록. 회원 번호와 연결하지 않고, 고유 번호는 HMAC 값으로만 둔다. */
@Entity
@Table(name = "withdrawal_records")
class WithdrawalRecord(
    @Enumerated(EnumType.STRING)
    val provider: Provider,
    val providerSubHmac: String,
    val withdrawnAt: Instant,
    val rejoinAvailableAt: Instant,
    @Id
    val id: UUID = UuidV7.generate(),
) {
    @Version
    protected var version: Long? = null
}
