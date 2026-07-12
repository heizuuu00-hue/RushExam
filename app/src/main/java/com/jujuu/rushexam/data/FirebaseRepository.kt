package com.jujuu.rushexam.data

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.*
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ===================================================================
// ========== DATA CLASSES ==========
// ===================================================================

// Data class untuk menyimpan soal ujian dengan id, teks, opsi jawaban, dan kunci jawaban
data class Question(
    val id: String = "",                    // ID unik soal (q1, q2, dst)
    val text: String = "",                  // Teks pertanyaan
    val options: List<String> = emptyList(), // Daftar pilihan jawaban (index 0,1,2,3)
    val correctAnswer: Int = 0              // Index jawaban benar (0-3)
)

// Data class untuk menyimpan sesi ujian aktif user dengan status, waktu mulai, jawaban, dan log kecurangan
data class ExamSession(
    val userId: String = "",                // ID user yang mengerjakan
    val examId: String = "",                // ID ujian yang dikerjakan
    val status: String = "active",          // Status: active, submitted, auto_submitted, force_submitted
    val startTime: Long = 0,                // Waktu mulai ujian (timestamp)
    val answers: MutableMap<String, Int> = mutableMapOf(), // Map jawaban: questionId -> jawaban
    val cheatLog: MutableList<String> = mutableListOf()   // Log aktivitas mencurigakan
)

// Data class untuk menyimpan hasil ujian dengan skor, total soal, persentase, status, dan timestamp
data class ExamResult(
    val score: Int = 0,                     // Jumlah jawaban benar
    val total: Int = 0,                     // Total soal
    val percentage: Float = 0f,             // Persentase nilai (score/total * 100)
    val status: String = "",                // Status: selesai, dll
    val timestamp: Long = 0,                // Waktu submit (timestamp)
    val examId: String = ""                 // ID ujian
)

// ===================================================================
// ========== REPOSITORY UTAMA ==========
// ===================================================================

// Repository utama untuk mengelola semua operasi Firebase: auth, database, dan realtime listeners
class FirebaseRepository {

    // ===================================================================
    // ========== INSTANCE FIREBASE ==========
    // ===================================================================

    // Instance Firebase Authentication untuk mengelola login, register, dan logout user
    private val auth = FirebaseAuth.getInstance()

    // Instance Firebase Realtime Database dengan URL spesifik untuk akses data
    private val db = FirebaseDatabase
        .getInstance("https://rushexam-default-rtdb.asia-southeast1.firebasedatabase.app")
        .reference

    // Companion object untuk konstanta TAG yang digunakan di Log
    companion object {
        private const val TAG = "FirebaseRepo"
    }

    // ===================================================================
    // ========== AUTHENTICATION ==========
    // ===================================================================

    /**
     * Fungsi login user dengan email dan password
     * @param email Email user
     * @param password Password user
     * @return Result<User> - Berisi data user jika sukses, atau error jika gagal
     */
    suspend fun login(email: String, password: String): Result<User> {
        return try {
            Log.d(TAG, "Login: email=$email")

            // 1. Login ke Firebase Authentication
            val result = auth.signInWithEmailAndPassword(email, password).await()
            val userId = result.user?.uid ?: throw Exception("Login gagal")
            Log.d(TAG, "Login: userId=$userId")

            // 2. Ambil data user dari Realtime Database
            val snapshot = db.child("users").child(userId).get().await()
            val user = snapshot.getValue(User::class.java)
                ?: throw Exception("Data akun tidak ditemukan")

            Log.d(TAG, "Login: user found - ${user.nama}")
            Result.success(user)
        } catch (e: Exception) {
            Log.e(TAG, "Login error", e)
            Result.failure(e)
        }
    }

    /**
     * Fungsi mengecek apakah NIM terdaftar dan belum digunakan untuk registrasi
     * @param nim NIM yang akan dicek
     * @return Result<Map<String, Any>> - Berisi data nama dan kelas jika valid
     */
    suspend fun checkNimAllowed(nim: String): Result<Map<String, Any>> {
        return try {
            Log.d(TAG, "checkNimAllowed: checking NIM=$nim")

            // 1. Cek apakah NIM ada di database
            val snapshot = db.child("allowed_nim").child(nim).get().await()

            if (!snapshot.exists()) {
                Log.e(TAG, "checkNimAllowed: NIM not found: $nim")
                Result.failure(Exception("NIM tidak terdaftar dalam sistem"))
            } else {
                // 2. Cek apakah NIM sudah digunakan
                val used = snapshot.child("used").getValue(Boolean::class.java) ?: false
                Log.d(TAG, "checkNimAllowed: NIM used=$used")

                if (used) {
                    Log.e(TAG, "checkNimAllowed: NIM already used: $nim")
                    Result.failure(Exception("NIM sudah digunakan untuk mendaftar"))
                } else {
                    // 3. Ambil data nama dan kelas
                    val data = mapOf(
                        "nama" to (snapshot.child("nama").getValue(String::class.java) ?: ""),
                        "kelas" to (snapshot.child("kelas").getValue(String::class.java) ?: "")
                    )
                    Log.d(TAG, "checkNimAllowed: OK - nama=${data["nama"]}, kelas=${data["kelas"]}")
                    Result.success(data)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "checkNimAllowed error", e)
            Result.failure(e)
        }
    }

    /**
     * Fungsi menandai NIM sudah digunakan setelah registrasi berhasil
     * @param nim NIM yang akan ditandai
     */
    suspend fun markNimUsed(nim: String) {
        try {
            Log.d(TAG, "markNimUsed: marking NIM=$nim as used")
            db.child("allowed_nim").child(nim).child("used").setValue(true).await()
            Log.d(TAG, "markNimUsed: OK")
        } catch (e: Exception) {
            Log.e(TAG, "markNimUsed error", e)
            throw e
        }
    }

    /**
     * Fungsi registrasi user baru dengan validasi NIM dan penyimpanan data user
     * @param email Email user
     * @param password Password user (minimal 6 karakter)
     * @param nim NIM yang terdaftar di allowed_nim
     * @return Result<User> - Berisi data user jika sukses
     */
    suspend fun register(
        email: String,
        password: String,
        nim: String
    ): Result<User> {
        return try {
            Log.d(TAG, "========== REGISTER START ==========")
            Log.d(TAG, "Step 1: email=$email, nim=$nim")

            // STEP 2: Validasi NIM
            Log.d(TAG, "Step 2: Checking NIM")
            val nimCheck = checkNimAllowed(nim)
            if (nimCheck.isFailure) {
                Log.e(TAG, "Step 2 FAILED: ${nimCheck.exceptionOrNull()?.message}")
                return Result.failure(nimCheck.exceptionOrNull()!!)
            }
            Log.d(TAG, "Step 2 OK")

            // STEP 3: Ambil data dari NIM
            val nimData = nimCheck.getOrNull()!!
            val namaFromDb = nimData["nama"] as String
            val kelas = nimData["kelas"] as String
            Log.d(TAG, "Step 3: Data NIM - nama=$namaFromDb, kelas=$kelas")

            // STEP 4: Buat akun di Firebase Authentication
            Log.d(TAG, "Step 4: Creating Firebase Auth user")
            val result = auth.createUserWithEmailAndPassword(email, password).await()
            val userId = result.user?.uid ?: throw Exception("Register gagal")
            Log.d(TAG, "Step 4 OK: userId=$userId")

            // STEP 5: Simpan data user ke database
            val user = User(
                id = userId,
                email = email,
                nama = namaFromDb,
                nim = nim,
                kelas = kelas,
                role = "mahasiswa"
            )

            Log.d(TAG, "Step 5: Saving user to database")
            db.child("users").child(userId).setValue(user).await()
            Log.d(TAG, "Step 5 OK")

            // STEP 6: Tandai NIM sudah digunakan
            Log.d(TAG, "Step 6: Marking NIM as used")
            markNimUsed(nim)
            Log.d(TAG, "Step 6 OK")

            // STEP 7: Buat node exam_results kosong untuk user
            Log.d(TAG, "Step 7: Creating exam_results")
            db.child("exam_results").child(userId).setValue(emptyMap<String, Any>()).await()
            Log.d(TAG, "Step 7 OK")

            Log.d(TAG, "========== REGISTER SUCCESS ==========")
            Result.success(user)
        } catch (e: Exception) {
            Log.e(TAG, "========== REGISTER FAILED ==========", e)
            Result.failure(e)
        }
    }

    /**
     * Fungsi untuk menghapus akun user beserta semua datanya
     * @param userId ID user yang akan dihapus
     */
    suspend fun deleteUserAccount(userId: String) {
        try {
            Log.d(TAG, "========== DELETE ACCOUNT START ==========")
            Log.d(TAG, "Deleting account for userId=$userId")

            // 1. Dapatkan NIM user sebelum dihapus
            val userSnapshot = db.child("users").child(userId).get().await()
            val nim = userSnapshot.child("nim").getValue(String::class.java)
            Log.d(TAG, "User NIM: $nim")

            // 2. Hapus data user dari Realtime Database
            Log.d(TAG, "Deleting user data from database...")
            db.child("users").child(userId).removeValue().await()
            Log.d(TAG, "User data deleted from users")

            // 3. Hapus exam_results
            Log.d(TAG, "Deleting exam_results...")
            db.child("exam_results").child(userId).removeValue().await()
            Log.d(TAG, "Exam results deleted")

            // 4. Hapus active_exams (jika ada)
            Log.d(TAG, "Deleting active_exams...")
            db.child("active_exams").child(userId).removeValue().await()
            Log.d(TAG, "Active exam deleted")

            // 5. Reset NIM (set used = false) agar bisa digunakan lagi
            if (nim != null && nim.isNotEmpty()) {
                Log.d(TAG, "Resetting NIM: $nim")
                db.child("allowed_nim").child(nim).child("used").setValue(false).await()
                Log.d(TAG, "NIM reset successfully")
            }

            // 6. Hapus user dari Firebase Authentication
            Log.d(TAG, "Deleting user from Authentication...")
            auth.currentUser?.delete()?.await()
            Log.d(TAG, "User deleted from Authentication")

            Log.d(TAG, "========== DELETE ACCOUNT SUCCESS ==========")
        } catch (e: Exception) {
            Log.e(TAG, "========== DELETE ACCOUNT FAILED ==========", e)
            throw e
        }
    }

    /**
     * Fungsi logout user dari Firebase Authentication
     */
    fun logout() {
        Log.d(TAG, "logout")
        auth.signOut()
    }

    /**
     * Fungsi mendapatkan ID user yang sedang login
     * @return String? - UID user atau null jika tidak login
     */
    fun getCurrentUserId(): String? {
        val uid = auth.currentUser?.uid
        Log.d(TAG, "getCurrentUserId: $uid")
        return uid
    }

    // ===================================================================
    // ========== VALIDASI AKSES UJIAN (KEAMANAN) ==========
    // ===================================================================

    /**
     * Fungsi validasi akses ujian berdasarkan jadwal dari server untuk keamanan
     * @param examId ID ujian yang akan divalidasi
     * @return Boolean - true jika akses diizinkan, false jika ditolak
     */
    suspend fun validateExamAccess(examId: String): Boolean {
        return try {
            Log.d(TAG, "validateExamAccess: examId=$examId")

            // 1. Ambil data jadwal dari database
            val snapshot = db.child("exams").child(examId).child("schedule").get().await()

            if (!snapshot.exists()) {
                // Jika tidak ada jadwal, izinkan akses (fallback)
                Log.d(TAG, "validateExamAccess: No schedule found, allowing access")
                return true
            }

            // 2. Ambil tanggal dan jam ujian
            val tanggal = snapshot.child("tanggal").getValue(String::class.java) ?: return false
            val jamMulai = snapshot.child("jamMulai").getValue(String::class.java) ?: return false
            val jamSelesai = snapshot.child("jamSelesai").getValue(String::class.java) ?: return false

            // 3. Dapatkan waktu server Firebase
            val serverTime = getServerTime()
            val currentDate = formatDate(serverTime)
            val currentTime = formatTime(serverTime)

            Log.d(TAG, "validateExamAccess: date=$currentDate vs $tanggal, time=$currentTime vs $jamMulai-$jamSelesai")

            // 4. Validasi tanggal
            if (currentDate != tanggal) return false

            // 5. Validasi jam (konversi ke menit untuk perbandingan)
            val startMinutes = parseTime(jamMulai)
            val endMinutes = parseTime(jamSelesai)
            val currentMinutes = parseTime(currentTime)

            val isValid = currentMinutes >= startMinutes && currentMinutes <= endMinutes
            Log.d(TAG, "validateExamAccess: isValid=$isValid")
            isValid
        } catch (e: Exception) {
            // Jika error, izinkan akses (fallback)
            Log.e(TAG, "validateExamAccess error", e)
            true
        }
    }

    /**
     * Fungsi mendapatkan waktu server Firebase untuk validasi yang akurat
     * @return Long - Timestamp waktu server
     */
    suspend fun getServerTime(): Long {
        return try {
            val ref = db.child(".info/serverTimeOffset")
            val snapshot = ref.get().await()
            val offset = snapshot.getValue(Long::class.java) ?: 0
            System.currentTimeMillis() + offset
        } catch (e: Exception) {
            Log.e(TAG, "getServerTime error", e)
            System.currentTimeMillis()
        }
    }

    /**
     * Fungsi memformat timestamp menjadi tanggal dd-MM-yyyy
     * @param timestamp Timestamp dalam millisecond
     * @return String - Tanggal format dd-MM-yyyy
     */
    fun formatDate(timestamp: Long): String {
        val date = Date(timestamp)
        val format = SimpleDateFormat("dd-MM-yyyy", Locale.getDefault())
        return format.format(date)
    }

    /**
     * Fungsi memformat timestamp menjadi waktu HH:mm
     * @param timestamp Timestamp dalam millisecond
     * @return String - Waktu format HH:mm
     */
    fun formatTime(timestamp: Long): String {
        val date = Date(timestamp)
        val format = SimpleDateFormat("HH:mm", Locale.getDefault())
        return format.format(date)
    }

    /**
     * Fungsi mengubah string waktu HH:mm menjadi total menit
     * @param time String waktu format HH:mm
     * @return Int - Total menit
     */
    fun parseTime(time: String): Int {
        val parts = time.split(":")
        return parts[0].toInt() * 60 + parts[1].toInt()
    }

    // ===================================================================
    // ========== EXAM SETUP ==========
    // ===================================================================

    /**
     * Fungsi memulai ujian dengan validasi akses dan pengecekan riwayat pengerjaan
     * @param userId ID user yang memulai ujian
     * @param examId ID ujian yang dimulai
     * @param durationMinutes Durasi ujian dalam menit
     */
    suspend fun startExam(userId: String, examId: String, durationMinutes: Int) {
        Log.d(TAG, "startExam: userId=$userId, examId=$examId")

        // 1. Validasi akses ujian (tanggal & jam)
        val isValid = validateExamAccess(examId)
        if (!isValid) {
            Log.e(TAG, "startExam: Access denied")
            throw Exception("Akses ditolak: Ujian tidak tersedia pada waktu ini")
        }

        // 2. Cek apakah user sudah pernah mengerjakan ujian ini
        val alreadyDone = hasCompletedExam(userId, examId)
        if (alreadyDone) {
            Log.e(TAG, "startExam: Already completed")
            throw Exception("Kamu sudah mengikuti ujian ini sebelumnya")
        }

        // 3. Buat sesi ujian baru
        val session = mapOf(
            "userId" to userId,
            "examId" to examId,
            "status" to "active",
            "startTime" to System.currentTimeMillis(),
            "durationMinutes" to durationMinutes
        )
        db.child("active_exams").child(userId).setValue(session).await()
        Log.d(TAG, "startExam: Session created")
    }

    /**
     * Fungsi mengecek apakah user sudah pernah mengerjakan ujian tertentu
     * @param userId ID user
     * @param examId ID ujian
     * @return Boolean - true jika sudah pernah, false jika belum
     */
    suspend fun hasCompletedExam(userId: String, examId: String): Boolean {
        return try {
            val snapshot = db.child("exam_results").child(userId).child(examId).get().await()
            val exists = snapshot.exists()
            Log.d(TAG, "hasCompletedExam: userId=$userId, examId=$examId, exists=$exists")
            exists
        } catch (e: Exception) {
            // Jika error, anggap BELUM PERNAH ujian
            Log.e(TAG, "hasCompletedExam: assuming not completed", e)
            false  // ← Kunci: return false
        }
    }

    /**
     * Fungsi mendapatkan durasi ujian secara realtime dari Firebase
     * @param examId ID ujian
     * @return Flow<Int> - Durasi ujian dalam menit
     */
    fun getExamDuration(examId: String): Flow<Int> = callbackFlow {
        val ref = db.child("exams").child(examId).child("duration")
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val duration = snapshot.getValue(Int::class.java) ?: 60
                Log.d(TAG, "getExamDuration: examId=$examId, duration=$duration")
                trySend(duration)
            }
            override fun onCancelled(error: DatabaseError) {
                Log.e(TAG, "getExamDuration error", error.toException())
                close(error.toException())
            }
        }
        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener) }
    }

    // ===================================================================
    // ========== QUESTIONS ==========
    // ===================================================================

    /**
     * Fungsi mengambil daftar soal ujian secara realtime dengan pengacakan urutan
     * @param examId ID ujian
     * @return Flow<List<Question>> - Daftar soal yang sudah diacak
     */
    fun getQuestions(examId: String): Flow<List<Question>> = callbackFlow {
        val ref = db.child("exams").child(examId).child("questions")
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                // 1. Parse semua soal dari database
                val questions = snapshot.children.mapNotNull { child ->
                    val text = child.child("text").getValue(String::class.java) ?: ""
                    val options = child.child("options")
                        .getValue(object : GenericTypeIndicator<List<String>>() {})
                        ?: emptyList()
                    val correctAnswer = child.child("correctAnswer").getValue(Int::class.java) ?: 0
                    Question(child.key ?: "", text, options, correctAnswer)
                }.shuffled() // 2. Acak urutan soal
                Log.d(TAG, "getQuestions: examId=$examId, count=${questions.size}")
                trySend(questions)
            }
            override fun onCancelled(error: DatabaseError) {
                Log.e(TAG, "getQuestions error", error.toException())
                close(error.toException())
            }
        }
        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener) }
    }

    /**
     * Fungsi menyimpan jawaban user ke database secara realtime
     * @param userId ID user
     * @param examId ID ujian
     * @param questionId ID soal
     * @param answer Jawaban yang dipilih (index 0-3)
     */
    suspend fun saveAnswer(userId: String, examId: String, questionId: String, answer: Int) {
        try {
            Log.d(TAG, "saveAnswer: userId=$userId, examId=$examId, questionId=$questionId, answer=$answer")
            db.child("active_exams").child(userId)
                .child("answers").child(questionId)
                .setValue(answer).await()
        } catch (e: Exception) {
            Log.e(TAG, "saveAnswer error", e)
            throw Exception("Gagal menyimpan jawaban: ${e.message}")
        }
    }

    // ===================================================================
    // ========== SUBMIT & SCORING ==========
    // ===================================================================

    /**
     * Fungsi menghitung skor dengan mencocokkan jawaban user dengan kunci dan menyimpan hasil
     * @param userId ID user
     * @param examId ID ujian
     * @return ExamResult - Hasil ujian
     */
    suspend fun calculateAndSaveResult(userId: String, examId: String): ExamResult {
        Log.d(TAG, "calculateAndSaveResult: userId=$userId, examId=$examId")

        // 1. Ambil jawaban user dari active_exams
        val answersSnapshot = db.child("active_exams").child(userId)
            .child("answers").get().await()
        val userAnswers = answersSnapshot
            .getValue(object : GenericTypeIndicator<Map<String, Int>>() {})
            ?: emptyMap()
        Log.d(TAG, "calculateAndSaveResult: userAnswers count=${userAnswers.size}")

        // 2. Ambil kunci jawaban dari database
        val questionsSnapshot = db.child("exams").child(examId)
            .child("questions").get().await()
        val questions = questionsSnapshot.children.mapNotNull { child ->
            val correctAnswer = child.child("correctAnswer").getValue(Int::class.java) ?: return@mapNotNull null
            Pair(child.key ?: "", correctAnswer)
        }

        // 3. Hitung skor
        val total = questions.size
        val score = questions.count { (questionId, correctAnswer) ->
            userAnswers[questionId] == correctAnswer
        }
        val percentage = if (total > 0) (score.toFloat() / total) * 100f else 0f

        Log.d(TAG, "calculateAndSaveResult: score=$score/$total, percentage=$percentage%")

        // 4. Simpan hasil ke exam_results
        val result = ExamResult(
            score = score,
            total = total,
            percentage = percentage,
            status = "selesai",
            timestamp = System.currentTimeMillis(),
            examId = examId
        )
        db.child("exam_results").child(userId).child(examId).setValue(result).await()

        // 5. Update status di active_exams
        db.child("active_exams").child(userId).child("status").setValue("submitted").await()

        return result
    }

    /**
     * Fungsi submit ujian oleh user secara manual
     * @param userId ID user
     * @param examId ID ujian
     * @return ExamResult - Hasil ujian
     */
    suspend fun submitExam(userId: String, examId: String): ExamResult {
        Log.d(TAG, "submitExam: userId=$userId, examId=$examId")
        return calculateAndSaveResult(userId, examId)
    }

    /**
     * Fungsi auto-submit ujian dengan catatan kecurangan.
     * @param userId ID user
     * @param examId ID ujian
     * @param reason Alasan auto-submit, dicatat ke cheatLog. Default "TIME_UP_AUTO_SUBMITTED"
     *               untuk kompatibilitas pemanggil lama. Pemanggil sebaiknya SELALU mengirim
     *               reason eksplisit (mis. "APP_EXIT_AUTO_SUBMITTED") supaya log kecurangan
     *               akurat menggambarkan penyebab sebenarnya, bukan selalu dianggap "waktu habis".
     * @return ExamResult - Hasil ujian
     */
    suspend fun autoSubmitExam(
        userId: String,
        examId: String,
        reason: String = "TIME_UP_AUTO_SUBMITTED"
    ): ExamResult {
        Log.d(TAG, "autoSubmitExam: userId=$userId, examId=$examId, reason=$reason")
        logCheating(userId, reason)
        val result = calculateAndSaveResult(userId, examId)
        db.child("active_exams").child(userId).child("status").setValue("auto_submitted").await()
        return result
    }

    // ===================================================================
    // ========== CHEAT DETECTION ==========
    // ===================================================================

    /**
     * Fungsi mencatat aktivitas mencurigakan ke log kecurangan
     * @param userId ID user
     * @param action Deskripsi aktivitas mencurigakan
     */
    fun logCheating(userId: String, action: String) {
        val timestamp = System.currentTimeMillis()
        Log.w(TAG, "CHEATING: userId=$userId, action=$action")
        db.child("active_exams").child(userId).child("cheatLog").push()
            .setValue("$timestamp: $action")
    }

    // ===================================================================
    // ========== RESULTS ==========
    // ===================================================================

    /**
     * Fungsi mengambil semua hasil ujian user secara realtime
     * @param userId ID user
     * @return Flow<Map<String, ExamResult>> - Map examId -> ExamResult
     */
    fun getExamResults(userId: String): Flow<Map<String, ExamResult>> = callbackFlow {
        Log.d(TAG, "getExamResults: userId=$userId")
        val ref = db.child("exam_results").child(userId)
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val results = mutableMapOf<String, ExamResult>()
                if (snapshot.exists()) {
                    snapshot.children.forEach { child ->
                        val score = child.child("score").getValue(Int::class.java) ?: 0
                        val total = child.child("total").getValue(Int::class.java) ?: 0
                        val percentage = child.child("percentage").getValue(Float::class.java) ?: 0f
                        val status = child.child("status").getValue(String::class.java) ?: ""
                        val timestamp = child.child("timestamp").getValue(Long::class.java) ?: 0L
                        results[child.key ?: ""] = ExamResult(
                            score = score,
                            total = total,
                            percentage = percentage,
                            status = status,
                            timestamp = timestamp,
                            examId = child.key ?: ""
                        )
                    }
                }
                Log.d(TAG, "getExamResults: found ${results.size} results")
                trySend(results)
            }
            override fun onCancelled(error: DatabaseError) {
                Log.e(TAG, "getExamResults error", error.toException())
                trySend(emptyMap())
            }
        }
        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener) }
    }

    /**
     * Fungsi mengambil satu hasil ujian spesifik dari user
     * @param userId ID user
     * @param examId ID ujian
     * @return ExamResult? - Hasil ujian atau null jika tidak ada
     */
    suspend fun getExamResult(userId: String, examId: String): ExamResult? {
        return try {
            Log.d(TAG, "getExamResult: userId=$userId, examId=$examId")
            val snapshot = db.child("exam_results").child(userId).child(examId).get().await()
            if (!snapshot.exists()) return null
            ExamResult(
                score = snapshot.child("score").getValue(Int::class.java) ?: 0,
                total = snapshot.child("total").getValue(Int::class.java) ?: 0,
                percentage = snapshot.child("percentage").getValue(Float::class.java) ?: 0f,
                status = snapshot.child("status").getValue(String::class.java) ?: "",
                timestamp = snapshot.child("timestamp").getValue(Long::class.java) ?: 0L,
                examId = examId
            )
        } catch (e: Exception) {
            Log.e(TAG, "getExamResult error", e)
            null
        }
    }

    // ===================================================================
    // ========== ADMIN ==========
    // ===================================================================

    /**
     * Fungsi admin untuk memantau semua user yang sedang ujian secara realtime
     * @return Flow<List<ExamSession>> - Daftar sesi ujian aktif
     */
    fun getActiveUsers(): Flow<List<ExamSession>> = callbackFlow {
        Log.d(TAG, "getActiveUsers")
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val users = snapshot.children.mapNotNull { child ->
                    val examId = child.child("examId").getValue(String::class.java) ?: ""
                    val status = child.child("status").getValue(String::class.java) ?: "active"
                    val startTime = child.child("startTime").getValue(Long::class.java) ?: 0
                    val answers = child.child("answers")
                        .getValue(object : GenericTypeIndicator<Map<String, Int>>() {})
                        ?: emptyMap()
                    ExamSession(
                        child.key ?: "",
                        examId,
                        status,
                        startTime,
                        answers.toMutableMap()
                    )
                }
                Log.d(TAG, "getActiveUsers: found ${users.size} users")
                trySend(users)
            }
            override fun onCancelled(error: DatabaseError) {
                Log.e(TAG, "getActiveUsers error", error.toException())
                close(error.toException())
            }
        }
        db.child("active_exams").addValueEventListener(listener)
        awaitClose { db.child("active_exams").removeEventListener(listener) }
    }

    /**
     * Fungsi admin untuk memaksa submit ujian user tertentu
     * @param userId ID user yang akan di-force submit
     */
    fun forceSubmitExam(userId: String) {
        Log.d(TAG, "forceSubmitExam: userId=$userId")
        db.child("active_exams").child(userId).child("status").setValue("force_submitted")
        logCheating(userId, "FORCE_SUBMITTED_BY_ADMIN")
    }

    /**
     * Fungsi admin untuk menyimpan hasil ujian secara manual
     * @param userId ID user
     * @param examId ID ujian
     * @param score Skor yang didapat
     * @param total Total soal
     */
    suspend fun saveExamResult(userId: String, examId: String, score: Int, total: Int) {
        Log.d(TAG, "saveExamResult: userId=$userId, examId=$examId, score=$score/$total")
        val percentage = if (total > 0) (score.toFloat() / total) * 100f else 0f
        val result = ExamResult(
            score = score,
            total = total,
            percentage = percentage,
            status = "selesai",
            timestamp = System.currentTimeMillis(),
            examId = examId
        )
        db.child("exam_results").child(userId).child(examId).setValue(result).await()
    }

    // ===================================================================
    // ========== ADMIN - GET ALL EXAM RESULTS ==========
    // ===================================================================

    /**
     * Fungsi untuk mengambil semua hasil ujian dari semua user
     * @return Map<userId, Map<examId, ExamResult>>
     */
    suspend fun getAllExamResults(): Map<String, Map<String, ExamResult>> {
        return try {
            Log.d(TAG, "getAllExamResults: fetching all results")
            val snapshot = db.child("exam_results").get().await()
            val allResults = mutableMapOf<String, Map<String, ExamResult>>()

            if (snapshot.exists()) {
                snapshot.children.forEach { userSnapshot ->
                    val userId = userSnapshot.key ?: ""
                    val results = mutableMapOf<String, ExamResult>()

                    userSnapshot.children.forEach { examSnapshot ->
                        val examId = examSnapshot.key ?: ""
                        val score = examSnapshot.child("score").getValue(Int::class.java) ?: 0
                        val total = examSnapshot.child("total").getValue(Int::class.java) ?: 0
                        val percentage = examSnapshot.child("percentage").getValue(Float::class.java) ?: 0f
                        val status = examSnapshot.child("status").getValue(String::class.java) ?: ""
                        val timestamp = examSnapshot.child("timestamp").getValue(Long::class.java) ?: 0L

                        results[examId] = ExamResult(
                            score = score,
                            total = total,
                            percentage = percentage,
                            status = status,
                            timestamp = timestamp,
                            examId = examId
                        )
                    }
                    allResults[userId] = results
                }
            }
            Log.d(TAG, "getAllExamResults: found ${allResults.size} users")
            allResults
        } catch (e: Exception) {
            Log.e(TAG, "getAllExamResults error", e)
            emptyMap()
        }
    }

}