package com.jujuu.rushexam.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jujuu.rushexam.data.ExamResult
import com.jujuu.rushexam.data.FirebaseRepository
import com.jujuu.rushexam.data.Question
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * ParticipantViewModel - ViewModel untuk peserta ujian
 *
 * FITUR:
 * 1. Load soal ujian dari Firebase (realtime)
 * 2. Timer countdown (auto-submit jika waktu habis)
 * 3. Menyimpan jawaban user (real-time ke Firebase)
 * 4. Submit ujian (manual & auto)
 * 5. Deteksi kecurangan (minimize, floating window, app exit)
 * 6. Cheat log & hasil ujian
 */
class ParticipantViewModel : ViewModel() {

    // ===================================================================
    // ========== REPOSITORY & TAG ==========
    // ===================================================================

    private val repo = FirebaseRepository()
    private val TAG = "ParticipantVM"

    // ===================================================================
    // ========== STATE FLOW ==========
    // ===================================================================

    /** Daftar soal ujian (sudah diacak) */
    val questions: StateFlow<List<Question>> get() = _questions
    private val _questions = MutableStateFlow<List<Question>>(emptyList())

    /** Jawaban user: Map<questionId, jawabanIndex> */
    val answers: StateFlow<Map<String, Int>> get() = _answers
    private val _answers = MutableStateFlow<Map<String, Int>>(emptyMap())

    /** Sisa waktu ujian (dalam detik) */
    val timeLeft: StateFlow<Int> get() = _timeLeft
    private val _timeLeft = MutableStateFlow(0)

    /** Status submit (true = sudah dikumpulkan) */
    val isSubmitted: StateFlow<Boolean> get() = _isSubmitted
    private val _isSubmitted = MutableStateFlow(false)

    /** Deteksi kecurangan (true = terdeteksi cheat) */
    val cheatDetected: StateFlow<Boolean> get() = _cheatDetected
    private val _cheatDetected = MutableStateFlow(false)

    /** Hasil ujian setelah submit */
    val examResult: StateFlow<ExamResult?> get() = _examResult
    private val _examResult = MutableStateFlow<ExamResult?>(null)

    /** Status loading */
    val isLoading: StateFlow<Boolean> get() = _isLoading
    private val _isLoading = MutableStateFlow(false)

    /** Pesan error */
    val errorMessage: StateFlow<String?> get() = _errorMessage
    private val _errorMessage = MutableStateFlow<String?>(null)

    /** Semua hasil ujian user (untuk ScheduleScreen) */
    val examResults: StateFlow<Map<String, ExamResult>> get() = _examResults
    private val _examResults = MutableStateFlow<Map<String, ExamResult>>(emptyMap())

    // ===================================================================
    // ========== VARIABLE INTERNAL ==========
    // ===================================================================

    private var timerJob: Job? = null          // Job untuk timer countdown
    private var loadExamJob: Job? = null       // Job untuk load exam
    private val examSessionMutex = Mutex()     // Mutex untuk sinkronisasi
    private var currentUserId: String = ""     // ID user yang sedang ujian
    private var currentExamId: String = ""     // ID ujian yang dikerjakan
    private var sessionToken: Long = 0L        // Token untuk deteksi session stale

    // ===================================================================
    // ========== SET CURRENT USER ID ==========
    // ===================================================================

    /**
     * setCurrentUserId() - Set ID user yang sedang login
     * Dipanggil dari ScheduleScreen sebelum validasi akses
     */
    fun setCurrentUserId(userId: String) {
        Log.d(TAG, "setCurrentUserId: userId=$userId")
        if (userId.isNotEmpty()) {
            currentUserId = userId
        } else {
            Log.e(TAG, "setCurrentUserId: userId is empty!")
        }
    }

    // ===================================================================
    // ========== LOAD EXAM RESULTS (untuk ScheduleScreen) ==========
    // ===================================================================

    /**
     * loadExamResults() - Load semua hasil ujian user
     * Digunakan di ScheduleScreen untuk menampilkan riwayat ujian
     */
    fun loadExamResults(userId: String) {
        viewModelScope.launch {
            repo.getExamResults(userId).collect { results ->
                _examResults.value = results
            }
        }
    }

    // ===================================================================
    // ========== VALIDASI AKSES UJIAN ==========
    // ===================================================================

    /**
     * validateExamAccess() - Validasi akses ujian
     * Mengecek:
     * 1. User ID valid
     * 2. Jadwal ujian (tanggal & jam)
     * 3. Riwayat pengerjaan (apakah sudah pernah ujian)
     */
    fun validateExamAccess(examId: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            try {
                // Pastikan currentUserId tidak kosong
                Log.d(TAG, "validateExamAccess: currentUserId=$currentUserId")

                val userId = if (currentUserId.isNotEmpty()) currentUserId else {
                    repo.getCurrentUserId() ?: ""
                }

                Log.d(TAG, "validateExamAccess: userId=$userId, examId=$examId")

                if (userId.isEmpty()) {
                    Log.e(TAG, "validateExamAccess: userId is empty!")
                    _errorMessage.value = "User ID tidak ditemukan. Silakan login ulang."
                    onResult(false)
                    return@launch
                }

                // Cek jadwal dari server
                val isValid = repo.validateExamAccess(examId)
                if (isValid) {
                    // Cek riwayat (sudah pernah ujian?)
                    val alreadyDone = repo.hasCompletedExam(userId, examId)
                    if (alreadyDone) {
                        _errorMessage.value = "Kamu sudah mengikuti ujian ini"
                        onResult(false)
                        return@launch
                    }
                }
                onResult(isValid)
            } catch (e: Exception) {
                Log.e(TAG, "validateExamAccess error", e)
                _errorMessage.value = "Gagal validasi akses: ${e.message}"
                onResult(false)
            }
        }
    }

    /**
     * setErrorMessage() - Set pesan error dari luar
     */
    fun setErrorMessage(message: String) {
        _errorMessage.value = message
    }

    // ===================================================================
    // ========== EXAM ==========
    // ===================================================================

    /**
     * resetExam() - Reset semua state ujian
     * Dipanggil saat memulai ujian baru
     * TIDAK mereset currentUserId & currentExamId
     */
    fun resetExam() {
        timerJob?.cancel()
        timerJob = null
        loadExamJob?.cancel()
        loadExamJob = null

        _questions.value = emptyList()
        _answers.value = emptyMap()
        _timeLeft.value = 0
        _isSubmitted.value = false
        _cheatDetected.value = false
        _examResult.value = null
        _isLoading.value = false
        _errorMessage.value = null
        // JANGAN reset currentUserId dan currentExamId
    }

    /**
     * resetAllState() - Reset SEMUA state termasuk currentUserId & currentExamId
     * Dipanggil saat user baru login atau keluar
     */
    fun resetAllState() {
        timerJob?.cancel()
        timerJob = null
        loadExamJob?.cancel()
        loadExamJob = null

        _questions.value = emptyList()
        _answers.value = emptyMap()
        _timeLeft.value = 0
        _isSubmitted.value = false
        _cheatDetected.value = false
        _examResult.value = null
        _isLoading.value = false
        _errorMessage.value = null

        // Reset internal variables
        currentUserId = ""
        currentExamId = ""
        sessionToken = 0L

        Log.d(TAG, "resetAllState: All state reset")
    }

    /**
     * loadExam() - Fungsi utama untuk memuat ujian
     * @param examId ID ujian
     * @param userId ID user
     *
     * ALUR:
     * 1. Set currentUserId & currentExamId
     * 2. Validasi akses & riwayat
     * 3. Mulai sesi ujian (active_exams)
     * 4. Load durasi & timer
     * 5. Load soal secara realtime
     * 6. Mulai timer setelah soal siap
     */
    fun loadExam(examId: String, userId: String) {
        // Set currentUserId SEBELUM apapun
        currentUserId = userId
        currentExamId = examId
        Log.d(TAG, "loadExam: userId=$userId, examId=$examId")

        // CEK: Jika sedang loading, abaikan request baru
        if (_isLoading.value) {
            Log.d(TAG, "loadExam: already loading, ignoring duplicate request")
            return
        }

        // CEK: Jika sudah submit, jangan load lagi
        if (_isSubmitted.value) {
            Log.d(TAG, "loadExam: already submitted, ignoring request")
            return
        }

        // Token baru untuk deteksi session stale
        val myToken = ++sessionToken
        Log.d(TAG, "loadExam: requested for $examId, token=$myToken")

        loadExamJob?.cancel()
        timerJob?.cancel()
        timerJob = null

        loadExamJob = viewModelScope.launch {
            // Lock agar tidak ada race condition
            examSessionMutex.withLock {
                if (myToken != sessionToken) {
                    Log.d(TAG, "loadExam: token=$myToken stale before start, aborting")
                    return@withLock
                }

                // Reset state (tapi jangan reset currentUserId & currentExamId)
                timerJob?.cancel()
                timerJob = null
                loadExamJob?.cancel()
                loadExamJob = null

                _questions.value = emptyList()
                _answers.value = emptyMap()
                _timeLeft.value = 0
                _isSubmitted.value = false
                _cheatDetected.value = false
                _examResult.value = null
                _isLoading.value = true
                _errorMessage.value = null

                // Pastikan currentUserId tetap
                if (currentUserId.isEmpty()) {
                    currentUserId = userId
                }
                if (currentExamId.isEmpty()) {
                    currentExamId = examId
                }
            }

            if (myToken != sessionToken) return@launch

            try {
                Log.d(TAG, "loadExam: $examId for user $currentUserId, token=$myToken")

                // 1. Validasi akses
                val isValid = repo.validateExamAccess(examId)
                if (myToken != sessionToken) return@launch
                if (!isValid) {
                    _errorMessage.value = "Akses ditolak: Ujian tidak tersedia pada waktu ini"
                    _isLoading.value = false
                    return@launch
                }

                // 2. Cek riwayat ujian
                val alreadyDone = repo.hasCompletedExam(currentUserId, examId)
                if (myToken != sessionToken) return@launch
                if (alreadyDone) {
                    _errorMessage.value = "Kamu sudah mengikuti ujian ini sebelumnya."
                    _isLoading.value = false
                    return@launch
                }

                // 3. Mulai sesi ujian (buat active_exams)
                repo.startExam(currentUserId, examId, durationMinutes = 0)
                if (myToken != sessionToken) return@launch

                // 4. Load durasi (dari database)
                val duration = repo.getExamDuration(examId).first()
                if (myToken != sessionToken) return@launch
                _timeLeft.value = if (duration > 0) duration * 60 else 30 * 60
                Log.d(TAG, "loadExam: duration=$duration, timeLeft=${_timeLeft.value}, token=$myToken")

                // 5. Load soal (realtime)
                var questionsLoaded = false
                repo.getQuestions(examId).collect { questionList ->
                    if (myToken != sessionToken) return@collect
                    _questions.value = questionList
                    if (questionList.isNotEmpty() && !questionsLoaded) {
                        questionsLoaded = true
                        _isLoading.value = false
                        Log.d(TAG, "loadExam: questions loaded, starting timer, token=$myToken")
                        // 6. Mulai timer SETELAH soal siap
                        startTimer(myToken)
                    }
                }

            } catch (e: Exception) {
                if (myToken != sessionToken) return@launch
                Log.e(TAG, "loadExam error", e)
                _errorMessage.value = e.message ?: "Gagal memuat ujian"
                _isLoading.value = false
            }
        }
    }

    /**
     * startTimer() - Mulai timer countdown
     * Timer berjalan setiap 1 detik
     * Auto-submit jika waktu habis
     */
    private fun startTimer(token: Long) {
        // Guard: token harus masih yang terbaru
        if (token != sessionToken) {
            Log.w(TAG, "startTimer: SKIP, stale token=$token (current=$sessionToken)")
            return
        }
        if (timerJob != null) {
            Log.w(TAG, "startTimer: SKIP, timerJob already exists for token=$token")
            return
        }

        Log.d(TAG, "startTimer: called, timeLeft=${_timeLeft.value}, token=$token")

        if (_timeLeft.value <= 0) {
            _timeLeft.value = 30 * 60  // Default 30 menit
        }

        timerJob = viewModelScope.launch {
            while (token == sessionToken && _timeLeft.value > 0 && !_isSubmitted.value) {
                delay(1000)
                if (token != sessionToken) break
                _timeLeft.value = _timeLeft.value - 1
            }
            if (token == sessionToken && _timeLeft.value <= 0 && !_isSubmitted.value) {
                Log.d(TAG, "startTimer: time up, auto-submit, token=$token")
                autoSubmitExam()
            }
        }
    }

    // ===================================================================
    // ========== JAWABAN ==========
    // ===================================================================

    /**
     * saveAnswer() - Simpan jawaban user
     * 1. Update state lokal (UI langsung berubah)
     * 2. Simpan ke Firebase (real-time)
     */
    fun saveAnswer(questionId: String, answer: Int) {
        // 1. Update state lokal
        _answers.value = _answers.value.toMutableMap().apply { put(questionId, answer) }

        // 2. Simpan ke Firebase
        viewModelScope.launch {
            try {
                repo.saveAnswer(currentUserId, currentExamId, questionId, answer)
            } catch (e: Exception) {
                _errorMessage.value = "⚠️ Jawaban belum tersinkron: ${e.message}"
            }
        }
    }

    // ===================================================================
    // ========== SUBMIT UJIAN ==========
    // ===================================================================

    /**
     * submitExam() - Submit ujian secara manual
     * User klik tombol "Kumpulkan Ujian"
     */
    fun submitExam() {
        if (_isSubmitted.value) return  // Sudah submit, abaikan
        timerJob?.cancel()
        timerJob = null
        _isSubmitted.value = true

        viewModelScope.launch {
            try {
                val result = repo.submitExam(currentUserId, currentExamId)
                _examResult.value = result
                Log.d(TAG, "submitExam: success")
            } catch (e: Exception) {
                _errorMessage.value = "Gagal mengumpulkan ujian: ${e.message}"
                _isSubmitted.value = false
            }
        }
    }

    /**
     * autoSubmitExam() - Auto-submit saat waktu habis
     * Dipanggil otomatis oleh timer
     * Tidak auto-submit jika belum ada jawaban
     */
    private fun autoSubmitExam() {
        if (_isSubmitted.value) return

        // Jika belum ada jawaban, jangan auto-submit
        if (_answers.value.isEmpty()) {
            _errorMessage.value = "⏰ Waktu habis! Kamu belum menjawab soal apapun."
            _isSubmitted.value = true
            return
        }

        timerJob?.cancel()
        timerJob = null
        _isSubmitted.value = true

        viewModelScope.launch {
            try {
                val result = repo.autoSubmitExam(
                    currentUserId,
                    currentExamId,
                    reason = "TIME_UP_AUTO_SUBMITTED"
                )
                _examResult.value = result
                Log.d(TAG, "autoSubmitExam: success (time up)")
            } catch (e: Exception) {
                _errorMessage.value = "Gagal auto-submit: ${e.message}"
                _isSubmitted.value = false
            }
        }
    }

    // ===================================================================
    // ========== DETEKSI KECURANGAN ==========
    // ===================================================================

    /**
     * onAppExit() - Dipanggil saat user keluar/minimize aplikasi
     * 1. Cancel timer
     * 2. Auto-submit dengan reason "APP_EXIT_AUTO_SUBMITTED"
     * 3. Tandai cheatDetected = true
     */
    fun onAppExit() {
        if (_isSubmitted.value) return

        timerJob?.cancel()
        timerJob = null
        _isSubmitted.value = true
        _cheatDetected.value = true

        viewModelScope.launch {
            try {
                val result = repo.autoSubmitExam(
                    currentUserId,
                    currentExamId,
                    reason = "APP_EXIT_AUTO_SUBMITTED"
                )
                _examResult.value = result
                Log.d(TAG, "onAppExit: auto-submit success (app exit)")
            } catch (e: Exception) {
                Log.e(TAG, "onAppExit: auto-submit failed", e)
            }
        }
    }

    // ===================================================================
    // ========== UTILITY ==========
    // ===================================================================

    /**
     * clearError() - Hapus pesan error
     */
    fun clearError() {
        _errorMessage.value = null
    }

    /**
     * onCleared() - Cleanup saat ViewModel dihapus
     * Cancel semua job agar tidak memory leak
     */
    override fun onCleared() {
        super.onCleared()
        timerJob?.cancel()
        timerJob = null
        loadExamJob?.cancel()
        loadExamJob = null
    }
}