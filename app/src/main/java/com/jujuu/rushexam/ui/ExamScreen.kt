package com.jujuu.rushexam.ui

import android.app.Activity
import android.view.WindowManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.jujuu.rushexam.viewmodel.ParticipantViewModel

// Halaman ujian: menampilkan soal, timer, progress, dan deteksi kecurangan
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExamScreen(
    examId: String,
    userId: String,
    participantViewModel: ParticipantViewModel = viewModel(),
    onExamFinished: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val questions by participantViewModel.questions.collectAsState()
    val answers by participantViewModel.answers.collectAsState()
    val timeLeft by participantViewModel.timeLeft.collectAsState()
    val isSubmitted by participantViewModel.isSubmitted.collectAsState()
    val cheatDetected by participantViewModel.cheatDetected.collectAsState()
    val isLoading by participantViewModel.isLoading.collectAsState()
    val errorMessage by participantViewModel.errorMessage.collectAsState()

    var showSubmitDialog by remember { mutableStateOf(false) }
    var loadTriggered by remember { mutableStateOf(false) }

    // =====================================================
    // KEAMANAN: FLAG_SECURE - Mencegah screenshot & screen recording
    // =====================================================
    (context as? Activity)?.window?.setFlags(
        WindowManager.LayoutParams.FLAG_SECURE,
        WindowManager.LayoutParams.FLAG_SECURE
    )

    LaunchedEffect(Unit) {
        if (!loadTriggered && !isSubmitted) {
            loadTriggered = true
            participantViewModel.loadExam(examId, userId)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                if (!isSubmitted) {
                    participantViewModel.onAppExit()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    DisposableEffect(Unit) {
        val activity = context as? Activity
        val decorView = activity?.window?.decorView

        val onWindowFocusChangeListener = android.view.ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
            if (!hasFocus && !isSubmitted) {
                participantViewModel.onAppExit()
            }
        }

        decorView?.viewTreeObserver?.addOnWindowFocusChangeListener(onWindowFocusChangeListener)

        onDispose {
            decorView?.viewTreeObserver?.removeOnWindowFocusChangeListener(onWindowFocusChangeListener)
        }
    }

    LaunchedEffect(cheatDetected) {
        if (cheatDetected) {
            onExamFinished()
        }
    }

    LaunchedEffect(isSubmitted) {
        if (isSubmitted) {
            onExamFinished()
        }
    }

    if (showSubmitDialog) {
        val answeredCount = answers.size
        val totalCount = questions.size
        val unanswered = totalCount - answeredCount

        AlertDialog(
            onDismissRequest = { showSubmitDialog = false },
            title = { Text("Kumpulkan Ujian?") },
            text = {
                Column {
                    Text("Kamu sudah menjawab $answeredCount dari $totalCount soal.")
                    if (unanswered > 0) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "⚠️ $unanswered soal belum dijawab!",
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Setelah dikumpulkan, ujian tidak bisa diulang.")
                }
            },
            confirmButton = {
                Button(onClick = { showSubmitDialog = false; participantViewModel.submitExam() }) {
                    Text("Ya, Kumpulkan")
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showSubmitDialog = false }) {
                    Text("Kembali")
                }
            }
        )
    }

    if (isLoading) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator()
                Spacer(modifier = Modifier.height(16.dp))
                Text("Memuat soal...")
            }
        }
        return
    }

    errorMessage?.let { msg ->
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("❌ $msg", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = { if (!isLoading && !isSubmitted) participantViewModel.loadExam(examId, userId) },
                    enabled = !isLoading && !isSubmitted
                ) {
                    Text("Coba Lagi")
                }
            }
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        val timerColor = when {
            timeLeft < 60 -> MaterialTheme.colorScheme.errorContainer
            timeLeft < 300 -> MaterialTheme.colorScheme.tertiaryContainer
            else -> MaterialTheme.colorScheme.primaryContainer
        }

        Surface(modifier = Modifier.fillMaxWidth(), tonalElevation = 4.dp, color = timerColor) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("RushExam", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        text = "⏱ ${timeLeft / 60}:${String.format("%02d", timeLeft % 60)}",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (timeLeft < 60) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                val answeredCount = answers.size
                val totalCount = questions.size
                val progress = if (totalCount > 0) answeredCount.toFloat() / totalCount else 0f

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Terjawab: $answeredCount / $totalCount", style = MaterialTheme.typography.bodySmall)
                    Text("${(progress * 100).toInt()}%", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                }

                Spacer(modifier = Modifier.height(4.dp))

                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().height(6.dp),
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(vertical = 16.dp)
        ) {
            itemsIndexed(questions) { index, question ->
                val isAnswered = answers.containsKey(question.id)

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    elevation = CardDefaults.cardElevation(4.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isAnswered)
                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f)
                        else
                            MaterialTheme.colorScheme.surface
                    )
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text("Soal ${index + 1} dari ${questions.size}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            if (isAnswered) {
                                Text("✓ Terjawab", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        Text(question.text, style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(12.dp))

                        question.options.forEachIndexed { optIndex, option ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = answers[question.id] == optIndex,
                                    onClick = { participantViewModel.saveAnswer(question.id, optIndex) }
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(option, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }

            item {
                Button(
                    onClick = { showSubmitDialog = true },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Text("📤 Kumpulkan Ujian", modifier = Modifier.padding(8.dp), style = MaterialTheme.typography.titleMedium)
                }
            }

            item { Spacer(modifier = Modifier.height(32.dp)) }
        }
    }
}