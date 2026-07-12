package com.jujuu.rushexam.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.jujuu.rushexam.viewmodel.AdminViewModel

// Dashboard Admin: Live Monitoring (peserta aktif) & Rekap Hasil (semua nilai)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminDashboardScreen(
    onLogout: () -> Unit,
    adminViewModel: AdminViewModel = viewModel()
) {
    val activeUsers by adminViewModel.activeUsers.collectAsState()
    val allResults by adminViewModel.allResults.collectAsState()
    val errorMessage by adminViewModel.errorMessage.collectAsState()

    var selectedTab by remember { mutableStateOf(0) }
    val tabs = listOf("Live Monitoring", "Rekap Hasil")

    // Snackbar = notifikasi kecil di bawah layar untuk pesan error/konfirmasi
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(errorMessage) {
        errorMessage?.let {
            snackbarHostState.showSnackbar(it)
            adminViewModel.clearError()
        }
    }

    // Scaffold = kerangka layout Material Design (TopBar, konten, Snackbar)
    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Admin Dashboard", style = MaterialTheme.typography.headlineSmall) },
                actions = {
                    Button(onClick = onLogout, modifier = Modifier.padding(end = 8.dp)) {
                        Text("Logout")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                )
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            TabRow(selectedTabIndex = selectedTab) {
                tabs.forEachIndexed { index, title ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        text = { Text(title) }
                    )
                }
            }

            when (selectedTab) {
                0 -> LiveMonitoringTab(
                    activeUsers = activeUsers,
                    onForceSubmit = { adminViewModel.forceSubmit(it) }
                )
                1 -> RekapHasilTab(allResults = allResults)
            }
        }
    }
}

// Tab Live Monitoring: melihat peserta yang sedang ujian realtime
@Composable
private fun LiveMonitoringTab(
    activeUsers: List<com.jujuu.rushexam.data.ExamSession>,
    onForceSubmit: (userId: String) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        // Header jumlah peserta aktif
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Peserta Aktif", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Card {
                Text(
                    text = "${activeUsers.count { it.status == "active" }} Aktif",
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        HorizontalDivider()

        // LazyColumn = daftar scroll hemat memori (render sesuai visible)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (activeUsers.isEmpty()) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Tidak ada peserta aktif", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            items(activeUsers) { session ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    elevation = CardDefaults.cardElevation(4.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("ID: ${session.userId.take(8)}...", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)

                            // Badge status (warna berbeda tiap status)
                            val (badgeColor, badgeText) = when (session.status) {
                                "active" -> Pair(MaterialTheme.colorScheme.primaryContainer, "🟢 Aktif")
                                "submitted" -> Pair(MaterialTheme.colorScheme.secondaryContainer, "✅ Selesai")
                                "auto_submitted" -> Pair(MaterialTheme.colorScheme.errorContainer, "⚠️ Auto-Submit")
                                "force_submitted" -> Pair(MaterialTheme.colorScheme.errorContainer, "🔴 Force Submit")
                                else -> Pair(MaterialTheme.colorScheme.surfaceVariant, session.status)
                            }
                            Surface(color = badgeColor, shape = MaterialTheme.shapes.small) {
                                Text(badgeText, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        Text("Exam: ${session.examId}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Terjawab: ${session.answers.size} soal", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

                        // Tombol Force Submit (merah) hanya jika status active
                        if (session.status == "active") {
                            Spacer(modifier = Modifier.height(12.dp))
                            Button(
                                onClick = { onForceSubmit(session.userId) },
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Force Submit")
                            }
                        }
                    }
                }
            }
        }
    }
}

// Tab Rekap Hasil: semua nilai seluruh peserta
@Composable
private fun RekapHasilTab(
    allResults: Map<String, Map<String, com.jujuu.rushexam.data.ExamResult>>
) {
    if (allResults.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
            Text("Belum ada hasil ujian", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Rekap Nilai Peserta", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 4.dp))
        }

        allResults.forEach { (userId, results) ->
            item {
                Card(modifier = Modifier.fillMaxWidth(), elevation = CardDefaults.cardElevation(4.dp)) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("User: ${userId.take(8)}...", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(8.dp))
                        HorizontalDivider()
                        Spacer(modifier = Modifier.height(8.dp))

                        results.forEach { (examId, result) ->
                            val passed = result.percentage >= 60f  // Ambang batas lulus 60%
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(examId, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                    Text("${result.score}/${result.total} • ${"%.1f".format(result.percentage)}%", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                // Badge LULUS (hijau) / TIDAK LULUS (merah)
                                Surface(
                                    color = if (passed) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer,
                                    shape = MaterialTheme.shapes.small
                                ) {
                                    Text(
                                        text = if (passed) "LULUS" else "TIDAK LULUS",
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (passed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}