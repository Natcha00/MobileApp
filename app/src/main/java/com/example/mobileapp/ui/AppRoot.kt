package com.example.mobileapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.Button
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private object Routes {
    const val Login = "login"
    const val Booking = "booking"
    const val SwimmingReservations = "swimming_reservations"
    const val Account = "account"
    const val Profile = "profile"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppRoot() {
    var accessToken by remember { mutableStateOf(DEFAULT_ACCESS_TOKEN) }
    var refreshToken by remember { mutableStateOf(DEFAULT_REFRESH_TOKEN) }
    var authError by remember { mutableStateOf<String?>(null) }
    var meEmail by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    setGlobalAuthToken(accessToken)
    setGlobalRefreshToken(refreshToken)

    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route ?: if (accessToken.isBlank()) Routes.Login else Routes.Booking

    val title = when (currentRoute) {
        Routes.Login -> "Login"
        Routes.SwimmingReservations -> "Swimming Reservations"
        Routes.Account -> "Account"
        Routes.Profile -> "Profile"
        else -> "Booking"
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(title) },
                actions = {
                    if (currentRoute != Routes.Login) {
                        IconButton(onClick = { navController.navigate(Routes.Account) }) {
                            Icon(Icons.Default.AccountCircle, contentDescription = "Account")
                        }
                    }
                }
            )
        },
        bottomBar = {
            if (currentRoute != Routes.Profile && currentRoute != Routes.Login) {
                NavigationBar {
                    NavigationBarItem(
                        selected = currentRoute == Routes.Booking,
                        onClick = {
                            navController.navigate(Routes.Booking) {
                                popUpTo(navController.graph.startDestinationId)
                                launchSingleTop = true
                            }
                        },
                        icon = { Icon(Icons.Default.DateRange, contentDescription = "Booking") },
                        label = { Text("Booking") }
                    )
                    NavigationBarItem(
                        selected = currentRoute == Routes.SwimmingReservations,
                        onClick = {
                            navController.navigate(Routes.SwimmingReservations) {
                                launchSingleTop = true
                            }
                        },
                        icon = { Icon(Icons.Default.Person, contentDescription = "Swimming Reservations") },
                        label = { Text("Reservations") }
                    )
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = if (accessToken.isBlank()) Routes.Login else Routes.Booking,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(Routes.Login) {
                LoginScreen(
                    error = authError,
                    onLogin = { email, password ->
                        scope.launch {
                            authError = null
                            val result = authLogin(email, password)
                            if (result.accessToken.isNullOrBlank()) {
                                authError = result.error ?: "Login failed"
                            } else {
                                accessToken = result.accessToken
                                refreshToken = result.refreshToken ?: ""
                                setGlobalAuthToken(accessToken)
                                setGlobalRefreshToken(refreshToken)
                                navController.navigate(Routes.Booking) {
                                    popUpTo(Routes.Login) { inclusive = true }
                                }
                            }
                        }
                    },
                    onRegister = { first, last, email, pass, phone ->
                        scope.launch {
                            authError = authRegister(first, last, email, pass, phone)
                        }
                    },
                    onForgot = { email ->
                        scope.launch {
                            authError = authForgotPassword(email)
                        }
                    }
                )
            }
            composable(Routes.Booking) {
                WalkInWizardScreen()
            }
            composable(Routes.SwimmingReservations) {
                SwimmingReservationsScreen()
            }
            composable(Routes.Account) {
                AccountScreen(
                    meEmail = meEmail,
                    onGoProfile = { navController.navigate(Routes.Profile) },
                    onMe = {
                        scope.launch {
                            meEmail = authMe(accessToken)
                            if (meEmail == null) authError = "Fetch /me failed (try refresh token)"
                        }
                    },
                    onRefresh = {
                        scope.launch {
                            val newToken = authRefresh(refreshToken)
                            if (newToken == null) {
                                authError = "Refresh failed"
                            } else {
                                accessToken = newToken.first
                                refreshToken = newToken.second ?: refreshToken
                                setGlobalAuthToken(accessToken)
                                setGlobalRefreshToken(refreshToken)
                            }
                        }
                    },
                    onLogout = {
                        scope.launch {
                            authLogout()
                            accessToken = ""
                            refreshToken = ""
                            setGlobalAuthToken("")
                            setGlobalRefreshToken("")
                            navController.navigate(Routes.Login) {
                                popUpTo(0)
                            }
                        }
                    }
                )
            }
            composable(Routes.Profile) {
                ProfileScreen(accessToken = accessToken)
            }
        }
    }
}

@Composable
private fun AccountScreen(
    meEmail: String?,
    onGoProfile: () -> Unit,
    onMe: () -> Unit,
    onRefresh: () -> Unit,
    onLogout: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF7F4E8))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("บัญชีผู้ใช้", fontWeight = FontWeight.ExtraBold)
        if (!meEmail.isNullOrBlank()) {
            Text("me: $meEmail", color = Color(0x88000000))
        }
        Card(
            colors = CardDefaults.cardColors(containerColor = Color.White),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onGoProfile)
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Person, contentDescription = null)
                Text(
                    "ข้อมูลส่วนตัว",
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 12.dp),
                    fontWeight = FontWeight.SemiBold
                )
                Icon(Icons.Default.ChevronRight, contentDescription = null)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(onClick = onMe, modifier = Modifier.weight(1f)) { Text("GET /me") }
            Button(onClick = onRefresh, modifier = Modifier.weight(1f)) { Text("Refresh") }
        }
        Button(onClick = onLogout, modifier = Modifier.fillMaxWidth()) { Text("Logout") }
    }
}

@Composable
private fun ProfileScreen(accessToken: String) {
    val isPreview = LocalInspectionMode.current
    var firstName by remember { mutableStateOf("") }
    var lastName by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(accessToken) {
        if (isPreview) {
            firstName = "Pin"
            lastName = "Phapa"
            phone = "0812345678"
            email = "preview@example.com"
            address = "Bangkok"
            message = null
            return@LaunchedEffect
        }
        if (accessToken.isBlank()) return@LaunchedEffect
        loading = true
        val profileResult = accountGetProfile(accessToken)
        loading = false
        val profile = profileResult.profile
        if (profile == null) {
            message = profileResult.errorMessage ?: "โหลดโปรไฟล์ไม่สำเร็จ"
        } else {
            firstName = profile.firstName
            lastName = profile.lastName
            phone = profile.phoneNumber ?: ""
            email = profile.email ?: ""
            address = profile.address ?: ""
            message = null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF7F4E8))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("แก้ไขข้อมูลส่วนตัว", fontWeight = FontWeight.ExtraBold)
        if (loading) {
            Text("กำลังโหลด...", color = Color(0x88000000))
        }
        OutlinedTextField(value = firstName, onValueChange = { firstName = it }, label = { Text("ชื่อ") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = lastName, onValueChange = { lastName = it }, label = { Text("นามสกุล") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("เบอร์โทร") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = email, onValueChange = {}, label = { Text("อีเมล") }, enabled = false, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("ที่อยู่") }, modifier = Modifier.fillMaxWidth())
        Button(
            onClick = {
                if (accessToken.isBlank()) {
                    message = "ยังไม่ได้ login"
                    return@Button
                }
                scope.launch {
                    saving = true
                    val ok = accountPatchProfile(
                        accessToken = accessToken,
                        firstName = firstName,
                        lastName = lastName,
                        phoneNumber = phone,
                        address = address
                    )
                    saving = false
                    message = if (ok) "บันทึกแล้ว" else "บันทึกไม่สำเร็จ"
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (saving) "กำลังบันทึก..." else "บันทึกข้อมูล")
        }
        if (!message.isNullOrBlank()) {
            Text(message!!, color = if (message == "บันทึกแล้ว") Color(0xFF1B5E20) else Color.Red)
        }
    }
}

private data class AccountProfile(
    val id: Int,
    val code: String,
    val firstName: String,
    val lastName: String,
    val email: String?,
    val phoneNumber: String?,
    val address: String?,
    val profilePictureUrl: String?,
    val isEmailVerified: Boolean
)

private data class AccountProfileResult(
    val profile: AccountProfile?,
    val errorMessage: String?
)

private suspend fun accountGetProfile(accessToken: String): AccountProfileResult = withContext(Dispatchers.IO) {
    val conn = (URL("$AUTH_BASE/dog-owner/profile").openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        setRequestProperty("Accept", "application/json")
        setRequestProperty("Authorization", "Bearer $accessToken")
    }
    return@withContext try {
        val code = conn.responseCode
        if (code !in 200..299) {
            val message = when (code) {
                401 -> "401 Unauthorized: token invalid or expired"
                403 -> "403 Forbidden: DOG_OWNER role is required"
                404 -> "404 Not Found: ไม่พบข้อมูลโปรไฟล์"
                else -> "Fetch profile failed ($code)"
            }
            return@withContext AccountProfileResult(profile = null, errorMessage = message)
        }
        val body = conn.inputStream.bufferedReader().use { it.readText() }
        val json = JSONObject(body)
        AccountProfileResult(
            profile = AccountProfile(
            id = json.optInt("id", 0),
            code = json.optString("code", ""),
            firstName = json.optString("firstName", ""),
            lastName = json.optString("lastName", ""),
            email = json.optString("email", "").takeIf { it.isNotBlank() },
            phoneNumber = json.optString("phoneNumber", "").takeIf { it.isNotBlank() },
            address = json.optString("address", "").takeIf { it.isNotBlank() },
            profilePictureUrl = json.optString("profilePictureUrl", "").takeIf { it.isNotBlank() },
            isEmailVerified = json.optBoolean("isEmailVerified", false)
            ),
            errorMessage = null
        )
    } catch (_: Exception) {
        AccountProfileResult(profile = null, errorMessage = "Network error while loading profile")
    } finally {
        conn.disconnect()
    }
}

private suspend fun accountPatchProfile(
    accessToken: String,
    firstName: String,
    lastName: String,
    phoneNumber: String,
    address: String
): Boolean = withContext(Dispatchers.IO) {
    val payload = JSONObject().apply {
        put("firstName", firstName.trim())
        put("lastName", lastName.trim())
        put("phoneNumber", phoneNumber.trim())
        put("address", if (address.isBlank()) JSONObject.NULL else address.trim())
    }
    val conn = (URL("$AUTH_BASE/dog-owner/profile").openConnection() as HttpURLConnection).apply {
        requestMethod = "PATCH"
        doOutput = true
        setRequestProperty("Content-Type", "application/json")
        setRequestProperty("Accept", "application/json")
        setRequestProperty("Authorization", "Bearer $accessToken")
    }
    return@withContext try {
        conn.outputStream.bufferedWriter().use { it.write(payload.toString()) }
        conn.responseCode in 200..299
    } catch (_: Exception) {
        false
    } finally {
        conn.disconnect()
    }
}

@Composable
private fun LoginScreen(
    error: String?,
    onLogin: (String, String) -> Unit,
    onRegister: (String, String, String, String, String) -> Unit,
    onForgot: (String) -> Unit
) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var firstName by remember { mutableStateOf("") }
    var lastName by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF7F4E8))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Login", fontWeight = FontWeight.ExtraBold)
        OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text("Password") }, modifier = Modifier.fillMaxWidth())
        Button(onClick = { onLogin(email, password) }, modifier = Modifier.fillMaxWidth()) { Text("Login") }
        Button(onClick = { onForgot(email) }, modifier = Modifier.fillMaxWidth()) { Text("Forgot Password") }
        Text("Register", fontWeight = FontWeight.SemiBold)
        OutlinedTextField(value = firstName, onValueChange = { firstName = it }, label = { Text("First Name") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = lastName, onValueChange = { lastName = it }, label = { Text("Last Name") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone") }, modifier = Modifier.fillMaxWidth())
        Button(onClick = { onRegister(firstName, lastName, email, password, phone) }, modifier = Modifier.fillMaxWidth()) {
            Text("Register")
        }
        if (!error.isNullOrBlank()) {
            Text(error, color = Color.Red)
        }
    }
}

private const val AUTH_BASE = "http://10.0.2.2:8080"
private const val DEFAULT_ACCESS_TOKEN =
    "eyJhbGciOiJSUzI1NiIsInR5cCI6IkpXVCJ9.eyJpZCI6MjcsInJvbGUiOiJkb2dfb3duZXIiLCJpYXQiOjE3NzUwMzEzMDQsImV4cCI6MTc3NTAzMjIwNH0.rZv8VkJM_3UQKK8cFp6w5ZDo1h8kjScKtYqwYRLjJPTsgwGWhgkdbqXadyQjhJMvOCQssW6zhqC7ZghF1oXGBVER264rt8KCc3dCICa9zLrRodFyjzJ4gVkmK63cMMek9t5hRgBko_NC1nzVNY3-i2lZiy1gI8x05ucH6rMPAnvxnYPCFyJ7lJZ99SMxGshJIZf1YT1w05SDqztWETbSpVyu9K1S-o78f3t5tGGyFbK_FuH6FRp4ZOdbkXKPqZ_g_CVd54eNfNISKR55D6Gz3QM005tsN8ADTs83DHwXUzg2QRp2KYcHikeGaKCejrg4fKzpb73DFGjPRgjDHP8s9w"
private const val DEFAULT_REFRESH_TOKEN =
    "eyJhbGciOiJSUzI1NiIsInR5cCI6IkpXVCJ9.eyJpZCI6MjcsInJvbGUiOiJkb2dfb3duZXIiLCJpYXQiOjE3NzUwMzEzMDQsImV4cCI6MTc3NzYyMzMwNH0.I7928SEdntvLlOJS3MvdIodPq9dXTBM25Dc8bQgJzLnuPG69Zb2CXV_Y0erp8xroH-7NjuhegJxva_EYpZRptXa2ZJanSQ-qfeVmOGOC1LmdnWfA-gpTtBv6mqehFqbhKkV_SweKHLhcHLau8Imfw7m-FEg7Kxy-HWTyYP4D40HqoK-9Sw6y6awyNwwJYvqK6UFblGL35z-rK6PYXnCm9AFbBA2OjTgSrQFvf5mOVJH9GXsp9nYdgwg0SSA4bzcOK4s61-hKw813wU6DH8WbTtOqZLSLTOhezOIR2ii1IBRaWqfvZextPuIavn5FijQM0AyzfmYznJ56OGk8_RnxEQ"

private data class AuthLoginResult(
    val accessToken: String?,
    val refreshToken: String?,
    val error: String?
)

private suspend fun authLogin(email: String, password: String): AuthLoginResult = withContext(Dispatchers.IO) {
    if (email.trim().isBlank() || password.isBlank()) {
        return@withContext AuthLoginResult(null, null, "Please enter email and password")
    }
    val payload = JSONObject().apply {
        put("email", email.trim())
        put("password", password)
    }
    val conn = (URL("$AUTH_BASE/dog-owner/login").openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        doOutput = true
        setRequestProperty("Content-Type", "application/json")
        connectTimeout = 10000
        readTimeout = 10000
    }
    return@withContext try {
        conn.outputStream.bufferedWriter().use { it.write(payload.toString()) }
        val body = if (conn.responseCode in 200..299) {
            conn.inputStream.bufferedReader().use { it.readText() }
        } else {
            conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
        }
        if (conn.responseCode !in 200..299) {
            val msg = runCatching {
                val j = JSONObject(body)
                j.optString("message", j.optString("error", "Login failed (${conn.responseCode})"))
            }.getOrDefault("Login failed (${conn.responseCode})")
            return@withContext AuthLoginResult(null, null, msg)
        }
        val json = JSONObject(body)
        val access = json.optString("accessToken", "")
        if (access.isBlank()) {
            AuthLoginResult(null, null, "Login success response missing accessToken")
        } else {
            AuthLoginResult(access, json.optString("refreshToken", ""), null)
        }
    } catch (e: Exception) {
        AuthLoginResult(null, null, e.message ?: "Network error")
    } finally {
        conn.disconnect()
    }
}

private suspend fun authRegister(first: String, last: String, email: String, pass: String, phone: String): String? = withContext(Dispatchers.IO) {
    val payload = JSONObject().apply {
        put("firstName", first.trim())
        put("lastName", last.trim())
        put("email", email.trim())
        put("password", pass)
        put("phoneNumber", phone.trim())
    }
    val conn = (URL("$AUTH_BASE/dog-owner/register").openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        doOutput = true
        setRequestProperty("Content-Type", "application/json")
    }
    return@withContext try {
        conn.outputStream.bufferedWriter().use { it.write(payload.toString()) }
        if (conn.responseCode in 200..299) "Register success" else "Register failed (${conn.responseCode})"
    } catch (e: Exception) {
        e.message ?: "Register failed"
    } finally {
        conn.disconnect()
    }
}

private suspend fun authForgotPassword(email: String): String? = withContext(Dispatchers.IO) {
    val payload = JSONObject().apply { put("email", email.trim()) }
    val conn = (URL("$AUTH_BASE/dog-owner/forgot-password").openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        doOutput = true
        setRequestProperty("Content-Type", "application/json")
    }
    return@withContext try {
        conn.outputStream.bufferedWriter().use { it.write(payload.toString()) }
        if (conn.responseCode in 200..299) "OTP sent (if email exists)" else "Forgot password failed (${conn.responseCode})"
    } catch (e: Exception) {
        e.message ?: "Forgot password failed"
    } finally {
        conn.disconnect()
    }
}

private suspend fun authMe(accessToken: String): String? = withContext(Dispatchers.IO) {
    if (accessToken.isBlank()) return@withContext null
    val conn = (URL("$AUTH_BASE/dog-owner/me").openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        setRequestProperty("Authorization", "Bearer $accessToken")
        setRequestProperty("Accept", "application/json")
    }
    return@withContext try {
        if (conn.responseCode !in 200..299) return@withContext null
        val body = conn.inputStream.bufferedReader().use { it.readText() }
        val json = JSONObject(body)
        json.optString("email", "").takeIf { it.isNotBlank() }
    } catch (_: Exception) {
        null
    } finally {
        conn.disconnect()
    }
}

private suspend fun authRefresh(refreshToken: String): Pair<String, String?>? = withContext(Dispatchers.IO) {
    if (refreshToken.isBlank()) return@withContext null
    val payload = JSONObject().apply { put("refreshToken", refreshToken) }
    val conn = (URL("$AUTH_BASE/dog-owner/refresh-token").openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        doOutput = true
        setRequestProperty("Content-Type", "application/json")
    }
    return@withContext try {
        conn.outputStream.bufferedWriter().use { it.write(payload.toString()) }
        if (conn.responseCode !in 200..299) return@withContext null
        val body = conn.inputStream.bufferedReader().use { it.readText() }
        val json = JSONObject(body)
        val access = json.optString("accessToken", "")
        if (access.isBlank()) null else access to json.optString("refreshToken", "")
    } catch (_: Exception) {
        null
    } finally {
        conn.disconnect()
    }
}

private suspend fun authLogout() = withContext(Dispatchers.IO) {
    // Stateless client-side logout for mobile flow.
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
private fun LoginScreenPreview() {
    LoginScreen(
        error = null,
        onLogin = { _, _ -> },
        onRegister = { _, _, _, _, _ -> },
        onForgot = {}
    )
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
private fun AccountScreenPreview() {
    AccountScreen(
        meEmail = "demo@example.com",
        onGoProfile = {},
        onMe = {},
        onRefresh = {},
        onLogout = {}
    )
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
private fun ProfileScreenPreview() {
    ProfileScreen(accessToken = "")
}
