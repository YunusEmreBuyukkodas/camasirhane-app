package com.yunus.camasirhane.data.model

data class User(
    val id: String = "",
    val name: String = "",
    val roomNumber: String = "",
    val phoneNumber: String = "",
    val email: String = "",
    val passwordHash: String = "", // @deprecated - Artık kullanılmıyor, eski kayıtlarla uyumluluk için bırakıldı
    val emailVerified: Boolean = false,
    val phoneVerified: Boolean = false,
    val role: String = "student" // "student" veya "admin"
)
