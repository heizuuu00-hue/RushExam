package com.jujuu.rushexam

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.FirebaseDatabase
import com.jujuu.rushexam.data.User
import com.jujuu.rushexam.theme.RushExamTheme
import com.jujuu.rushexam.ui.AdminDashboardScreen
import com.jujuu.rushexam.ui.ExamScreen
import com.jujuu.rushexam.ui.LoginScreen
import com.jujuu.rushexam.ui.ResultScreen
import com.jujuu.rushexam.ui.ScheduleScreen
import com.jujuu.rushexam.viewmodel.AuthViewModel
import com.jujuu.rushexam.viewmodel.ParticipantViewModel
import kotlinx.coroutines.tasks.await

/**
 * MainActivity - Entry point aplikasi RushExam
 *
 * FITUR:
 * 1. FLAG_SECURE - Mencegah screenshot & screen recording di seluruh aplikasi
 * 2. Navigation - Mengelola navigasi antar screen (Login, Schedule, Exam, Result, Admin)
 * 3. Authentication - Cek status login user
 * 4. Role-based routing - Admin vs Mahasiswa
 * 5. Session Timeout - Reset timer setiap ada aktivitas user
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // =====================================================
        // KEAMANAN: FLAG_SECURE - Mencegah screenshot & screen recording
        // =====================================================
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )

        // Set konten UI dengan Jetpack Compose
        setContent {
            RushExamTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    RushExamApp()
                }
            }
        }
    }
}

/**
 * RushExamApp - Composable utama aplikasi
 *
 * ALUR NAVIGASI:
 * 1. Cek status login → jika sudah login → Loading Screen
 * 2. Loading Screen → ambil data user dari Firebase
 * 3. Tentukan role → Admin → Admin Dashboard / Mahasiswa → Schedule Screen
 * 4. Navigasi antar screen: Login ↔ Schedule ↔ Exam ↔ Result
 * 5. Session Timeout: Reset timer setiap kali pindah screen
 */
@Composable
fun RushExamApp() {
    // NavController untuk navigasi antar screen
    val navController = rememberNavController()
    // ViewModel untuk autentikasi
    val authViewModel: AuthViewModel = viewModel()
    // ViewModel untuk peserta ujian
    val participantViewModel: ParticipantViewModel = viewModel()
    // Cek status login
    val isLoggedIn = FirebaseAuth.getInstance().currentUser != null
    // Start destination: loading jika sudah login, login jika belum
    val startDestination = if (isLoggedIn) "loading" else "login"
    // Container navigasi utama
    NavHost(
        navController = navController,
        startDestination = startDestination
    ) {

        // ============================================================
        // 1. LOADING SCREEN
        // ============================================================
        composable("loading") {
            LaunchedEffect(Unit) {
                val uid = FirebaseAuth.getInstance().currentUser?.uid

                if (uid == null) {
                    navController.navigate("login") {
                        popUpTo("loading") { inclusive = true }
                    }
                    return@LaunchedEffect
                }

                try {
                    val snapshot = FirebaseDatabase
                        .getInstance("https://rushexam-default-rtdb.asia-southeast1.firebasedatabase.app")
                        .reference
                        .child("users")
                        .child(uid)
                        .get()
                        .await()

                    val user = snapshot.getValue(User::class.java)

                    if (user == null) {
                        FirebaseAuth.getInstance().signOut()
                        navController.navigate("login") {
                            popUpTo("loading") { inclusive = true }
                        }
                        return@LaunchedEffect
                    }

                    authViewModel.setCurrentUser(user)
                    authViewModel.resetSessionTimer()

                    if (user.role == "admin") {
                        navController.navigate("admin") {
                            popUpTo("loading") { inclusive = true }
                        }
                    } else {
                        participantViewModel.loadExamResults(uid)
                        navController.navigate("schedule") {
                            popUpTo("loading") { inclusive = true }
                        }
                    }

                } catch (_: Exception) {
                    FirebaseAuth.getInstance().signOut()
                    navController.navigate("login") {
                        popUpTo("loading") { inclusive = true }
                    }
                }
            }

            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        }

        // ============================================================
        // 2. LOGIN SCREEN
        // ============================================================
        composable("login") {
            authViewModel.resetSessionTimer()

            LoginScreen(
                onLoginSuccess = { role, uid, user ->
                    authViewModel.setCurrentUser(user)
                    authViewModel.resetSessionTimer()

                    if (role == "admin") {
                        navController.navigate("admin") {
                            popUpTo("login") { inclusive = true }
                        }
                    } else {
                        participantViewModel.loadExamResults(uid)
                        navController.navigate("schedule") {
                            popUpTo("login") { inclusive = true }
                        }
                    }
                }
            )
        }

        // ============================================================
        // 3. ADMIN DASHBOARD
        // ============================================================
        composable("admin") {
            authViewModel.resetSessionTimer()

            AdminDashboardScreen(
                onLogout = {
                    authViewModel.logout()
                    navController.navigate("login") {
                        popUpTo(0) { inclusive = true }
                    }
                }
            )
        }

        // ============================================================
        // 4. SCHEDULE SCREEN
        // ============================================================
        composable("schedule") {
            authViewModel.resetSessionTimer()

            val user by authViewModel.currentUser.collectAsState()
            val examResults by participantViewModel.examResults.collectAsState()

            val currentUser = user

            if (currentUser == null) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
                return@composable
            }

            ScheduleScreen(
                user = currentUser,
                examResults = examResults,
                onMulaiUjian = { examId, mataKuliah ->
                    val encoded = java.net.URLEncoder.encode(mataKuliah, "UTF-8")
                    navController.navigate("exam/$examId/$encoded")
                },
                onLogout = {
                    authViewModel.logout()
                    navController.navigate("login") {
                        popUpTo(0) { inclusive = true }
                    }
                }
            )
        }

        // ============================================================
        // 5. EXAM SCREEN
        // ============================================================
        composable("exam/{examId}/{mataKuliah}") { backStackEntry ->
            authViewModel.resetSessionTimer()

            val examId = backStackEntry.arguments?.getString("examId") ?: ""
            val mataKuliah = java.net.URLDecoder.decode(
                backStackEntry.arguments?.getString("mataKuliah") ?: "",
                "UTF-8"
            )
            val userId = FirebaseAuth.getInstance().currentUser?.uid ?: ""

            if (userId.isEmpty()) {
                navController.navigate("login") {
                    popUpTo(0) { inclusive = true }
                }
                return@composable
            }

            ExamScreen(
                examId = examId,
                userId = userId,
                participantViewModel = participantViewModel,
                onExamFinished = {
                    val encoded = java.net.URLEncoder.encode(mataKuliah, "UTF-8")
                    navController.navigate("result/$encoded") {
                        popUpTo("exam/$examId/$encoded") { inclusive = true }
                    }
                }
            )
        }

        // ============================================================
        // 6. RESULT SCREEN
        // ============================================================
        composable("result/{mataKuliah}") { backStackEntry ->
            authViewModel.resetSessionTimer()

            val mataKuliah = java.net.URLDecoder.decode(
                backStackEntry.arguments?.getString("mataKuliah") ?: "",
                "UTF-8"
            )

            val examResult by participantViewModel.examResult.collectAsState()
            val result = examResult

            if (result == null) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
                return@composable
            }

            ResultScreen(
                score = result.score,
                total = result.total,
                percentage = result.percentage,
                mataKuliah = mataKuliah,
                onLogout = {
                    navController.navigate("schedule") {
                        popUpTo("result/{mataKuliah}") { inclusive = true }
                    }
                }
            )
        }
    }
}