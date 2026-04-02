package com.example.mobileapp.ui

import java.time.LocalDate

enum class Step {
    CUSTOMER, PET, SERVICE, BOARDING, SWIMMING, CONFIRM, SUCCESS
}

enum class ServiceType {
    BOARDING, SWIMMING
}

data class PetPicked(
    val id: Int,
    val name: String,
    val gender: String = "",
    val breed: String = "",
    val weightKg: String = "",
    val size: String = "เล็ก",
    val birthDate: String = "",
    val neuterStatus: String = "ยังไม่เคยทำหมัน",
    val microchipStatus: String = "ไม่มี",
    val bloodType: String = "",
    val disease: String = "",
    val allergies: String = "",
    val meals: Meals = Meals(),
    val notes: String = ""
)

data class Meals(
    val breakfast: Boolean = false,
    val lateMorning: Boolean = false,
    val lunch: Boolean = false,
    val afternoon: Boolean = false,
    val dinner: Boolean = false
)

data class PetCreateForm(
    val name: String = "",
    val gender: String = "",
    val breed: String = "",
    val breedId: Int? = null,
    val coatType: String = "",
    val weightKg: String = "",
    val size: String = "เล็ก",
    val birthDate: String = "",
    val neuterStatus: String = "ยังไม่เคยทำหมัน",
    val microchipStatus: String = "ไม่มี",
    val bloodType: String = "",
    val disease: String = "",
    val allergies: String = "",
    val meals: Meals = Meals(),
    val notes: String = ""
)

data class CustomerDraft(
    val id: String = "",
    val firstName: String = "",
    val lastName: String = "",
    val phone: String = "",
    val email: String = "",
    val address: String = ""
) {
    val displayName: String
        get() = "${firstName.trim()} ${lastName.trim()}".trim().ifBlank { "ลูกค้า" }
}

val EMPTY_CUSTOMER = CustomerDraft()

data class BoardingFormState(
    val startDate: String = "",
    val endDate: String = "",
    val startTime: String = "09:00",
    val endTime: String = "18:00",
    val plan: Int = 1,
    val note: String = ""
)

data class SwimmingFormState(
    val dateISO: String = LocalDate.now().toString(),
    val selectedTime: String = "",
    val isVip: Boolean = false,
    val ownerPlay: Boolean = false,
    val note: String = ""
)

data class BookingDraft(
    val serviceType: ServiceType,
    val summary: String,
    val start: String? = null,
    val end: String? = null,
    val packageName: String? = null,
    val remark: String? = null
)
