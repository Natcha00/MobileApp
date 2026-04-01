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
    val statusLabel: String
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
    val conn = (URL("$BACKEND_BASE_URL/dog-owner/refresh-token").openConnection() as HttpURLConnection).apply {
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

suspend fun fetchSwimmingReservationsByTab(
    tab: String,
    dogOwnerId: Int? = null
): Pair<List<SwimmingReservationItem>, String?> = withContext(Dispatchers.IO) {
    val normalizedTab = tab.trim().uppercase()
    if (normalizedTab !in setOf("PENDING", "PAY_AT_STORE", "CHECK_IN", "FINISHED")) {
        return@withContext emptyList<SwimmingReservationItem>() to "Invalid tab: $tab"
    }
    val params = buildList {
        add("tab=${urlEncode(normalizedTab)}")
        if (dogOwnerId != null) add("dogOwnerId=$dogOwnerId")
    }.joinToString("&")
    val endpoints = listOf(
        "$NEXT_PROXY_BASE_URL/api/reservation?$params",
        "$BACKEND_BASE_URL/reservation?$params"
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
                val json = JSONObject(body)
                val items = json.optJSONArray("items") ?: JSONArray()
                val result = buildList {
                    for (i in 0 until items.length()) {
                        val item = items.optJSONObject(i) ?: continue
                        val serviceType = item.optString("serviceType", "").trim().lowercase()
                        if (serviceType != "swimming") continue
                        val timeSlotObj = item.optJSONObject("timeSlot")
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
                                statusLabel = item.optString("statusLabel", item.optString("status", ""))
                            )
                        )
                    }
                }
                return@withContext result to null
            } catch (e: Exception) {
                lastError = e.message ?: "Failed to load reservations."
                break
            } finally {
                conn.disconnect()
            }
        }
    }
    emptyList<SwimmingReservationItem>() to (lastError ?: "Failed to load reservations.")
}
