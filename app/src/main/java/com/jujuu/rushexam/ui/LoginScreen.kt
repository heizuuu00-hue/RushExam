package com.jujuu.rushexam.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.jujuu.rushexam.data.User
import com.jujuu.rushexam.viewmodel.AuthViewModel

/**
 * LoginScreen - Halaman login dan registrasi
 *
 * FITUR:
 * 1. Login dengan email & password
 * 2. Registrasi dengan NIM + email + password
 * 3. Password tersembunyi (PasswordVisualTransformation)
 * 4. Validasi input (NIM wajib saat register)
 * 5. Loading state di tombol
 * 6. Error message jika login/register gagal
 * 7. Session Timeout: Reset timer setiap ada aktivitas
 * 8. Password kuat: Minimal 8 karakter, huruf besar/kecil/angka
 */
@Composable
fun LoginScreen(
    onLoginSuccess: (role: String, uid: String, user: User) -> Unit,
    authViewModel: AuthViewModel = viewModel()
) {
    // State mode form: true = Login, false = Daftar
    var isLogin by remember { mutableStateOf(true) }

    // State input form
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var nim by remember { mutableStateOf("") }

    // State UI
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    // Validasi password (untuk feedback saat register)
    var passwordError by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // =====================================================
        // HEADER
        // =====================================================
        Text(
            text = "RushExam",
            style = MaterialTheme.typography.headlineLarge
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = if (isLogin) "Login untuk melanjutkan" else "Daftar dengan NIM kamu",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(40.dp))

        // =====================================================
        // FIELD NIM (hanya saat register)
        // =====================================================
        if (!isLogin) {
            OutlinedTextField(
                value = nim,
                onValueChange = { nim = it },
                label = { Text("NIM") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                isError = errorMessage?.contains("NIM") == true
            )
            Spacer(modifier = Modifier.height(16.dp))
        }

        // =====================================================
        // FIELD EMAIL
        // =====================================================
        OutlinedTextField(
            value = email,
            onValueChange = {
                email = it
                // Reset session timer saat user mengetik
                authViewModel.resetSessionTimer()
            },
            label = { Text("Email") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            isError = errorMessage?.contains("email", ignoreCase = true) == true
        )

        Spacer(modifier = Modifier.height(16.dp))

        // =====================================================
        // FIELD PASSWORD
        // =====================================================
        OutlinedTextField(
            value = password,
            onValueChange = {
                password = it
                // Reset session timer saat user mengetik
                authViewModel.resetSessionTimer()

                // Validasi password saat register
                if (!isLogin) {
                    passwordError = when {
                        it.length < 8 -> "Minimal 8 karakter"
                        !it.any { it.isUpperCase() } -> "Harus ada huruf besar"
                        !it.any { it.isLowerCase() } -> "Harus ada huruf kecil"
                        !it.any { it.isDigit() } -> "Harus ada angka"
                        else -> null
                    }
                }
            },
            label = { Text("Password") },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            isError = passwordError != null || errorMessage?.contains("password", ignoreCase = true) == true,
            supportingText = {
                if (!isLogin && password.isNotEmpty()) {
                    Text(
                        text = passwordError ?: "✅ Password kuat",
                        color = if (passwordError == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        )

        Spacer(modifier = Modifier.height(24.dp))

        // =====================================================
        // ERROR MESSAGE
        // =====================================================
        if (errorMessage != null) {
            Text(
                text = errorMessage!!,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(modifier = Modifier.height(8.dp))
        }

        // =====================================================
        // TOMBOL LOGIN / DAFTAR
        // =====================================================
        Button(
            onClick = {
                isLoading = true
                errorMessage = null

                // Reset session timer saat klik tombol
                authViewModel.resetSessionTimer()

                if (isLogin) {
                    // ===== LOGIN =====
                    authViewModel.login(email, password) { result ->
                        isLoading = false
                        result.onSuccess { user ->
                            onLoginSuccess(user.role, user.id, user)
                        }.onFailure {
                            errorMessage = "Email atau password salah"
                        }
                    }
                } else {
                    // ===== REGISTER =====
                    if (nim.isBlank()) {
                        isLoading = false
                        errorMessage = "NIM wajib diisi"
                        return@Button
                    }

                    // Cek password strength sebelum register
                    if (!authViewModel.isPasswordStrong(password)) {
                        isLoading = false
                        errorMessage = "Password harus minimal 8 karakter, mengandung huruf besar, huruf kecil, dan angka"
                        return@Button
                    }

                    authViewModel.register(email, password, nim) { result ->
                        isLoading = false
                        result.onSuccess { user ->
                            onLoginSuccess(user.role, user.id, user)
                        }.onFailure {
                            errorMessage = it.message ?: "Registrasi gagal"
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = !isLoading &&
                    email.isNotBlank() &&
                    password.isNotBlank() &&
                    (!isLogin || nim.isBlank() || nim.isNotBlank()) &&
                    (isLogin || passwordError == null)
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = MaterialTheme.colorScheme.onPrimary
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(if (isLogin) "Login" else "Daftar")
        }

        Spacer(modifier = Modifier.height(16.dp))

        // =====================================================
        // SWITCH MODE (Login ↔ Register)
        // =====================================================
        TextButton(
            onClick = {
                isLogin = !isLogin
                errorMessage = null
                passwordError = null
                // Reset session timer saat ganti mode
                authViewModel.resetSessionTimer()
            }
        ) {
            Text(if (isLogin) "Belum punya akun? Daftar" else "Sudah punya akun? Login")
        }
    }
}