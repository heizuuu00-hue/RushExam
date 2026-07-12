package com.jujuu.rushexam.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.jujuu.rushexam.data.ExamResult
import com.jujuu.rushexam.data.User
import com.jujuu.rushexam.viewmodel.ParticipantViewModel
import kotlinx.coroutines.launch
import java.util.Calendar
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.Date

// Data class untuk menyimpan informasi jadwal (hari, tanggal, matkul, jam mulai & selesai)
data class JadwalItem(
    val hari: String,
    val tanggal: String,
    val mataKuliah: List<Pair<String, String>>,
    val jamMulai: String,
    val jamSelesai: String
)

// Enum status ujian: tersedia, bukan hari ini, belum mulai, sudah habis, sudah dikerjakan
enum class ExamStatus {
    AVAILABLE,
    NOT_TODAY,
    NOT_STARTED,
    EXPIRED,
    ALREADY_DONE
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleScreen(
    user: User,                                               // Data user yang login
    examResults: Map<String, ExamResult>,                     // Hasil ujian user
    onMulaiUjian: (examId: String, mataKuliah: String) -> Unit, // Callback mulai ujian
    onLogout: () -> Unit,                                     // Callback logout
    participantViewModel: ParticipantViewModel = viewModel()  // ViewModel peserta
) {
    // State drawer navigasi (terbuka/tertutup)
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val errorMessage by participantViewModel.errorMessage.collectAsState()

    // Snackbar = notifikasi kecil di bawah layar untuk error
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(errorMessage) {
        errorMessage?.let {
            snackbarHostState.showSnackbar(it)
            participantViewModel.clearError()
        }
    }

    // ========== FUNGSI-FUNGSI ==========

    // Menghitung tanggal dari nama hari (Senin, Selasa, Rabu, Kamis) di minggu ini
    fun getTanggalForHari(hari: String): String {
        val calendar = Calendar.getInstance()
        val currentDay = calendar.get(Calendar.DAY_OF_WEEK)

        val targetDay = when (hari) {
            "Senin" -> Calendar.MONDAY
            "Selasa" -> Calendar.TUESDAY
            "Rabu" -> Calendar.WEDNESDAY
            "Kamis" -> Calendar.THURSDAY
            else -> Calendar.MONDAY
        }

        var diff = targetDay - currentDay
        if (diff < 0) diff += 7

        calendar.add(Calendar.DAY_OF_YEAR, diff)

        val dateFormat = SimpleDateFormat("dd-MM-yyyy", Locale.getDefault())
        return dateFormat.format(calendar.time)
    }

    // Konversi string waktu HH:mm ke total menit (untuk perbandingan)
    fun parseTime(time: String): Int {
        val parts = time.split(":")
        return parts[0].toInt() * 60 + parts[1].toInt()
    }

    // Mendapatkan tanggal hari ini dalam format dd-MM-yyyy
    fun getTanggalHariIni(): String {
        val dateFormat = SimpleDateFormat("dd-MM-yyyy", Locale.getDefault())
        return dateFormat.format(Date())
    }

    // ========== JADWAL UJIAN ==========
    // 1 hari = 1 mata kuliah (sesuai JSON)
    val jadwal = remember {
        listOf(
            // SENIN: Pemrograman Mobile (08:00 - 10:00)
            JadwalItem(
                hari = "Senin",
                tanggal = getTanggalForHari("Senin"),
                mataKuliah = listOf(Pair("Pemrograman Mobile", "senin_pm")),
                jamMulai = "00:00",
                jamSelesai = "10:00"
            ),
            // SELASA: Algoritma & Struktur Data (10:00 - 12:00)
            JadwalItem(
                hari = "Selasa",
                tanggal = getTanggalForHari("Selasa"),
                mataKuliah = listOf(Pair("Algoritma & Struktur Data", "selasa_algo")),
                jamMulai = "10:00",
                jamSelesai = "12:00"
            ),
            // RABU: Rekayasa Perangkat Lunak (05:00 - 09:00) [untuk demo/testing]
            JadwalItem(
                hari = "Rabu",
                tanggal = getTanggalForHari("Rabu"),
                mataKuliah = listOf(Pair("Rekayasa Perangkat Lunak", "rabu_rpl")),
                jamMulai = "05:00",
                jamSelesai = "10:00"
            ),
            // KAMIS: Kecerdasan Buatan (15:00 - 17:00)
            JadwalItem(
                hari = "Kamis",
                tanggal = getTanggalForHari("Kamis"),
                mataKuliah = listOf(Pair("Kecerdasan Buatan", "kamis_ai")),
                jamMulai = "15:00",
                jamSelesai = "17:00"
            )
        )
    }

    // ========== CEK STATUS UJIAN ==========
    // Mengecek: tanggal, jam, dan riwayat pengerjaan
    fun checkExamAvailability(jadwalItem: JadwalItem, mataKuliah: Pair<String, String>): ExamStatus {
        val currentDateStr = getTanggalHariIni()
        val currentTimeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())

        // 1. Cek tanggal
        if (currentDateStr != jadwalItem.tanggal) {
            return ExamStatus.NOT_TODAY
        }

        // 2. Cek jam
        val startTime = parseTime(jadwalItem.jamMulai)
        val endTime = parseTime(jadwalItem.jamSelesai)
        val currentTimeMinutes = parseTime(currentTimeStr)

        if (currentTimeMinutes < startTime) {
            return ExamStatus.NOT_STARTED
        }

        if (currentTimeMinutes > endTime) {
            return ExamStatus.EXPIRED
        }

        // 3. Cek riwayat (sudah pernah ujian?)
        val examResult = examResults[mataKuliah.second]
        if (examResult != null) {
            return ExamStatus.ALREADY_DONE
        }

        return ExamStatus.AVAILABLE
    }

    // ========== HANDLE MULAI UJIAN ==========
    // Validasi dan navigasi ke ExamScreen
    fun handleMulaiUjian(jadwalItem: JadwalItem, mataKuliah: Pair<String, String>) {
        val status = checkExamAvailability(jadwalItem, mataKuliah)

        when (status) {
            ExamStatus.AVAILABLE -> {
                // Set userId ke ViewModel sebelum validasi
                participantViewModel.setCurrentUserId(user.id)

                // Validasi akses dari server
                participantViewModel.validateExamAccess(mataKuliah.second) { isValid ->
                    if (isValid) {
                        onMulaiUjian(mataKuliah.second, mataKuliah.first)
                    } else {
                        participantViewModel.setErrorMessage("Akses ditolak: Ujian tidak tersedia")
                    }
                }
            }
            ExamStatus.NOT_TODAY -> {
                participantViewModel.setErrorMessage("⚠️ Ujian hanya bisa diakses pada tanggal yang ditentukan")
            }
            ExamStatus.NOT_STARTED -> {
                participantViewModel.setErrorMessage("⏰ Ujian belum dimulai. Tunggu jam ${jadwalItem.jamMulai}")
            }
            ExamStatus.EXPIRED -> {
                participantViewModel.setErrorMessage("⏰ Waktu ujian telah berakhir")
            }
            ExamStatus.ALREADY_DONE -> {
                participantViewModel.setErrorMessage("✅ Kamu sudah mengikuti ujian ini")
            }
        }
    }

    // ========== UI ==========

    // Menentukan hari ini dalam bahasa Indonesia
    val hariIni = remember {
        when (Calendar.getInstance().get(Calendar.DAY_OF_WEEK)) {
            Calendar.MONDAY -> "Senin"
            Calendar.TUESDAY -> "Selasa"
            Calendar.WEDNESDAY -> "Rabu"
            Calendar.THURSDAY -> "Kamis"
            else -> null
        }
    }

    // =====================================================
    // DRAWER NAVIGASI (dari samping kiri)
    // =====================================================
    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(modifier = Modifier.width(280.dp)) {
                Spacer(modifier = Modifier.height(32.dp))

                // Avatar user
                Box(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        modifier = Modifier.size(80.dp),
                        shape = MaterialTheme.shapes.extraLarge,
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Nama user
                Text(
                    text = user.nama,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )

                Spacer(modifier = Modifier.height(24.dp))
                HorizontalDivider()
                Spacer(modifier = Modifier.height(16.dp))

                // NIM
                Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                    Text("NIM", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(user.nim.ifBlank { "-" }, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Kelas
                Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                    Text("Kelas", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(user.kelas.ifBlank { "-" }, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Email
                Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                    Text("Email", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(user.email.ifBlank { "-" }, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                }

                Spacer(modifier = Modifier.weight(1f))
                HorizontalDivider()

                // Tombol Logout (warna merah)
                NavigationDrawerItem(
                    label = { Text("Logout", color = MaterialTheme.colorScheme.error) },
                    selected = false,
                    onClick = {
                        scope.launch { drawerState.close() }
                        onLogout()
                    },
                    modifier = Modifier.padding(8.dp)
                )

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    ) {
        // =====================================================
        // MAIN UI (Scaffold)
        // =====================================================
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = { Text("RushExam") },
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(Icons.Default.Menu, contentDescription = "Menu")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    )
                )
            }
        ) { paddingValues ->
            Column(modifier = Modifier.fillMaxSize().padding(paddingValues)) {

                // Banner hari ini (warna beda jika ada ujian)
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = if (hariIni != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                ) {
                    val dateFormat = SimpleDateFormat("dd MMMM yyyy", Locale("id", "ID"))
                    val tanggalNow = dateFormat.format(Date())

                    Text(
                        text = if (hariIni != null) "📅 $hariIni, $tanggalNow"
                        else "📅 Tidak ada ujian (Jumat–Minggu)",
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                // Daftar jadwal (LazyColumn = scroll hemat memori)
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Header
                    item {
                        Text("Jadwal Kuliah & Ujian", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 4.dp))
                        Text("⚠️ Ujian hanya bisa diakses pada tanggal & jam yang ditentukan", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 4.dp))
                    }

                    // Loop setiap jadwal
                    items(jadwal) { jadwalItem ->
                        val isHariIni = jadwalItem.hari == hariIni
                        val mataKuliah = jadwalItem.mataKuliah.first()

                        // Card jadwal (warna beda jika hari ini)
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            elevation = CardDefaults.cardElevation(if (isHariIni) 6.dp else 2.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isHariIni) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface
                            )
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                // Header hari & tanggal
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column {
                                        Text("${jadwalItem.hari} - ${mataKuliah.first}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        Text(jadwalItem.tanggal, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (isHariIni) {
                                        Surface(color = MaterialTheme.colorScheme.secondary, shape = MaterialTheme.shapes.small) {
                                            Text("Hari Ini", modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp), color = MaterialTheme.colorScheme.onSecondary, style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(12.dp))

                                // Status ujian
                                val status = checkExamAvailability(jadwalItem, mataKuliah)
                                val examResult = examResults[mataKuliah.second]
                                val sudahSelesai = examResult != null

                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    // Kolom kiri: jam & status
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("⏰ ${jadwalItem.jamMulai} - ${jadwalItem.jamSelesai}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                                        // Status badge
                                        when (status) {
                                            ExamStatus.AVAILABLE -> Text("🟢 Tersedia", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                            ExamStatus.NOT_TODAY -> Text("📅 Bukan hari ini", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                            ExamStatus.NOT_STARTED -> Text("⏳ Belum dimulai", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
                                            ExamStatus.EXPIRED -> Text("⌛ Waktu habis", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                            ExamStatus.ALREADY_DONE -> {
                                                if (examResult != null) {
                                                    Text("✅ Nilai: ${examResult.score}/${examResult.total} (${"%.1f".format(examResult.percentage)}%)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                                                } else {
                                                    Text("✅ Selesai", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                                }
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.width(8.dp))

                                    // Tombol aksi
                                    when {
                                        sudahSelesai -> {
                                            Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.small) {
                                                Text("Selesai ✓", modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                        status == ExamStatus.AVAILABLE -> {
                                            Button(
                                                onClick = { handleMulaiUjian(jadwalItem, mataKuliah) },
                                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                                            ) {
                                                Text("Mulai")
                                            }
                                        }
                                        else -> {
                                            Button(
                                                onClick = { handleMulaiUjian(jadwalItem, mataKuliah) },
                                                enabled = false,
                                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.outline)
                                            ) {
                                                Text("Terkunci")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item { Spacer(modifier = Modifier.height(16.dp)) }
                }
            }
        }
    }
}