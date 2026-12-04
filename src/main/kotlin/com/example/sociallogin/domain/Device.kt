package com.example.sociallogin.domain

/** 앱이 보내는 기기 정보. 기기 종류는 앱이 판단해서 보낸다 (TRD 5장). */
data class Device(
    val type: DeviceType,
    val id: String,
    val os: String?,
    val model: String?,
    val appVersion: String?,
)
