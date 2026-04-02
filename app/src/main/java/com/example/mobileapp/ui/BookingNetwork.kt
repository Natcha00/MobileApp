package com.example.mobileapp.ui

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64
import kotlin.random.Random

data class BreedOption(
    val id: Int,
    val nameTh: String,
    val size: String
)

data class BoardingAvailability(
    val available: Boolean,
    val message: String?
)

data class BoardingDogPrice(
    val name: String,
    val subtotal: Double
)

data class BoardingPricing(
    val total: Double,
    val dogItems: List<BoardingDogPrice>
)

data class SwimmingSlot(
    val time: String,
    val remaining: Int,
    val isFull: Boolean,
    val isEverReserved: Boolean,
    val sizeBookedLarge: Int = 0,
    val sizeBookedSmall: Int = 0
)

data class SwimmingPricingItem(
    val dogId: Int,
    val name: String,
    val breed: String,
    val price: Double
)

data class SwimmingPricing(
    val total: Double,
    val items: List<SwimmingPricingItem>
)

data class SwimmingRuleHints(
    val ownerPlayHint: String,
    val slotHint: String
)

data class SwimmingPetsSummary(
    val total: Int,
    val small: Int,
    val large: Int,
    val label: String
)

data class ReservationPreviewLine(
    val label: String,
    val amount: Double
)

data class SwimmingPricingResponse(
    val hasDogInReservationInPeriod: Boolean,
    val slots: List<SwimmingSlot>,
    val pricing: SwimmingPricing,
    val lines: List<ReservationPreviewLine>,
    val rules: SwimmingRuleHints?,
    val petsSummary: SwimmingPetsSummary?
)

data class ReservationTimeSlot(
    val start: String,
    val end: String
)

data class SwimmingReservationItem(
    val id: String,
    val serviceType: String,
    val date: String,
    val timeSlot: ReservationTimeSlot?,
    val dogNames: List<String>,
    val status: String,
    val statusLabel: String,
    val dogOwnerId: Int? = null,
    val dogOwnerLabel: String? = null
)

data class SwimmingReservationsResult(
    val items: List<SwimmingReservationItem>,
    /** Keys match API (e.g. `pending`, `waiting_slip`). */
    val counts: Map<String, Int>
)

/** Staff `GET /offering/available` → `swimming` branch (day capacity by hour; not package-pricing slots). */
data class OfferingDaySwimmingSlot(
    val time: String,
    val capacity: Int,
    val booked: Int,
    val remaining: Int,
    val statusLabel: String,
    val isFull: Boolean,
    val isEmpty: Boolean
)

data class OfferingSwimmingDayAvailability(
    val date: String,
    val slots: List<OfferingDaySwimmingSlot>
)

private const val BACKEND_BASE_URL = "http://10.0.2.2:8080"
private const val NEXT_PROXY_BASE_URL = "http://10.0.2.2:3000"

@Volatile
private var AUTH_TOKEN: String = ""

@Volatile
private var REFRESH_TOKEN: String = ""

fun setGlobalAuthToken(token: String) {
    AUTH_TOKEN = token.trim()
}

fun setGlobalRefreshToken(token: String) {
    REFRESH_TOKEN = token.trim()
}

fun getGlobalAuthToken(): String = AUTH_TOKEN

private fun applyAuthHeader(conn: HttpURLConnection) {
    val token = AUTH_TOKEN.trim()
    if (token.isNotBlank()) conn.setRequestProperty("Authorization", "Bearer $token")
}

private suspend fun tryRefreshAccessToken(): Boolean = withContext(Dispatchers.IO) {
    val refresh = REFRESH_TOKEN.trim()
    if (refresh.isBlank()) return@withContext false
    val payload = JSONObject().apply { put("refreshToken", refresh) }
    val conn = (URL("$BACKEND_BASE_URL/staff/refresh-token").openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        doOutput = true
        setRequestProperty("Content-Type", "application/json")
        connectTimeout = 10000
        readTimeout = 10000
    }
    return@withContext try {
        conn.outputStream.bufferedWriter().use { it.write(payload.toString()) }
        if (conn.responseCode !in 200..299) return@withContext false
        val body = conn.inputStream.bufferedReader().use { it.readText() }
        val json = JSONObject(body)
        val newAccess = json.optString("accessToken", "")
        if (newAccess.isBlank()) false else {
            AUTH_TOKEN = newAccess
            val newRefresh = json.optString("refreshToken", "")
            if (newRefresh.isNotBlank()) REFRESH_TOKEN = newRefresh
            true
        }
    } catch (_: Exception) {
        false
    } finally {
        conn.disconnect()
    }
}

suspend fun fetchDogs(
    dogOwnerId: Int?
): Pair<List<PetPicked>?, String?> = withContext(Dispatchers.IO) {
    val params = if (dogOwnerId != null) "?dogOwnerId=$dogOwnerId" else ""
    val endpoints = listOf(
        "$NEXT_PROXY_BASE_URL/api/dog$params",
        "$BACKEND_BASE_URL/dog$params"
    )
    var lastError: String? = null
    for (endpoint in endpoints) {
        var retriedAfterRefresh = false
        while (true) {
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("Accept", "application/json")
                applyAuthHeader(this)
                connectTimeout = 10000
                readTimeout = 10000
            }
            try {
                val code = conn.responseCode
                val body = if (code in 200..299) conn.inputStream.bufferedReader().use { it.readText() }
                else conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
                if (code == 401 && endpoint.startsWith(BACKEND_BASE_URL) && !retriedAfterRefresh) {
                    retriedAfterRefresh = true
                    if (tryRefreshAccessToken()) continue
                }
                if (code !in 200..299) {
                    val parsedMessage = runCatching {
                        val obj = JSONObject(body)
                        obj.optString("message").ifBlank { obj.optString("error") }
                    }.getOrNull().orEmpty()
                    lastError = if (parsedMessage.isNotBlank()) "HTTP $code: $parsedMessage" else "HTTP $code from $endpoint"
                    break
                }
                val arr = if (body.trim().startsWith("[")) JSONArray(body) else JSONObject(body).optJSONArray("data") ?: JSONArray()
                val dogs = buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val id = o.optInt("id", 0)
                        if (id <= 0) continue
                        add(
                            PetPicked(
                                id = id,
                                name = o.optString("name", "Dog #$id"),
                                gender = o.optString("gender", ""),
                                breed = o.optString("breed", o.optString("breedName", "")),
                                weightKg = runCatching { o.optDouble("weight", 0.0) }.getOrDefault(0.0).takeIf { it > 0.0 }?.toString() ?: ""
                            )
                        )
                    }
                }
                return@withContext dogs to null
            } catch (e: Exception) {
                lastError = e.message ?: "Failed to load dogs."
                break
            } finally {
                conn.disconnect()
            }
        }
    }
    null to (lastError ?: "Failed to load dogs.")
}

/**
 * Subset of dog-owner entity for pickers. Never includes [password] — parse only safe keys; do not log raw API bodies in production.
 */
data class DogOwnerListItem(
    val id: Int,
    val code: String,
    val firstName: String,
    val lastName: String,
    val email: String,
    val phoneNumber: String,
    val address: String,
    val isEmailVerified: Boolean = false,
    val profilePictureUrl: String = ""
)

private fun parseDogOwnerListHttpError(httpCode: Int, body: String): String {
    val detail = runCatching {
        JSONObject(body).optString("message").ifBlank { JSONObject(body).optString("error") }
    }.getOrNull().orEmpty().trim()
    val suffix = if (detail.isNotBlank()) ": $detail" else ""
    return when (httpCode) {
        401 -> "401 ไม่ได้ login หรือ token หมดอายุ$suffix"
        403 -> "403 ต้องเป็น Staff หรือ Admin$suffix"
        else -> "HTTP $httpCode$suffix"
    }
}

/**
 * GET /dog-owner/all — Staff/Admin only. JSON array of owner summaries.
 * Entity may contain `password` (hashed) in JSON; we never map it.
 */
suspend fun fetchDogOwnersList(): Pair<List<DogOwnerListItem>, String?> = withContext(Dispatchers.IO) {
    val endpoints = listOf(
        "$BACKEND_BASE_URL/dog-owner/all",
        "$NEXT_PROXY_BASE_URL/api/dog-owner/all",
        "$BACKEND_BASE_URL/dog-owner",
        "$NEXT_PROXY_BASE_URL/api/dog-owner"
    )
    var lastError: String? = null
    for (endpoint in endpoints) {
        var retriedAfterRefresh = false
        while (true) {
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("Accept", "application/json")
                applyAuthHeader(this)
                connectTimeout = 10000
                readTimeout = 10000
            }
            try {
                val code = conn.responseCode
                val body = if (code in 200..299) conn.inputStream.bufferedReader().use { it.readText() }
                else conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
                if (code == 401 && endpoint.startsWith(BACKEND_BASE_URL) && !retriedAfterRefresh) {
                    retriedAfterRefresh = true
                    if (tryRefreshAccessToken()) continue
                }
                if (code !in 200..299) {
                    lastError = parseDogOwnerListHttpError(code, body).ifBlank { "HTTP $code from $endpoint" }
                    break
                }
                val arr = if (body.trim().startsWith("[")) JSONArray(body) else JSONObject(body).optJSONArray("data") ?: JSONArray()
                val list = buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val id = o.optInt("id", 0)
                        if (id <= 0) continue
                        add(
                            DogOwnerListItem(
                                id = id,
                                code = o.optString("code", ""),
                                firstName = o.optString("firstName", ""),
                                lastName = o.optString("lastName", ""),
                                email = o.optString("email", ""),
                                phoneNumber = o.optString("phoneNumber", ""),
                                address = o.optString("address", ""),
                                isEmailVerified = o.optBoolean("isEmailVerified", false),
                                profilePictureUrl = o.optString("profilePictureUrl", "")
                            )
                        )
                    }
                }
                return@withContext list to null
            } catch (e: Exception) {
                lastError = e.message ?: "Failed to load dog owners."
                break
            } finally {
                conn.disconnect()
            }
        }
    }
    emptyList<DogOwnerListItem>() to (lastError ?: "Failed to load dog owners.")
}

data class CreateDogOwnerResult(
    val id: String,
    val code: String
)

private fun parseDogOwnerCreateErrorBody(httpCode: Int, body: String): String {
    val detail = runCatching {
        val obj = JSONObject(body)
        val msg = obj.opt("message")
        when (msg) {
            is JSONArray -> buildList {
                for (i in 0 until msg.length()) {
                    val s = msg.optString(i, "").trim()
                    if (s.isNotBlank()) add(s)
                }
            }.joinToString(" ")
            else -> obj.optString("message").ifBlank { obj.optString("error") }
        }
    }.getOrNull().orEmpty().trim()
    val suffix = if (detail.isNotBlank()) ": $detail" else ""
    return when (httpCode) {
        401 -> "401 ไม่ได้ login หรือ token หมดอายุ$suffix"
        403 -> "403 ต้องเป็น Staff หรือ Admin เท่านั้น (ไม่ใช่ token ลูกค้า)$suffix"
        400 -> "400 ข้อมูลไม่ถูกต้อง$suffix"
        else -> "HTTP $httpCode$suffix"
    }
}

/**
 * POST /dog-owner/create — Staff/Admin only. Response: `{ "id": number, "code": string }`.
 */
suspend fun createDogOwner(
    firstName: String,
    lastName: String,
    phoneNumber: String,
    email: String?,
    address: String?,
    profilePictureUrl: String? = null
): Pair<CreateDogOwnerResult?, String?> = withContext(Dispatchers.IO) {
    val payload = JSONObject().apply {
        put("firstName", firstName.trim())
        put("lastName", lastName.trim())
        put("phoneNumber", phoneNumber.trim())
        if (!email.isNullOrBlank()) put("email", email.trim())
        if (!address.isNullOrBlank()) put("address", address.trim())
        if (!profilePictureUrl.isNullOrBlank()) put("profilePictureUrl", profilePictureUrl.trim())
    }
    val endpoints = listOf(
        "$BACKEND_BASE_URL/dog-owner/create",
        "$NEXT_PROXY_BASE_URL/api/dog-owner/create"
    )
    var lastError: String? = null
    for (endpoint in endpoints) {
        var retriedAfterRefresh = false
        while (true) {
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
                applyAuthHeader(this)
                connectTimeout = 10000
                readTimeout = 10000
            }
            try {
                conn.outputStream.bufferedWriter().use { it.write(payload.toString()) }
                val code = conn.responseCode
                val body = if (code in 200..299) conn.inputStream.bufferedReader().use { it.readText() }
                else conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
                if (code == 401 && endpoint.startsWith(BACKEND_BASE_URL) && !retriedAfterRefresh) {
                    retriedAfterRefresh = true
                    if (tryRefreshAccessToken()) continue
                }
                if (code !in 200..299) {
                    lastError = parseDogOwnerCreateErrorBody(code, body).ifBlank {
                        "HTTP $code from $endpoint"
                    }
                    break
                }
                val json = JSONObject(body)
                val idStr = try {
                    when (val raw = json.get("id")) {
                        is Int -> raw.toString()
                        is Long -> raw.toString()
                        is String -> raw
                        else -> json.optString("id", "")
                    }
                } catch (_: Exception) {
                    json.optString("id", "").ifBlank { json.optInt("id", 0).takeIf { it > 0 }?.toString() ?: "" }
                }
                val ownerCode = json.optString("code", "").trim()
                if (idStr.isBlank()) {
                    lastError = "ระบบไม่ส่งคืน id ลูกค้า"
                    break
                }
                return@withContext CreateDogOwnerResult(id = idStr, code = ownerCode) to null
            } catch (e: Exception) {
                lastError = e.message ?: "Create dog owner failed."
                break
            } finally {
                conn.disconnect()
            }
        }
    }
    null to (lastError ?: "Create dog owner failed.")
}

suspend fun fetchBreedOptionsWithError(): Pair<List<BreedOption>, String?> = withContext(Dispatchers.IO) {
    val candidates = listOf(
        "$BACKEND_BASE_URL/dog/breeds",
        "$NEXT_PROXY_BASE_URL/api/dog/breeds"
    )
    var lastError: String? = null
    for (endpoint in candidates) {
        var retriedAfterRefresh = false
        while (true) {
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("Accept", "application/json")
                applyAuthHeader(this)
                connectTimeout = 10000
                readTimeout = 10000
            }
            try {
                val code = conn.responseCode
                val body = if (code in 200..299) conn.inputStream.bufferedReader().use { it.readText() }
                else conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
                if (code == 401 && endpoint.startsWith(BACKEND_BASE_URL) && !retriedAfterRefresh) {
                    retriedAfterRefresh = true
                    if (tryRefreshAccessToken()) continue
                }
                if (code !in 200..299) {
                    lastError = "HTTP $code from $endpoint"
                    break
                }
                val arr = if (body.trim().startsWith("[")) JSONArray(body) else JSONObject(body).optJSONArray("data")
                if (arr == null) {
                    lastError = "Unexpected JSON format from $endpoint"
                    break
                }
                val result = buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        add(BreedOption(o.optInt("id", 0), o.optString("nameTh", ""), o.optString("size", "small")))
                    }
                }.filter { it.id > 0 && it.nameTh.isNotBlank() }
                if (result.isNotEmpty()) return@withContext result to null
                lastError = "No breed data from $endpoint"
                break
            } catch (e: Exception) {
                lastError = e.message ?: "Unknown error from $endpoint"
                break
            } finally {
                conn.disconnect()
            }
        }
    }
    emptyList<BreedOption>() to (lastError ?: "Cannot load breed options")
}

suspend fun fetchCoatTypeOptions(): List<String> = withContext(Dispatchers.IO) {
    val endpoints = listOf(
        "$NEXT_PROXY_BASE_URL/api/dog/options/coat-types",
        "$BACKEND_BASE_URL/dog/options/coat-types"
    )
    for (endpoint in endpoints) {
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("Accept", "application/json")
            applyAuthHeader(this)
            connectTimeout = 10000
            readTimeout = 10000
        }
        try {
            if (conn.responseCode !in 200..299) continue
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val arr = JSONArray(body)
            val values = buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val value = o.optString("value", "")
                    if (value.isNotBlank()) add(value)
                }
            }
            if (values.isNotEmpty()) return@withContext values
        } catch (_: Exception) {
            // try next endpoint
        } finally {
            conn.disconnect()
        }
    }
    listOf("ขนสั้น", "ขนยาว", "ขนสองชั้น")
}

suspend fun createDog(form: PetCreateForm, dogOwnerId: Int?): Pair<PetPicked?, String?> = withContext(Dispatchers.IO) {
    val breedId = form.breedId ?: return@withContext null to "Please select breed."
    val weight = form.weightKg.toDoubleOrNull() ?: return@withContext null to "Weight must be a valid number."
    val coatType = mapCoatTypeToBackend(form.coatType) ?: return@withContext null to "Coat type is invalid."
    val healthInfo = JSONObject().apply {
        put("sterilization", form.neuterStatus == "ทำหมันแล้ว")
        put("microchip", form.microchipStatus == "มี")
        if (form.bloodType.isNotBlank()) put("bloodGroup", form.bloodType.trim())
        if (form.disease.isNotBlank()) put("underlyingDisease", form.disease.trim())
        if (form.allergies.isNotBlank()) put("allergy", form.allergies.trim())
        put("hasBreakfast", form.meals.breakfast)
        put("hasAfterBreakfast", form.meals.lateMorning)
        put("hasLunch", form.meals.lunch)
        put("hasAfterLunch", form.meals.afternoon)
        put("hasDinner", form.meals.dinner)
        if (form.notes.isNotBlank()) put("detail", form.notes.trim())
    }
    val payload = JSONObject().apply {
        put("name", form.name.trim())
        put("gender", form.gender.trim().ifBlank { "male" })
        put("breedId", breedId)
        put("coatType", coatType)
        put("weight", weight)
        if (form.birthDate.isNotBlank()) put("birthdate", "${form.birthDate}T00:00:00.000Z")
        put("healthInfo", healthInfo)
        if (dogOwnerId != null) put("dogOwnerId", dogOwnerId)
    }
    val endpoints = listOf("$NEXT_PROXY_BASE_URL/api/dog/create", "$BACKEND_BASE_URL/dog/create-dog")
    var lastError: String? = null
    for (endpoint in endpoints) {
        var retriedAfterRefresh = false
        while (true) {
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                applyAuthHeader(this)
                connectTimeout = 10000
                readTimeout = 10000
            }
            try {
                conn.outputStream.bufferedWriter().use { it.write(payload.toString()) }
                val code = conn.responseCode
                val body = if (code in 200..299) conn.inputStream.bufferedReader().use { it.readText() }
                else conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
                println("createDog -> $endpoint code=$code body=$body")
                if (code == 401 && endpoint.startsWith(BACKEND_BASE_URL) && !retriedAfterRefresh) {
                    retriedAfterRefresh = true
                    if (tryRefreshAccessToken()) continue
                }
                if (code !in 200..299) {
                    val parsedMessage = runCatching {
                        val obj = JSONObject(body)
                        obj.optString("message").ifBlank { obj.optString("error") }
                    }.getOrNull().orEmpty()
                    lastError = if (parsedMessage.isNotBlank()) "HTTP $code: $parsedMessage" else "HTTP $code from $endpoint"
                    break
                }
                val createdId = runCatching { if (body.isBlank()) 0 else JSONObject(body).optInt("id", 0) }.getOrDefault(0)
                return@withContext PetPicked(
                    id = if (createdId > 0) createdId else (System.currentTimeMillis() % Int.MAX_VALUE).toInt(),
                    name = form.name,
                    gender = form.gender,
                    breed = form.breed,
                    weightKg = form.weightKg,
                    size = form.size,
                    birthDate = form.birthDate,
                    neuterStatus = form.neuterStatus,
                    microchipStatus = form.microchipStatus,
                    bloodType = form.bloodType,
                    disease = form.disease,
                    allergies = form.allergies,
                    meals = form.meals,
                    notes = form.notes
                ) to null
            } catch (e: Exception) {
                lastError = e.message ?: "Network error while creating dog."
                break
            } finally {
                conn.disconnect()
            }
        }
    }
    null to (lastError ?: "Create dog failed. Please check required fields/auth.")
}

private fun mapCoatTypeToBackend(value: String): String? = when (value.trim().uppercase()) {
    "ขนสั้น", "SHORT" -> "ขนสั้น"
    "ขนยาว", "LONG" -> "ขนยาว"
    "ขนสองชั้น", "DOUBLE" -> "ขนสองชั้น"
    else -> null
}

fun planToPackage(plan: Int): String = when (plan) {
    2 -> "shared"
    3 -> "vip"
    else -> "standard"
}

fun swimmingPackageName(form: SwimmingFormState): String = if (form.isVip) "vip" else "standard"

private fun urlEncode(value: String): String = java.net.URLEncoder.encode(value, Charsets.UTF_8.name())

suspend fun fetchBoardingAvailability(
    dogIds: List<Int>,
    start: String,
    end: String,
    packageName: String,
    dogOwnerId: String
): BoardingAvailability? = withContext(Dispatchers.IO) {
    val params = "dogIds=${dogIds.joinToString(",")}&offeringType=boarding&start=${urlEncode(start)}&end=${urlEncode(end)}&package=${urlEncode(packageName)}&dogOwnerId=${urlEncode(dogOwnerId)}"
    val endpoints = listOf("$NEXT_PROXY_BASE_URL/api/offering/boarding/available?$params", "$BACKEND_BASE_URL/offering/boarding/available?$params")
    for (endpoint in endpoints) {
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("Accept", "application/json")
            applyAuthHeader(this)
            connectTimeout = 10000
            readTimeout = 10000
        }
        try {
            val body = if (conn.responseCode in 200..299) conn.inputStream.bufferedReader().use { it.readText() } else conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
            if (conn.responseCode !in 200..299) continue
            val json = JSONObject(body)
            return@withContext BoardingAvailability(json.optBoolean("available", false), json.optString("message", null))
        } catch (_: Exception) {
            // try next endpoint
        } finally {
            conn.disconnect()
        }
    }
    null
}

suspend fun fetchBoardingPricing(
    dogIds: List<Int>,
    start: String,
    end: String,
    packageName: String,
    dogOwnerId: String
): BoardingPricing? = withContext(Dispatchers.IO) {
    val params = "dogIds=${dogIds.joinToString(",")}&offeringType=boarding&start=${urlEncode(start)}&end=${urlEncode(end)}&package=${urlEncode(packageName)}&dogOwnerId=${urlEncode(dogOwnerId)}"
    val endpoints = listOf("$NEXT_PROXY_BASE_URL/api/offering/boarding/package-pricing?$params", "$BACKEND_BASE_URL/offering/boarding/package-pricing?$params")
    for (endpoint in endpoints) {
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("Accept", "application/json")
            applyAuthHeader(this)
            connectTimeout = 10000
            readTimeout = 10000
        }
        try {
            val body = if (conn.responseCode in 200..299) conn.inputStream.bufferedReader().use { it.readText() } else conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
            if (conn.responseCode !in 200..299) continue
            val json = JSONObject(body)
            val dogs = mutableListOf<BoardingDogPrice>()
            val dogsArray = json.optJSONArray("dogs")
            if (dogsArray != null) {
                for (i in 0 until dogsArray.length()) {
                    val item = dogsArray.optJSONObject(i) ?: continue
                    dogs.add(BoardingDogPrice(item.optString("name", "-"), item.optDouble("subtotal", 0.0)))
                }
            }
            val total = json.optJSONObject("pricingSummary")?.optDouble("total", 0.0) ?: 0.0
            return@withContext BoardingPricing(total = total, dogItems = dogs)
        } catch (_: Exception) {
            // try next endpoint
        } finally {
            conn.disconnect()
        }
    }
    null
}

suspend fun createReservation(
    dogIds: List<Int>,
    offeringType: String,
    start: String?,
    end: String?,
    packageName: String?,
    remark: String?,
    dogOwnerId: Int?
): Pair<String?, String?> = withContext(Dispatchers.IO) {
    if (start.isNullOrBlank() || end.isNullOrBlank() || packageName.isNullOrBlank()) {
        return@withContext null to "Missing required reservation fields."
    }
    val validDogIds = dogIds.filter { it > 0 }
    if (validDogIds.isEmpty()) return@withContext null to "Please select at least one valid dog."
    val offering = offeringType.trim().lowercase()
    if (offering != "boarding" && offering != "swimming") {
        return@withContext null to "offeringType must be boarding or swimming."
    }
    val pkg = packageName.trim().lowercase()
    if (pkg !in setOf("standard", "shared", "vip")) {
        return@withContext null to "package must be standard/shared/vip."
    }
    val role = getRoleFromAccessToken()
    if ((role == "staff" || role == "admin") && (dogOwnerId == null || dogOwnerId <= 0)) {
        return@withContext null to "dogOwnerId is required for staff/admin."
    }

    val payload = JSONObject().apply {
        val dogArray = JSONArray()
        validDogIds.forEach { dogArray.put(it) }
        put("dogIds", dogArray)
        put("offeringType", offering)
        put("start", start)
        put("end", end)
        put("package", pkg)
        if (!remark.isNullOrBlank()) put("remark", remark)
        if (shouldSendDogOwnerId(role) && dogOwnerId != null) put("dogOwnerId", dogOwnerId)
    }
    val endpoints = listOf("$NEXT_PROXY_BASE_URL/api/reservation/create", "$BACKEND_BASE_URL/reservation/create")
    var lastError: String? = null
    for (endpoint in endpoints) {
        var retriedAfterRefresh = false
        while (true) {
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                applyAuthHeader(this)
                connectTimeout = 10000
                readTimeout = 10000
            }
            try {
                conn.outputStream.bufferedWriter().use { it.write(payload.toString()) }
                val code = conn.responseCode
                val body = if (code in 200..299) conn.inputStream.bufferedReader().use { it.readText() } else conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
                if (code == 401 && endpoint.startsWith(BACKEND_BASE_URL) && !retriedAfterRefresh) {
                    retriedAfterRefresh = true
                    if (tryRefreshAccessToken()) continue
                }
                if (code !in 200..299) {
                    val parsedMessage = runCatching {
                        val obj = JSONObject(body)
                        obj.optString("message").ifBlank { obj.optString("error") }
                    }.getOrNull().orEmpty()
                    lastError = if (parsedMessage.isNotBlank()) "HTTP $code: $parsedMessage" else "HTTP $code from $endpoint"
                    break
                }
                val json = JSONObject(body)
                return@withContext json.optString("referenceCode", json.optString("code", "WALK-${Random.nextInt(100000, 999999)}")) to null
            } catch (e: Exception) {
                lastError = e.message ?: "Create reservation failed."
                break
            } finally {
                conn.disconnect()
            }
        }
    }
    null to (lastError ?: "Create reservation failed.")
}

private fun shouldSendDogOwnerId(role: String?): Boolean {
    return role == "staff" || role == "admin"
}

private fun getRoleFromAccessToken(): String? {
    val token = AUTH_TOKEN.trim()
    if (token.isBlank()) return null
    val parts = token.split(".")
    if (parts.size < 2) return null
    return runCatching {
        val json = String(Base64.getUrlDecoder().decode(parts[1]))
        JSONObject(json).optString("role", "").trim().lowercase()
    }.getOrNull().takeIf { !it.isNullOrBlank() }
}

suspend fun fetchSwimmingPricing(
    dogIds: List<Int>,
    date: String,
    packageName: String,
    dogOwnerId: Int?
): Pair<SwimmingPricingResponse?, String?> = withContext(Dispatchers.IO) {
    if (dogIds.isEmpty()) return@withContext null to "Please select at least one dog."
    val role = getRoleFromAccessToken()
    if ((role == "staff" || role == "admin") && (dogOwnerId == null || dogOwnerId <= 0)) {
        return@withContext null to "dogOwnerId is required for staff/admin."
    }
    val params = buildList {
        add("dogIds=${dogIds.joinToString(",")}")
        add("offeringType=swimming")
        add("date=${urlEncode(date)}")
        add("package=${urlEncode(packageName)}")
        if (dogOwnerId != null) add("dogOwnerId=$dogOwnerId")
    }.joinToString("&")
    val endpoints = listOf("$NEXT_PROXY_BASE_URL/api/offering/swimming/package-pricing?$params", "$BACKEND_BASE_URL/offering/swimming/package-pricing?$params")
    var lastError: String? = null
    for (endpoint in endpoints) {
        var retriedAfterRefresh = false
        while (true) {
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("Accept", "application/json")
                applyAuthHeader(this)
                connectTimeout = 10000
                readTimeout = 10000
            }
            try {
                val code = conn.responseCode
                val body = if (code in 200..299) conn.inputStream.bufferedReader().use { it.readText() } else conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
                if (code == 401 && endpoint.startsWith(BACKEND_BASE_URL) && !retriedAfterRefresh) {
                    retriedAfterRefresh = true
                    if (tryRefreshAccessToken()) continue
                }
                if (code !in 200..299) {
                    val parsedMessage = runCatching {
                        val obj = JSONObject(body)
                        obj.optString("message").ifBlank { obj.optString("error") }
                    }.getOrNull().orEmpty()
                    lastError = if (parsedMessage.isNotBlank()) "HTTP $code: $parsedMessage" else "HTTP $code from $endpoint"
                    break
                }
                val json = JSONObject(body)
                val slotsArr = json.optJSONArray("slots") ?: JSONArray()
                val pricingObj = json.optJSONObject("pricing") ?: JSONObject()
                val slots = buildList {
                    for (i in 0 until slotsArr.length()) {
                        val o = slotsArr.optJSONObject(i) ?: continue
                        val sizeBooked = o.optJSONObject("sizeBooked") ?: JSONObject()
                        add(
                            SwimmingSlot(
                                time = o.optString("time", ""),
                                remaining = o.optInt("remaining", 0),
                                isFull = o.optBoolean("isFull", false),
                                isEverReserved = o.optBoolean("isEverReserved", false),
                                sizeBookedLarge = sizeBooked.optInt("large", 0),
                                sizeBookedSmall = sizeBooked.optInt("small", 0)
                            )
                        )
                    }
                }
                val pricingItemsArr = pricingObj.optJSONArray("items") ?: JSONArray()
                val pricingItems = buildList {
                    for (i in 0 until pricingItemsArr.length()) {
                        val o = pricingItemsArr.optJSONObject(i) ?: continue
                        add(
                            SwimmingPricingItem(
                                dogId = o.optInt("dogId", 0),
                                name = o.optString("name", ""),
                                breed = o.optString("breed", ""),
                                price = o.optDouble("price", 0.0)
                            )
                        )
                    }
                }
                val linesArr = json.optJSONArray("lines") ?: JSONArray()
                val lines = buildList {
                    for (i in 0 until linesArr.length()) {
                        val o = linesArr.optJSONObject(i) ?: continue
                        add(
                            ReservationPreviewLine(
                                label = o.optString("label", ""),
                                amount = o.optDouble("amount", 0.0)
                            )
                        )
                    }
                }
                val rulesObj = json.optJSONObject("rules")
                val petsSummaryObj = json.optJSONObject("petsSummary")
                return@withContext SwimmingPricingResponse(
                    hasDogInReservationInPeriod = json.optBoolean("hasDogInReservationInPeriod", false),
                    slots = slots,
                    pricing = SwimmingPricing(
                        total = pricingObj.optDouble("total", 0.0),
                        items = pricingItems
                    ),
                    lines = lines,
                    rules = rulesObj?.let {
                        SwimmingRuleHints(
                            ownerPlayHint = it.optString("ownerPlayHint", ""),
                            slotHint = it.optString("slotHint", "")
                        )
                    },
                    petsSummary = petsSummaryObj?.let {
                        SwimmingPetsSummary(
                            total = it.optInt("total", 0),
                            small = it.optInt("small", 0),
                            large = it.optInt("large", 0),
                            label = it.optString("label", "")
                        )
                    }
                ) to null
            } catch (e: Exception) {
                lastError = e.message ?: "Failed to load swimming package pricing."
                break
            } finally {
                conn.disconnect()
            }
        }
    }
    null to (lastError ?: "Failed to load swimming package pricing.")
}

/**
 * GET /offering/available?date= — Staff/Admin. Maps `swimming` from the response only; `boarding` is ignored.
 * [dateIso] should be `YYYY-MM-DD` or an ISO date string accepted by the backend.
 */
suspend fun fetchOfferingAvailableSwimming(dateIso: String): Pair<OfferingSwimmingDayAvailability?, String?> =
    withContext(Dispatchers.IO) {
        val trimmed = dateIso.trim()
        if (trimmed.isEmpty()) return@withContext null to "ต้องระบุวันที่"
        val qs = "?date=${urlEncode(trimmed)}"
        val endpoints = listOf(
            "$NEXT_PROXY_BASE_URL/api/offering/available$qs",
            "$BACKEND_BASE_URL/offering/available$qs"
        )
        var lastError: String? = null
        for (endpoint in endpoints) {
            var retriedAfterRefresh = false
            while (true) {
                val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    setRequestProperty("Accept", "application/json")
                    applyAuthHeader(this)
                    connectTimeout = 15000
                    readTimeout = 15000
                }
                try {
                    val code = conn.responseCode
                    val body = if (code in 200..299) conn.inputStream.bufferedReader().use { it.readText() }
                    else conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
                    if (code == 401 && endpoint.startsWith(BACKEND_BASE_URL) && !retriedAfterRefresh) {
                        retriedAfterRefresh = true
                        if (tryRefreshAccessToken()) continue
                    }
                    if (code !in 200..299) {
                        val parsed = runCatching {
                            val obj = JSONObject(body)
                            obj.optString("message").ifBlank { obj.optString("error") }
                        }.getOrNull().orEmpty()
                        lastError = when (code) {
                            401 -> "ไม่ได้ login หรือ token หมดอายุ" + if (parsed.isNotBlank()) ": $parsed" else ""
                            403 -> "ไม่มีสิทธิ์ (ต้องเป็น Staff/Admin)"
                            else -> if (parsed.isNotBlank()) "HTTP $code: $parsed" else "HTTP $code"
                        }
                        break
                    }
                    val json = JSONObject(body)
                    val swim = json.optJSONObject("swimming")
                    val displayDate = swim?.optString("date", "")?.takeIf { it.isNotBlank() } ?: trimmed
                    val slotsArr = swim?.optJSONArray("slots") ?: JSONArray()
                    val slots = buildList {
                        for (i in 0 until slotsArr.length()) {
                            val o = slotsArr.optJSONObject(i) ?: continue
                            add(
                                OfferingDaySwimmingSlot(
                                    time = o.optString("time", ""),
                                    capacity = o.optInt("capacity", 0),
                                    booked = o.optInt("booked", 0),
                                    remaining = o.optInt("remaining", 0),
                                    statusLabel = o.optString("statusLabel", ""),
                                    isFull = o.optBoolean("isFull", false),
                                    isEmpty = o.optBoolean("isEmpty", false)
                                )
                            )
                        }
                    }
                    return@withContext OfferingSwimmingDayAvailability(date = displayDate, slots = slots) to null
                } catch (e: Exception) {
                    lastError = e.message ?: "Failed to load offering availability."
                    break
                } finally {
                    conn.disconnect()
                }
            }
        }
        null to (lastError ?: "Failed to load offering availability.")
    }

/** Tabs exposed for swimming list UI (still only `serviceType == swimming` in items). */
private val VALID_RESERVATION_TABS = setOf(
    "ALL", "PENDING", "PAY_AT_STORE", "CHECK_IN", "FINISHED", "CANCELLED"
)

/**
 * GET /reservation — Staff: optional [dogOwnerId] (omit = all customers). [tab] null or ALL = no status filter.
 * Response: counts + items. FE keeps only rows with serviceType == swimming.
 */
suspend fun fetchSwimmingReservations(
    tab: String? = null,
    dogOwnerId: Int? = null
): Pair<SwimmingReservationsResult?, String?> = withContext(Dispatchers.IO) {
    val normalized = tab?.trim()?.uppercase().orEmpty()
    if (normalized.isNotEmpty() && normalized !in VALID_RESERVATION_TABS) {
        return@withContext null to "Invalid tab: $tab"
    }
    val query = buildList {
        when {
            normalized.isEmpty() || normalized == "ALL" -> { /* omit tab — all statuses */ }
            else -> add("tab=${urlEncode(normalized)}")
        }
        if (dogOwnerId != null && dogOwnerId > 0) add("dogOwnerId=$dogOwnerId")
    }.joinToString("&")
    val qs = if (query.isNotEmpty()) "?$query" else ""
    val endpoints = listOf(
        "$NEXT_PROXY_BASE_URL/api/reservation$qs",
        "$BACKEND_BASE_URL/reservation$qs"
    )
    var lastError: String? = null
    for (endpoint in endpoints) {
        var retriedAfterRefresh = false
        while (true) {
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("Accept", "application/json")
                applyAuthHeader(this)
                connectTimeout = 10000
                readTimeout = 10000
            }
            try {
                val code = conn.responseCode
                val body = if (code in 200..299) conn.inputStream.bufferedReader().use { it.readText() }
                else conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
                if (code == 401 && endpoint.startsWith(BACKEND_BASE_URL) && !retriedAfterRefresh) {
                    retriedAfterRefresh = true
                    if (tryRefreshAccessToken()) continue
                }
                if (code !in 200..299) {
                    val parsedMessage = runCatching {
                        val obj = JSONObject(body)
                        obj.optString("message").ifBlank { obj.optString("error") }
                    }.getOrNull().orEmpty()
                    lastError = when (code) {
                        401 -> "401 ไม่ได้ login หรือ token หมดอายุ" + if (parsedMessage.isNotBlank()) ": $parsedMessage" else ""
                        else -> if (parsedMessage.isNotBlank()) "HTTP $code: $parsedMessage" else "HTTP $code from $endpoint"
                    }
                    break
                }
                val json = JSONObject(body)
                val countsObj = json.optJSONObject("counts")
                val counts = buildMap<String, Int> {
                    if (countsObj != null) {
                        val it = countsObj.keys()
                        while (it.hasNext()) {
                            val k = it.next()
                            put(k, countsObj.optInt(k, 0))
                        }
                    }
                }
                val items = json.optJSONArray("items") ?: JSONArray()
                val result = buildList {
                    for (i in 0 until items.length()) {
                        val item = items.optJSONObject(i) ?: continue
                        val serviceType = item.optString("serviceType", "").trim().lowercase()
                        if (serviceType != "swimming") continue
                        val timeSlotObj = item.optJSONObject("timeSlot")
                        val ownerId = item.optInt("dogOwnerId", 0).takeIf { it > 0 }
                        add(
                            SwimmingReservationItem(
                                id = item.optString("id").ifBlank { item.optInt("id", 0).toString() },
                                serviceType = serviceType,
                                date = item.optString("date", ""),
                                timeSlot = timeSlotObj?.let {
                                    ReservationTimeSlot(
                                        start = it.optString("start", ""),
                                        end = it.optString("end", "")
                                    )
                                },
                                dogNames = run {
                                    val dogsArray = item.optJSONArray("dogs")
                                    if (dogsArray != null) {
                                        buildList {
                                            for (j in 0 until dogsArray.length()) {
                                                val dogObj = dogsArray.optJSONObject(j)
                                                val dogName = dogObj?.optString("name", "")
                                                    ?.trim()
                                                    .orEmpty()
                                                if (dogName.isNotBlank()) add(dogName)
                                            }
                                        }
                                    } else {
                                        item.optString("dogName")
                                            .split(",")
                                            .map { it.trim() }
                                            .filter { it.isNotBlank() }
                                    }
                                },
                                status = item.optString("status", ""),
                                statusLabel = item.optString("statusLabel", item.optString("status", "")),
                                dogOwnerId = ownerId,
                                dogOwnerLabel = item.optString("dogOwnerLabel", "").takeIf { it.isNotBlank() }
                            )
                        )
                    }
                }
                return@withContext SwimmingReservationsResult(items = result, counts = counts) to null
            } catch (e: Exception) {
                lastError = e.message ?: "Failed to load reservations."
                break
            } finally {
                conn.disconnect()
            }
        }
    }
    null to (lastError ?: "Failed to load reservations.")
}

/** @deprecated Prefer [fetchSwimmingReservations]; tab must be one of [VALID_RESERVATION_TABS]. */
suspend fun fetchSwimmingReservationsByTab(
    tab: String,
    dogOwnerId: Int? = null
): Pair<List<SwimmingReservationItem>, String?> {
    val (page, err) = fetchSwimmingReservations(tab = tab, dogOwnerId = dogOwnerId)
    return (page?.items ?: emptyList()) to err
}

/**
 * POST /reservation/approve — Staff/Admin. Body `{ "code": "<RSV-...>" }`.
 */
suspend fun approveReservation(code: String): Pair<Boolean, String?> = withContext(Dispatchers.IO) {
    val trimmed = code.trim()
    if (trimmed.isEmpty()) return@withContext false to "ต้องมีรหัสการจอง"
    val payload = JSONObject().apply { put("code", trimmed) }
    // Same order as [fetchSwimmingReservations]: proxy first so dev setups that only run Next (:3000) work.
    val endpoints = listOf(
        "$NEXT_PROXY_BASE_URL/api/reservation/approve",
        "$BACKEND_BASE_URL/reservation/approve"
    )
    postReservationAction(endpoints, payload)
}

/**
 * POST /reservation/confirm-pay-at-store — Staff/Admin only. Body `{ "code": "<RSV-...>" }`.
 * Use when the reservation is in pay-at-store flow (not [approveReservation] check-in approve).
 */
suspend fun confirmPayAtStore(code: String): Pair<Boolean, String?> = withContext(Dispatchers.IO) {
    val trimmed = code.trim()
    if (trimmed.isEmpty()) return@withContext false to "ต้องมีรหัสการจอง"
    val payload = JSONObject().apply { put("code", trimmed) }
    val endpoints = listOf(
        "$NEXT_PROXY_BASE_URL/api/reservation/confirm-pay-at-store",
        "$BACKEND_BASE_URL/reservation/confirm-pay-at-store"
    )
    postReservationAction(endpoints, payload)
}

/**
 * POST /reservation/cancel — Staff must send [dogOwnerId] + non-empty [cancelReason] (max 220).
 */
suspend fun cancelReservationStaff(
    code: String,
    dogOwnerId: Int,
    cancelReason: String
): Pair<Boolean, String?> = withContext(Dispatchers.IO) {
    val trimmedCode = code.trim()
    if (trimmedCode.isEmpty()) return@withContext false to "ต้องมีรหัสการจอง"
    val reason = cancelReason.trim()
    if (reason.isEmpty()) return@withContext false to "กรุณาระบุหมายเหตุการยกเลิก"
    if (reason.length > 220) return@withContext false to "หมายเหตุต้องไม่เกิน 220 ตัวอักษร"
    if (dogOwnerId <= 0) return@withContext false to "กรุณาระบุ dogOwnerId ของลูกค้า"
    val payload = JSONObject().apply {
        put("code", trimmedCode)
        put("dogOwnerId", dogOwnerId)
        put("cancelReason", reason)
    }
    val endpoints = listOf(
        "$NEXT_PROXY_BASE_URL/api/reservation/cancel",
        "$BACKEND_BASE_URL/reservation/cancel"
    )
    postReservationAction(endpoints, payload)
}

/**
 * POST /reservation/checkout — Staff/Admin. Body must include [code] and [dogOwnerId] (DTO validation).
 */
suspend fun checkoutReservation(code: String, dogOwnerId: Int): Pair<Boolean, String?> = withContext(Dispatchers.IO) {
    val trimmed = code.trim()
    if (trimmed.isEmpty()) return@withContext false to "ต้องมีรหัสการจอง"
    if (dogOwnerId <= 0) return@withContext false to "กรุณาระบุ dogOwnerId ของลูกค้า"
    val payload = JSONObject().apply {
        put("code", trimmed)
        put("dogOwnerId", dogOwnerId)
    }
    val endpoints = listOf(
        "$NEXT_PROXY_BASE_URL/api/reservation/checkout",
        "$BACKEND_BASE_URL/reservation/checkout"
    )
    postReservationAction(endpoints, payload)
}

private suspend fun postReservationAction(
    endpoints: List<String>,
    payload: JSONObject
): Pair<Boolean, String?> = withContext(Dispatchers.IO) {
    var lastError: String? = null
    for (endpoint in endpoints) {
        var retriedAfterRefresh = false
        while (true) {
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
                applyAuthHeader(this)
                connectTimeout = 15000
                readTimeout = 15000
            }
            try {
                conn.outputStream.bufferedWriter().use { it.write(payload.toString()) }
                val code = conn.responseCode
                val body = if (code in 200..299) conn.inputStream.bufferedReader().use { it.readText() }
                else conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
                if (code == 401 && !retriedAfterRefresh) {
                    retriedAfterRefresh = true
                    if (tryRefreshAccessToken()) continue
                }
                if (code !in 200..299) {
                    val parsed = runCatching {
                        val obj = JSONObject(body)
                        val msg = obj.opt("message")
                        when (msg) {
                            is JSONArray -> buildList {
                                for (i in 0 until msg.length()) {
                                    val s = msg.optString(i, "").trim()
                                    if (s.isNotBlank()) add(s)
                                }
                            }.joinToString(" ")
                            else -> obj.optString("message").ifBlank { obj.optString("error") }
                        }
                    }.getOrNull().orEmpty()
                    lastError = when (code) {
                        400 -> if (parsed.isNotBlank()) parsed else "คำขอไม่ถูกต้อง (400)"
                        401 -> "ไม่ได้ login หรือ token หมดอายุ"
                        403 -> "ไม่มีสิทธิ์ (ต้องเป็น Staff/Admin)"
                        else -> parsed.ifBlank { "HTTP $code" }
                    }
                    break
                }
                val json = if (body.isNotBlank()) runCatching { JSONObject(body) }.getOrNull() else null
                val success = when {
                    json != null -> json.optBoolean("success", false)
                    else -> true
                }
                if (!success) {
                    val msg = json?.optString("message")?.trim()?.takeIf { it.isNotEmpty() }
                        ?: "ดำเนินการไม่สำเร็จ"
                    lastError = msg
                    break
                }
                return@withContext true to null
            } catch (e: Exception) {
                lastError = e.message ?: "Request failed"
                break
            } finally {
                conn.disconnect()
            }
        }
    }
    false to (lastError ?: "Request failed")
}
