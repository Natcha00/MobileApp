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
import androidx.compose.material.icons.filled.CalendarToday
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
import androidx.compose.material3.MaterialTheme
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
    const val SwimmingAvailability = "swimming_availability"
    const val Account = "account"
    const val Profile = "profile"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppRoot() {
    var accessToken by remember { mutableStateOf("") }
    var refreshToken by remember { mutableStateOf("") }
    var authError by remember { mutableStateOf<String?>(null) }
    var meSummary by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    setGlobalAuthToken(accessToken)
    setGlobalRefreshToken(refreshToken)

    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route ?: if (accessToken.isBlank()) Routes.Login else Routes.Booking

    val title = when (currentRoute) {
        Routes.Login -> "Login"
        Routes.SwimmingReservations -> "Swimming Reservations"
        Routes.SwimmingAvailability -> "Pool availability"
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
                    NavigationBarItem(
                        selected = currentRoute == Routes.SwimmingAvailability,
                        onClick = {
                            navController.navigate(Routes.SwimmingAvailability) {
                                launchSingleTop = true
                            }
                        },
                        icon = { Icon(Icons.Filled.CalendarToday, contentDescription = "Pool availability") },
                        label = { Text("Pool slots") }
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
                    onLogin = { username, password ->
                        scope.launch {
                            authError = null
                            val result = authStaffLogin(username, password)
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
                    }
                )
            }
            composable(Routes.Booking) {
                WalkInWizardScreen()
            }
            composable(Routes.SwimmingReservations) {
                SwimmingReservationsScreen()
            }
            composable(Routes.SwimmingAvailability) {
                SwimmingAvailabilityScreen()
            }
            composable(Routes.Account) {
                AccountScreen(
                    meSummary = meSummary,
                    onGoProfile = { navController.navigate(Routes.Profile) },
                    onMe = {
                        scope.launch {
                            meSummary = authStaffMe(accessToken)
                            if (meSummary == null) authError = "Fetch /staff/me failed (try refresh token)"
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
    meSummary: String?,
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
        Text("บัญชีผู้ใช้ (Staff)", fontWeight = FontWeight.ExtraBold)
        if (!meSummary.isNullOrBlank()) {
            Text("me: $meSummary", color = Color(0x88000000))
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
            Button(onClick = onMe, modifier = Modifier.weight(1f)) { Text("GET /staff/me") }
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
    var username by remember { mutableStateOf("") }
    var role by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(accessToken) {
        if (isPreview) {
            firstName = "Pin"
            lastName = "Phapa"
            username = "staff01"
            role = "staff"
            phone = "0812345678"
            email = "preview@example.com"
            message = null
            return@LaunchedEffect
        }
        if (accessToken.isBlank()) return@LaunchedEffect
        loading = true
        val profileResult = accountGetStaffProfile(accessToken)
        loading = false
        val profile = profileResult.profile
        if (profile == null) {
            message = profileResult.errorMessage ?: "โหลดโปรไฟล์ไม่สำเร็จ"
        } else {
            firstName = profile.firstName
            lastName = profile.lastName
            username = profile.username
            role = profile.role
            phone = profile.phoneNumber ?: ""
            email = profile.email ?: ""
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
        Text("ข้อมูล Staff", fontWeight = FontWeight.ExtraBold)
        Text("จาก GET /staff/profile (อ่านอย่างเดียว)", style = MaterialTheme.typography.bodySmall, color = Color(0x88000000))
        if (loading) {
            Text("กำลังโหลด...", color = Color(0x88000000))
        }
        OutlinedTextField(value = firstName, onValueChange = {}, readOnly = true, label = { Text("ชื่อ") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = lastName, onValueChange = {}, readOnly = true, label = { Text("นามสกุล") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = username, onValueChange = {}, readOnly = true, label = { Text("Username") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = role, onValueChange = {}, readOnly = true, label = { Text("Role") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = phone, onValueChange = {}, readOnly = true, label = { Text("เบอร์โทร") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = email, onValueChange = {}, readOnly = true, label = { Text("อีเมล") }, modifier = Modifier.fillMaxWidth())
        if (!message.isNullOrBlank()) {
            Text(message!!, color = Color.Red)
        }
    }
}

private data class StaffProfile(
    val id: Int,
    val firstName: String,
    val lastName: String,
    val username: String,
    val role: String,
    val email: String?,
    val phoneNumber: String?
)

private data class StaffProfileResult(
    val profile: StaffProfile?,
    val errorMessage: String?
)

private suspend fun accountGetStaffProfile(accessToken: String): StaffProfileResult = withContext(Dispatchers.IO) {
    val conn = (URL("$AUTH_BASE/staff/profile").openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        setRequestProperty("Accept", "application/json")
        setRequestProperty("Authorization", "Bearer $accessToken")
    }
    return@withContext try {
        val code = conn.responseCode
        if (code !in 200..299) {
            val message = when (code) {
                401 -> "401 Unauthorized: token invalid or expired"
                403 -> "403 Forbidden: STAFF role is required"
                404 -> "404 Not Found: ไม่พบข้อมูลโปรไฟล์"
                else -> "Fetch profile failed ($code)"
            }
            return@withContext StaffProfileResult(profile = null, errorMessage = message)
        }
        val body = conn.inputStream.bufferedReader().use { it.readText() }
        val json = JSONObject(body)
        StaffProfileResult(
            profile = StaffProfile(
                id = json.optInt("id", 0),
                firstName = json.optString("firstName", ""),
                lastName = json.optString("lastName", ""),
                username = json.optString("username", ""),
                role = json.optString("role", ""),
                email = json.optString("email", "").takeIf { it.isNotBlank() },
                phoneNumber = json.optString("phoneNumber", "").takeIf { it.isNotBlank() }
            ),
            errorMessage = null
        )
    } catch (_: Exception) {
        StaffProfileResult(profile = null, errorMessage = "Network error while loading profile")
    } finally {
        conn.disconnect()
    }
}

@Composable
private fun LoginScreen(
    error: String?,
    onLogin: (String, String) -> Unit
) {
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF7F4E8))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Staff login", fontWeight = FontWeight.ExtraBold)
        OutlinedTextField(
            value = username,
            onValueChange = { username = it },
            label = { Text("Username") },
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Password") },
            modifier = Modifier.fillMaxWidth()
        )
        Button(onClick = { onLogin(username, password) }, modifier = Modifier.fillMaxWidth()) { Text("Login") }
        if (!error.isNullOrBlank()) {
            Text(error, color = Color.Red)
        }
    }
}

private const val AUTH_BASE = "http://10.0.2.2:8080"

private data class AuthLoginResult(
    val accessToken: String?,
    val refreshToken: String?,
    val error: String?
)

private suspend fun authStaffLogin(username: String, password: String): AuthLoginResult = withContext(Dispatchers.IO) {
    if (username.trim().isBlank() || password.isBlank()) {
        return@withContext AuthLoginResult(null, null, "Please enter username and password")
    }
    val payload = JSONObject().apply {
        put("username", username.trim())
        put("password", password)
    }
    val conn = (URL("$AUTH_BASE/staff/login").openConnection() as HttpURLConnection).apply {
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

private suspend fun authStaffMe(accessToken: String): String? = withContext(Dispatchers.IO) {
    if (accessToken.isBlank()) return@withContext null
    val conn = (URL("$AUTH_BASE/staff/me").openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        setRequestProperty("Authorization", "Bearer $accessToken")
        setRequestProperty("Accept", "application/json")
    }
    return@withContext try {
        if (conn.responseCode !in 200..299) return@withContext null
        val body = conn.inputStream.bufferedReader().use { it.readText() }
        val json = JSONObject(body)
        val username = json.optString("username", "").trim()
        val email = json.optString("email", "").trim()
        val id = json.optInt("id", 0)
        when {
            username.isNotBlank() && email.isNotBlank() -> "$username ($email)"
            username.isNotBlank() -> username
            email.isNotBlank() -> email
            id > 0 -> "id=$id"
            else -> null
        }
    } catch (_: Exception) {
        null
    } finally {
        conn.disconnect()
    }
}

private suspend fun authRefresh(refreshToken: String): Pair<String, String?>? = withContext(Dispatchers.IO) {
    if (refreshToken.isBlank()) return@withContext null
    val payload = JSONObject().apply { put("refreshToken", refreshToken) }
    val conn = (URL("$AUTH_BASE/staff/refresh-token").openConnection() as HttpURLConnection).apply {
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
        onLogin = { _, _ -> }
    )
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
private fun AccountScreenPreview() {
    AccountScreen(
        meSummary = "staff01 (demo@example.com)",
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
