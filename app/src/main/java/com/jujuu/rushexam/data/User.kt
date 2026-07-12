package com.jujuu.rushexam.data

data class User(
    val id: String = "",           // ← pakai id (dari Firebase)
    val uid: String = "",           // ← tambahkan uid juga untuk kompatibilitas
    val email: String = "",
    val nama: String = "",          // ← pakai nama (bukan name)
    val nim: String = "",
    val kelas: String = "",
    val role: String = "mahasiswa", // ← default mahasiswa
    val profileImage: String? = null // ← untuk admin
)
// Data class User dengan id dari Firebase, uid untuk kompatibilitas, dan properti lengkap profil user