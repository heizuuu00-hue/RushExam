package com.jujuu.rushexam.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.jujuu.rushexam.viewmodel.AuthViewModel
import androidx.lifecycle.viewmodel.compose.viewModel

@Composable
// Layar yang menampilkan hasil ujian peserta setelah selesai mengerjakan
fun ResultScreen(
    score: Int, // Jumlah jawaban benar
    total: Int, // Total jumlah soal
    percentage: Float, // Persentase nilai (score/total * 100)
    mataKuliah: String, // Nama mata kuliah/ujian yang dikerjakan
    onLogout: () -> Unit, // ini akan navigasi ke ScheduleScreen
    authViewModel: AuthViewModel = viewModel() // ViewModel auth (disediakan tapi tidak dipakai langsung di sini)
) {
    // Menentukan status lulus berdasarkan ambang batas 60%
    val passed = percentage >= 60f

    // Countdown untuk kembali ke ScheduleScreen (bukan logout)
    // State hitung mundur, dimulai dari 10 detik
    var countdown by remember { mutableStateOf(10) }
    // Efek yang berjalan sekali saat layar muncul, untuk menjalankan countdown otomatis
    LaunchedEffect(Unit) {
        while (countdown > 0) {
            kotlinx.coroutines.delay(1000) // Tunggu 1 detik setiap iterasi
            countdown-- // Kurangi hitungan tiap detik
        }
        // Setelah countdown selesai, panggil onLogout yang akan navigasi ke ScheduleScreen
        onLogout()
    }

    // Animasi progress bar
    // Membuat nilai progress bar berubah secara halus (animasi) menuju nilai persentase asli
    val animatedProgress by animateFloatAsState(
        targetValue = percentage / 100f,
        animationSpec = tween(durationMillis = 1000, easing = EaseOut), // Animasi 1 detik dengan efek melambat di akhir
        label = "progressAnim"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = if (passed) "🎉 Selamat!" else "😔 Belum Lulus", // Judul berubah sesuai lulus/tidak
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = mataKuliah,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(32.dp))

        // Kartu utama berisi ringkasan nilai ujian
        Card(
            modifier = Modifier.fillMaxWidth(),
            elevation = CardDefaults.cardElevation(8.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Nilai Kamu",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = "$score / $total", // Skor besar sebagai fokus utama tampilan
                    fontSize = 56.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (passed) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.error
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "${"%.1f".format(percentage)}%", // Persentase dengan 1 angka desimal
                    style = MaterialTheme.typography.headlineSmall,
                    color = if (passed) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.error
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Progress bar dengan animasi mengisi sesuai persentase nilai
                LinearProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(12.dp),
                    color = if (passed) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.error
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Badge status LULUS/TIDAK LULUS dengan warna sesuai hasil
                Surface(
                    color = if (passed) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.errorContainer,
                    shape = MaterialTheme.shapes.medium
                ) {
                    Text(
                        text = if (passed) "LULUS ✓" else "TIDAK LULUS ✗",
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                HorizontalDivider() // Pemisah antara ringkasan utama dan rincian benar/salah

                Spacer(modifier = Modifier.height(12.dp))

                // Baris rincian: jumlah benar, salah, dan total soal berdampingan
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "$score",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Benar",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    VerticalDivider(modifier = Modifier.height(40.dp)) // Garis pemisah vertikal antar kolom
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "${total - score}", // Jumlah soal salah dihitung dari total dikurangi skor benar
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.error
                        )
                        Text(
                            text = "Salah",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    VerticalDivider(modifier = Modifier.height(40.dp))
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "$total",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Total",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(32.dp))

        Text(
            text = "Kembali ke jadwal dalam $countdown detik...", // Menampilkan sisa waktu countdown ke user
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(16.dp))

        Button(
            onClick = onLogout, // akan kembali ke ScheduleScreen // Tombol manual buat langsung kembali tanpa nunggu countdown
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Kembali ke Jadwal")
        }
    }
}