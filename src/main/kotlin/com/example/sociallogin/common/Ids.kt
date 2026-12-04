package com.example.sociallogin.common

import java.util.UUID

/** API에서 보여 주는 번호에 접두어를 붙인다. 예: usr_0193..., ses_0193... */
object Ids {
    fun user(id: UUID) = "usr_$id"
    fun session(id: UUID) = "ses_$id"

    fun parseUser(value: String?): UUID = parse(value, "usr_")
    fun parseSession(value: String?): UUID = parse(value, "ses_")

    private fun parse(value: String?, prefix: String): UUID {
        if (value == null || !value.startsWith(prefix)) throw IllegalArgumentException("잘못된 번호: $value")
        return UUID.fromString(value.removePrefix(prefix))
    }
}
