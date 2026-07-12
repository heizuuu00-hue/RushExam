package com.jujuu.rushexam.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jujuu.rushexam.data.FirebaseRepository
import com.jujuu.rushexam.data.User
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * ViewModel untuk mengelola Autentikasi User
 * Menangani login, register, logout, dan state user
 *
 * FITUR KEAMANAN TAMBAHAN:
 * - Session Timeout: Auto-logout jika tidak aktif selama 5 menit
 * - Password Kuat: Minimal 8 karakter, huruf besar, kecil, dan angka
 */
class AuthViewModel : ViewModel() {

    // ===================================================================
    // ========== INSTANCE REPOSITORY ==========
    // ===================================================================

    // Repository untuk mengakses Firebase Authentication dan Database
    private val repository = FirebaseRepository()

    // ===================================================================
    // ========== STATE FLOW UNTUK UI ==========
    // ===================================================================

    /**
     * StateFlow untuk data user yang sedang login
     * @return StateFlow<User?> - Data user atau null jika belum login
     */
    val currentUser: StateFlow<User?> get() = _currentUser
    private val _currentUser = MutableStateFlow<User?>(null)

    /**
     * StateFlow untuk status loading (menampilkan progress bar)
     * @return StateFlow<Boolean> - true jika sedang loading
     */
    val isLoading: StateFlow<Boolean> get() = _isLoading
    private val _isLoading = MutableStateFlow(false)

    /**
     * StateFlow untuk pesan error yang akan ditampilkan ke user
     * @return StateFlow<String?> - Pesan error atau null jika tidak ada error
     */
    val errorMessage: StateFlow<String?> get() = _errorMessage
    private val _errorMessage = MutableStateFlow<String?>(null)

    // ===================================================================
    // ========== SESSION TIMEOUT ==========
    // ===================================================================

    private var timeoutJob: Job? = null
    private val SESSION_TIMEOUT_MS = 5 * 60 * 1000L // 5 menit

    /**
     * startSessionTimer() - Memulai timer session timeout
     * Jika user tidak ada aktivitas selama 5 menit → auto-logout
     */
    private fun startSessionTimer() {
        cancelSessionTimer()
        if (_currentUser.value != null) {
            timeoutJob = viewModelScope.launch {
                delay(SESSION_TIMEOUT_MS)
                // Jika masih login dan tidak ada aktivitas → logout otomatis
                if (_currentUser.value != null) {
                    logout()
                    _errorMessage.value = "⏰ Sesi habis. Silakan login kembali."
                }
            }
        }
    }

    /**
     * resetSessionTimer() - Reset timer session timeout
     * Dipanggil setiap ada aktivitas user (klik, scroll, pindah screen)
     */
    fun resetSessionTimer() {
        if (_currentUser.value != null) {
            startSessionTimer()
        }
    }

    /**
     * cancelSessionTimer() - Membatalkan timer session timeout
     * Dipanggil saat user logout atau session berakhir
     */
    private fun cancelSessionTimer() {
        timeoutJob?.cancel()
        timeoutJob = null
    }

    // ===================================================================
    // ========== VALIDASI PASSWORD KUAT ==========
    // ===================================================================

    /**
     * Fungsi untuk mengecek apakah password memenuhi kriteria kuat
     * @param password Password yang akan dicek
     * @return Boolean - true jika password kuat, false jika tidak
     */
    fun isPasswordStrong(password: String): Boolean {
        // Password harus minimal 8 karakter
        if (password.length < 8) return false

        // Password harus mengandung huruf besar (A-Z)
        if (!password.any { it.isUpperCase() }) return false

        // Password harus mengandung huruf kecil (a-z)
        if (!password.any { it.isLowerCase() }) return false

        // Password harus mengandung angka (0-9)
        if (!password.any { it.isDigit() }) return false

        return true
    }

    // ===================================================================
    // ========== FUNGSI LOGIN ==========
    // ===================================================================

    /**
     * Fungsi login user dengan email dan password
     * @param email Email user
     * @param password Password user
     * @param onResult Callback untuk mengembalikan hasil login (sukses/gagal)
     */
    fun login(email: String, password: String, onResult: (Result<User>) -> Unit) {
        // 1. Tampilkan loading
        _isLoading.value = true
        _errorMessage.value = null

        // 2. Jalankan proses login di coroutine
        viewModelScope.launch {
            val result = repository.login(email, password)

            // 3. Matikan loading
            _isLoading.value = false

            // 4. Handle hasil
            if (result.isSuccess) {
                // Login sukses → simpan data user & mulai timer
                _currentUser.value = result.getOrNull()
                startSessionTimer()
            } else {
                // Login gagal → simpan pesan error
                _errorMessage.value = result.exceptionOrNull()?.message
            }

            // 5. Panggil callback
            onResult(result)
        }
    }

    // ===================================================================
    // ========== FUNGSI REGISTER ==========
    // ===================================================================

    /**
     * Fungsi registrasi user baru dengan validasi password kuat
     * @param email Email user (harus unik)
     * @param password Password user (minimal 8 karakter, huruf besar, huruf kecil, angka)
     * @param nim NIM yang terdaftar di allowed_nim
     * @param onResult Callback untuk mengembalikan hasil registrasi
     */
    fun register(
        email: String,
        password: String,
        nim: String,
        onResult: (Result<User>) -> Unit
    ) {
        // 1. Tampilkan loading
        _isLoading.value = true
        _errorMessage.value = null

        // 2. Validasi password kuat
        if (!isPasswordStrong(password)) {
            _isLoading.value = false
            _errorMessage.value = "Password harus minimal 8 karakter, mengandung huruf besar, huruf kecil, dan angka"
            onResult(Result.failure(Exception("Password terlalu lemah")))
            return
        }

        // 3. Jalankan proses registrasi di coroutine
        viewModelScope.launch {
            val result = repository.register(email, password, nim)

            // 4. Matikan loading
            _isLoading.value = false

            // 5. Handle hasil
            if (result.isSuccess) {
                // Registrasi sukses → simpan data user & mulai timer
                _currentUser.value = result.getOrNull()
                startSessionTimer()
            } else {
                // Registrasi gagal → simpan pesan error
                _errorMessage.value = result.exceptionOrNull()?.message
            }

            // 6. Panggil callback
            onResult(result)
        }
    }

    // ===================================================================
    // ========== FUNGSI LOGOUT ==========
    // ===================================================================

    /**
     * Fungsi logout user
     * - Hapus session dari Firebase
     * - Reset state currentUser
     * - Reset error message
     * - Batalkan timer session
     */
    fun logout() {
        cancelSessionTimer()
        repository.logout()
        _currentUser.value = null
        _errorMessage.value = null
    }

    // ===================================================================
    // ========== FUNGSI UTILITY ==========
    // ===================================================================

    /**
     * Fungsi untuk mengatur currentUser secara manual
     * Digunakan saat user sudah login dan data user diambil dari database
     * @param user Data user yang akan disimpan
     */
    fun setCurrentUser(user: User) {
        _currentUser.value = user
        startSessionTimer()
    }

    /**
     * Fungsi untuk membersihkan pesan error
     * Dipanggil setelah error ditampilkan di UI
     */
    fun clearError() {
        _errorMessage.value = null
    }

    /**
     * Fungsi untuk mendapatkan ID user yang sedang login
     * @return String? - UID user atau null jika tidak login
     */
    fun getCurrentUserId(): String? = repository.getCurrentUserId()

    /**
     * onCleared() - Cleanup saat ViewModel dihapus
     * Batalkan timer agar tidak memory leak
     */
    override fun onCleared() {
        super.onCleared()
        cancelSessionTimer()
    }
}