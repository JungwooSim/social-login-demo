package com.example.sociallogin.dto

import com.example.sociallogin.domain.Device
import com.example.sociallogin.domain.DeviceType
import com.example.sociallogin.domain.NoncePurpose
import com.example.sociallogin.domain.Provider
import com.fasterxml.jackson.annotation.JsonInclude
import com.fasterxml.jackson.annotation.JsonProperty
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Size
import java.time.OffsetDateTime

data class NonceRequest(val purpose: NoncePurpose = NoncePurpose.LOGIN)

@JsonInclude(JsonInclude.Include.NON_NULL)
data class NonceResponse(val nonce: String, val state: String?, val expiresIn: Long)

data class DeviceRequest(
    @field:NotNull val type: DeviceType?,
    @field:NotBlank @field:Size(max = 100) val id: String?,
    @field:Size(max = 50) val os: String? = null,
    @field:Size(max = 100) val model: String? = null,
    @field:Size(max = 30) val appVersion: String? = null,
) {
    fun toDevice() = Device(type!!, id!!, os, model, appVersion)
}

/** Apple이 처음 가입 때만 주는 이름·이메일. Apple 형식 그대로 firstName/lastName 을 쓴다. */
data class AppleUser(val name: AppleName? = null, val email: String? = null) {
    data class AppleName(
        @JsonProperty("firstName") val firstName: String? = null,
        @JsonProperty("lastName") val lastName: String? = null,
    )

    /** 한국식으로 성 + 이름 */
    fun fullName(): String? = name?.let { listOfNotNull(it.lastName, it.firstName).joinToString("").ifBlank { null } }
}

data class SocialLoginRequest(
    val idToken: String? = null,
    val nonce: String? = null,
    /** iOS Apple 로그인일 때만 */
    val authorizationCode: String? = null,
    /** iOS Apple 로그인, 처음 가입 때만 */
    val appleUser: AppleUser? = null,
    /** Android Apple 로그인일 때만. 이때는 id_token, nonce 를 보내지 않는다. */
    val appleTicket: String? = null,
    @field:Valid @field:NotNull val device: DeviceRequest?,
)

data class RefreshRequest(@field:NotBlank val refreshToken: String?)

data class RestoreRequest(
    @field:NotBlank val restoreToken: String?,
    @field:Valid @field:NotNull val device: DeviceRequest?,
)

/** 로컬 개발 전용 가짜 로그인 */
data class DevLoginRequest(
    @field:NotNull val provider: Provider?,
    @field:NotBlank @field:Size(max = 255) val sub: String?,
    val email: String? = null,
    val name: String? = null,
    @field:Valid @field:NotNull val device: DeviceRequest?,
)

enum class LoginResult { LOGGED_IN, RESTORE_AVAILABLE }

@JsonInclude(JsonInclude.Include.NON_NULL)
data class LoginResponse(
    val result: LoginResult,
    val accessToken: String? = null,
    val refreshToken: String? = null,
    val expiresIn: Long? = null,
    @get:JsonProperty("is_new_user") val newUser: Boolean? = null,
    val user: UserResponse? = null,
    val restoreToken: String? = null,
    val deleteScheduledAt: OffsetDateTime? = null,
)

data class TokenResponse(val accessToken: String, val refreshToken: String, val expiresIn: Long)
