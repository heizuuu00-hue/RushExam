package com.jujuu.rushexam.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jujuu.rushexam.data.ExamResult
import com.jujuu.rushexam.data.ExamSession
import com.jujuu.rushexam.data.FirebaseRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * AdminViewModel - ViewModel untuk dashboard admin
 *
 * FITUR:
 * 1. Live Monitoring - Melihat peserta yang sedang ujian secara realtime
 * 2. Rekap Hasil - Melihat semua hasil ujian semua peserta (termasuk yang sudah selesai)
 * 3. Force Submit - Memaksa submit ujian peserta (jika terdeteksi kecurangan)
 * 4. Error Handling - Menampilkan pesan error jika terjadi kegagalan
 */
class AdminViewModel : ViewModel() {

    // ===================================================================
    // ========== REPOSITORY ==========
    // ===================================================================

    // Repository untuk mengakses Firebase
    private val repo = FirebaseRepository()

    // ===================================================================
    // ========== STATE FLOW ==========
    // ===================================================================

    /**
     * StateFlow untuk daftar user yang sedang aktif mengerjakan ujian
     * Diperbarui secara realtime dari Firebase
     */
    val activeUsers: StateFlow<List<ExamSession>> get() = _activeUsers
    private val _activeUsers = MutableStateFlow<List<ExamSession>>(emptyList())

    /**
     * StateFlow untuk rekap hasil semua peserta
     * Struktur: Map<userId, Map<examId, ExamResult>>
     * Berisi semua user yang sudah pernah ujian (aktif maupun selesai)
     */
    val allResults: StateFlow<Map<String, Map<String, ExamResult>>> get() = _allResults
    private val _allResults = MutableStateFlow<Map<String, Map<String, ExamResult>>>(emptyMap())

    /**
     * StateFlow untuk pesan error yang akan ditampilkan ke user
     */
    val errorMessage: StateFlow<String?> get() = _errorMessage
    private val _errorMessage = MutableStateFlow<String?>(null)

    // ===================================================================
    // ========== INIT ==========
    // ===================================================================

    /**
     * Saat ViewModel dibuat, langsung load data:
     * 1. User aktif (realtime)
     * 2. Semua hasil ujian (sekali)
     */
    init {
        loadActiveUsers()
        loadAllResults()
    }

    // ===================================================================
    // ========== LOAD DATA ==========
    // ===================================================================

    /**
     * loadAllResults() - Load SEMUA hasil ujian dari semua user
     * Dipanggil sekali saat ViewModel dibuat
     * Data diambil dari node "exam_results" di Firebase
     */
    private fun loadAllResults() {
        viewModelScope.launch {
            try {
                val results = repo.getAllExamResults()  // Ambil semua hasil dari Firebase
                _allResults.value = results             // Update state
            } catch (e: Exception) {
                _errorMessage.value = "Gagal memuat rekap hasil: ${e.message}"
            }
        }
    }

    /**
     * loadActiveUsers() - Load user yang sedang ujian secara realtime
     * Menggunakan callbackFlow dari repository
     * Setiap ada perubahan di "active_exams", state otomatis update
     *
     * Untuk setiap user aktif, load juga hasil ujiannya (realtime)
     */
    private fun loadActiveUsers() {
        viewModelScope.launch {
            try {
                repo.getActiveUsers().collect { sessions ->
                    _activeUsers.value = sessions  // Update daftar user aktif

                    // Untuk setiap user aktif, load hasil ujiannya
                    sessions.forEach { session ->
                        loadUserResults(session.userId)
                    }
                }
            } catch (e: Exception) {
                _errorMessage.value = "Gagal memuat data peserta: ${e.message}"
            }
        }
    }

    /**
     * loadUserResults() - Load hasil ujian dari satu user tertentu
     * @param userId ID user yang akan di-load hasilnya
     *
     * Subscribe ke "exam_results/{userId}" secara realtime
     * Setiap ada perubahan, update allResults
     */
    private fun loadUserResults(userId: String) {
        viewModelScope.launch {
            try {
                repo.getExamResults(userId).collect { results ->
                    // Update allResults dengan data user tersebut
                    _allResults.value = _allResults.value.toMutableMap().apply {
                        put(userId, results)
                    }
                }
            } catch (_: Exception) {
                // Silent error - biarkan data kosong
                // Tidak menampilkan error karena user mungkin belum punya hasil
            }
        }
    }

    // ===================================================================
    // ========== ADMIN ACTION ==========
    // ===================================================================

    /**
     * forceSubmit() - Memaksa submit ujian user tertentu
     * @param userId ID user yang akan di-force submit
     *
     * Digunakan admin jika melihat kecurangan atau user tidak merespon
     * Status di active_exams diubah menjadi "force_submitted"
     * Otomatis mencatat ke cheatLog
     */
    fun forceSubmit(userId: String) {
        viewModelScope.launch {
            try {
                repo.forceSubmitExam(userId)  // Panggil repository
            } catch (e: Exception) {
                _errorMessage.value = "Gagal force submit: ${e.message}"
            }
        }
    }

    /**
     * clearError() - Hapus pesan error setelah ditampilkan
     */
    fun clearError() {
        _errorMessage.value = null
    }
}