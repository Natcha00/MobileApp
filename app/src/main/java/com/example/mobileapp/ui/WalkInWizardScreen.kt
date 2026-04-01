package com.example.mobileapp.ui

import android.app.DatePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlin.random.Random
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

private val AppBg = Color(0xFFF7F4E8)
private val CardBg = Color(0xCCFFFFFF)
private val Accent = Color(0xFFF0A23A)
private val AccentSoft = Color(0xFFFFF2DE)
private val MutedText = Color(0x88000000)
private val RequiredColor = Color(0xFFD32F2F)

@Composable
private fun FieldLabel(text: String, required: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text)
        if (required) {
            Text(" *", color = RequiredColor, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun WalkInWizardScreen() {
    val isPreview = LocalInspectionMode.current
    val customer = remember { CustomerDraft(id = "1", name = "Current User") }
    val petOptions = remember { mutableStateListOf<PetPicked>() }

    var step by remember { mutableStateOf(Step.PET) }
    val selectedPets = remember { mutableStateListOf<PetPicked>() }
    var serviceType by remember { mutableStateOf<ServiceType?>(null) }
    var boardingForm by remember { mutableStateOf(BoardingFormState()) }
    var swimmingForm by remember { mutableStateOf(SwimmingFormState()) }
    var bookingDraft by remember { mutableStateOf<BookingDraft?>(null) }
    var successRef by remember { mutableStateOf("-") }
    var confirmError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    var petForm by remember { mutableStateOf(PetCreateForm()) }
    var petMode by remember { mutableStateOf("pick") } // "pick" | "create"
    var editingPetId by remember { mutableStateOf<Int?>(null) }
    var breedOptions by remember { mutableStateOf<List<BreedOption>>(emptyList()) }
    var breedLoadError by remember { mutableStateOf<String?>(null) }
    var coatTypeOptions by remember { mutableStateOf<List<String>>(emptyList()) }
    var petSaveError by remember { mutableStateOf<String?>(null) }
    var petSaving by remember { mutableStateOf(false) }
    var petListLoading by remember { mutableStateOf(false) }
    var petListError by remember { mutableStateOf<String?>(null) }
    var accessToken by remember { mutableStateOf(getGlobalAuthToken()) }

    LaunchedEffect(accessToken) {
        setGlobalAuthToken(accessToken)
    }

    suspend fun reloadBreeds() {
        val result = fetchBreedOptionsWithError()
        breedOptions = result.first
        breedLoadError = result.second
    }

    suspend fun reloadDogs() {
        if (isPreview) return
        petListLoading = true
        petListError = null
        val (dogs, error) = fetchDogs(
            dogOwnerId = customer.id.toIntOrNull()
        )
        petListLoading = false
        petListError = error
        if (dogs != null) {
            val selectedIds = selectedPets.map { it.id }.toSet()
            petOptions.clear()
            petOptions.addAll(dogs)
            selectedPets.removeAll { it.id !in petOptions.map { pet -> pet.id }.toSet() }
            val reselected = petOptions.filter { it.id in selectedIds }
            selectedPets.clear()
            selectedPets.addAll(reselected)
        }
    }

    LaunchedEffect(Unit) {
        if (isPreview) {
            petOptions.clear()
            petOptions.addAll(
                listOf(
                    PetPicked(1, "Milo"),
                    PetPicked(2, "Cookie"),
                    PetPicked(3, "Luna"),
                    PetPicked(4, "Coco")
                )
            )
            breedOptions = listOf(
                BreedOption(1, "ปอมเมอเรเนียน", "small"),
                BreedOption(2, "โกลเด้น รีทรีฟเวอร์", "large")
            )
            coatTypeOptions = listOf("ขนสั้น", "ขนยาว", "ขนสองชั้น")
            return@LaunchedEffect
        }
        reloadDogs()
        reloadBreeds()
        coatTypeOptions = fetchCoatTypeOptions()
    }

    val progress = when (step) {
        Step.PET -> 0.33f
        Step.SERVICE, Step.BOARDING, Step.SWIMMING -> 0.66f
        Step.CONFIRM, Step.SUCCESS -> 1f
    }

    fun resetAll() {
        step = Step.PET
        selectedPets.clear()
        serviceType = null
        bookingDraft = null
        boardingForm = BoardingFormState()
        swimmingForm = SwimmingFormState()
        successRef = "-"
        petForm = PetCreateForm()
        petMode = "pick"
        editingPetId = null
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBg)
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = Color.White),
            shape = MaterialTheme.shapes.medium
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("API Auth", fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = accessToken,
                    onValueChange = { accessToken = it },
                    label = { Text("Bearer Token") },
                    placeholder = { Text("Paste access token for 401 APIs") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text("Booking", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold)
        Text("Select pet / Select service / Confirm", color = MutedText)
        Spacer(modifier = Modifier.height(12.dp))
        ProgressTabs(step = step, progress = progress)
        Spacer(modifier = Modifier.height(12.dp))

        when (step) {
            Step.PET -> PetStep(
                petOptions = petOptions,
                selectedPets = selectedPets,
                petForm = petForm,
                petMode = petMode,
                editingPetId = editingPetId,
                onModeChange = { petMode = it },
                onFormChange = { petForm = it },
                onEditPet = { pet ->
                    editingPetId = pet.id
                    petMode = "create"
                    petForm = PetCreateForm(
                        name = pet.name,
                        gender = pet.gender,
                        breed = pet.breed,
                        breedId = null,
                        weightKg = pet.weightKg,
                        size = pet.size,
                        birthDate = pet.birthDate,
                        neuterStatus = pet.neuterStatus,
                        microchipStatus = pet.microchipStatus,
                        bloodType = pet.bloodType,
                        disease = pet.disease,
                        allergies = pet.allergies,
                        meals = pet.meals,
                        notes = pet.notes
                    )
                },
                onSavePet = {
                    val targetId = editingPetId
                    if (targetId == null) {
                        scope.launch {
                            petSaveError = null
                            petSaving = true
                            val createResult = createDog(
                                form = petForm,
                                dogOwnerId = customer.id.toIntOrNull()
                            )
                            petSaving = false
                            val created = createResult.first
                            if (created == null) {
                                petSaveError = createResult.second ?: "Create dog failed. Please check required fields/auth."
                                return@launch
                            }
                            petOptions.add(created)
                            petForm = PetCreateForm()
                            petMode = "pick"
                            editingPetId = null
                        }
                    } else {
                        val index = petOptions.indexOfFirst { it.id == targetId }
                        if (index >= 0) {
                            val old = petOptions[index]
                            petOptions[index] = old.copy(
                                name = petForm.name,
                                gender = petForm.gender,
                                breed = petForm.breed,
                                weightKg = petForm.weightKg,
                                size = petForm.size,
                                birthDate = petForm.birthDate,
                                neuterStatus = petForm.neuterStatus,
                                microchipStatus = petForm.microchipStatus,
                                bloodType = petForm.bloodType,
                                disease = petForm.disease,
                                allergies = petForm.allergies,
                                meals = petForm.meals,
                                notes = petForm.notes
                            )
                            val selectedIndex = selectedPets.indexOfFirst { it.id == targetId }
                            if (selectedIndex >= 0) {
                                selectedPets[selectedIndex] = petOptions[index]
                            }
                        }
                        petForm = PetCreateForm()
                        petMode = "pick"
                        editingPetId = null
                    }
                },
                breedOptions = breedOptions,
                breedLoadError = breedLoadError,
                onRetryBreedLoad = { scope.launch { reloadBreeds() } },
                coatTypeOptions = coatTypeOptions,
                saveError = petSaveError,
                saving = petSaving,
                listLoading = petListLoading,
                listError = petListError,
                onReloadDogs = { scope.launch { reloadDogs() } },
                onNext = { if (selectedPets.isNotEmpty()) step = Step.SERVICE }
            )

            Step.SERVICE -> ServiceStep(
                onBack = {
                    serviceType = null
                    bookingDraft = null
                    step = Step.PET
                },
                onPick = { picked ->
                    serviceType = picked
                    bookingDraft = null
                    step = if (picked == ServiceType.BOARDING) Step.BOARDING else Step.SWIMMING
                }
            )

            Step.BOARDING -> BoardingStep(
                form = boardingForm,
                pets = selectedPets.toList(),
                customerId = customer.id,
                onChange = { boardingForm = it },
                onBack = { step = Step.SERVICE },
                onNext = {
                    bookingDraft = BookingDraft(
                        serviceType = ServiceType.BOARDING,
                        summary = "Boarding ${boardingForm.startDate} ${boardingForm.startTime} -> ${boardingForm.endDate} ${boardingForm.endTime}",
                        start = "${boardingForm.startDate}T${boardingForm.startTime}:00",
                        end = "${boardingForm.endDate}T${boardingForm.endTime}:00",
                        packageName = planToPackage(boardingForm.plan),
                        remark = boardingForm.note
                    )
                    step = Step.CONFIRM
                }
            )

            Step.SWIMMING -> SwimmingStep(
                form = swimmingForm,
                pets = selectedPets.toList(),
                customerId = customer.id,
                onChange = { swimmingForm = it },
                onBack = { step = Step.SERVICE },
                onNext = {
                    val swimStart = toLocalOffsetIso(swimmingForm.dateISO, swimmingForm.selectedTime)
                    val swimEnd = runCatching {
                        toLocalOffsetIso(
                            swimmingForm.dateISO,
                            LocalTime.parse(swimmingForm.selectedTime).plusHours(1).toString()
                        )
                    }.getOrElse { toLocalOffsetIso(swimmingForm.dateISO, swimmingForm.selectedTime) }
                    bookingDraft = BookingDraft(
                        serviceType = ServiceType.SWIMMING,
                        summary = "Swimming ${swimmingForm.dateISO} at ${swimmingForm.selectedTime}",
                        start = swimStart,
                        end = swimEnd,
                        packageName = swimmingPackageName(swimmingForm),
                        remark = swimmingForm.note
                    )
                    step = Step.CONFIRM
                }
            )

            Step.CONFIRM -> ConfirmStep(
                customer = customer,
                pets = selectedPets.toList(),
                booking = bookingDraft,
                errorMessage = confirmError,
                onBack = {
                    confirmError = null
                    step = if (serviceType == ServiceType.BOARDING) Step.BOARDING else Step.SWIMMING
                },
                onConfirm = {
                    val draft = bookingDraft
                    if (draft == null) return@ConfirmStep
                    scope.launch {
                        confirmError = null
                        val ref = if (draft.serviceType == ServiceType.BOARDING) {
                            createReservation(
                                dogIds = selectedPets.map { it.id },
                                offeringType = "boarding",
                                start = draft.start,
                                end = draft.end,
                                packageName = draft.packageName,
                                remark = draft.remark,
                                dogOwnerId = customer.id.toIntOrNull()
                            )
                        } else {
                            createReservation(
                                dogIds = selectedPets.map { it.id },
                                offeringType = "swimming",
                                start = draft.start,
                                end = draft.end,
                                packageName = draft.packageName,
                                remark = draft.remark,
                                dogOwnerId = customer.id.toIntOrNull()
                            )
                        }
                        val reservationRef = ref.first
                        if (reservationRef == null) {
                            confirmError = ref.second ?: "Create reservation failed. Please check backend/auth."
                        } else {
                            successRef = reservationRef
                            step = Step.SUCCESS
                        }
                    }
                }
            )

            Step.SUCCESS -> SuccessStep(
                refCode = successRef,
                onReset = ::resetAll
            )
        }
    }
}

@Preview(showBackground = true, showSystemUi = true)
@Composable
private fun WalkInWizardScreenPreview() {
    MaterialTheme {
        WalkInWizardScreen()
    }
}

@Composable
private fun ProgressTabs(step: Step, progress: Float) {
    Card(
        colors = CardDefaults.cardColors(containerColor = CardBg),
        shape = MaterialTheme.shapes.large
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("1 Pet", color = if (step == Step.PET) Color.Black else MutedText, fontWeight = FontWeight.Bold)
                Text("2 Service", color = if (step == Step.SERVICE) Color.Black else MutedText, fontWeight = FontWeight.Bold)
                Text("3 Confirm", color = if (step == Step.CONFIRM) Color.Black else MutedText, fontWeight = FontWeight.Bold)
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .background(Color(0x12000000), shape = MaterialTheme.shapes.small)
            ) {
                Spacer(
                    modifier = Modifier
                        .fillMaxWidth(progress)
                        .height(8.dp)
                        .background(Accent, shape = MaterialTheme.shapes.small)
                )
            }
        }
    }
}

@Composable
private fun PetStep(
    petOptions: List<PetPicked>,
    selectedPets: MutableList<PetPicked>,
    petForm: PetCreateForm,
    petMode: String,
    editingPetId: Int?,
    onModeChange: (String) -> Unit,
    onFormChange: (PetCreateForm) -> Unit,
    onEditPet: (PetPicked) -> Unit,
    onSavePet: () -> Unit,
    breedOptions: List<BreedOption>,
    breedLoadError: String?,
    onRetryBreedLoad: () -> Unit,
    coatTypeOptions: List<String>,
    saveError: String?,
    saving: Boolean,
    listLoading: Boolean,
    listError: String?,
    onReloadDogs: () -> Unit,
    onNext: () -> Unit
) {
    var breedExpanded by remember { mutableStateOf(false) }
    val listErrorText = listError
    val breedErrorText = breedLoadError
    val saveErrorText = saveError

    Card(
        colors = CardDefaults.cardColors(containerColor = CardBg),
        shape = MaterialTheme.shapes.large
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Step 1: Pet", fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { onModeChange("pick") },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (petMode == "pick") Accent else Color.White,
                        contentColor = if (petMode == "pick") Color.White else Color.Black
                    )
                ) { Text("เลือกสุนัข") }
                Button(
                    onClick = { onModeChange("create") },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (petMode == "create") Accent else Color.White,
                        contentColor = if (petMode == "create") Color.White else Color.Black
                    )
                ) { Text(if (editingPetId == null) "เพิ่มสุนัข" else "แก้ไขข้อมูล") }
            }

            if (petMode == "pick") {
                when {
                    listLoading -> Text("Loading dogs...", style = MaterialTheme.typography.bodySmall, color = MutedText)
                    !listErrorText.isNullOrBlank() -> {
                        Text(listErrorText, style = MaterialTheme.typography.bodySmall, color = RequiredColor)
                        TextButton(onClick = onReloadDogs) { Text("ลองโหลดสุนัขใหม่") }
                    }
                    petOptions.isEmpty() -> Text("No dogs found for this owner.", style = MaterialTheme.typography.bodySmall, color = MutedText)
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.height(220.dp)) {
                    items(petOptions) { pet ->
                        val checked = selectedPets.any { it.id == pet.id }
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (checked) AccentSoft else Color.White
                            ),
                            shape = MaterialTheme.shapes.medium
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { isChecked ->
                                        if (isChecked) {
                                            if (!selectedPets.any { it.id == pet.id }) selectedPets.add(pet)
                                        } else {
                                            selectedPets.removeAll { it.id == pet.id }
                                        }
                                    }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(pet.name, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        text = "${pet.breed.ifBlank { "-" }}  ${pet.weightKg.ifBlank { "-" }} kg",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MutedText
                                    )
                                }
                                TextButton(onClick = { onEditPet(pet) }) { Text("แก้ไข", color = Accent) }
                            }
                        }
                    }
                }
                Button(
                    onClick = onNext,
                    enabled = selectedPets.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.White)
                ) {
                    Text("Next")
                }
            } else {
                Text("* ช่องที่ต้องกรอก", color = RequiredColor, style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = petForm.name,
                    onValueChange = { onFormChange(petForm.copy(name = it)) },
                    label = { FieldLabel("ชื่อสัตว์เลี้ยง", required = true) }
                )
                OptionPickerField(
                    label = "เพศ",
                    value = petForm.gender,
                    required = true,
                    options = listOf("male", "female"),
                    displayMapper = { if (it == "male") "ผู้" else "เมีย" },
                    placeholder = "เลือกเพศ",
                    onPick = { onFormChange(petForm.copy(gender = it)) }
                )
                Column {
                    OutlinedTextField(
                        value = petForm.breed,
                        onValueChange = {},
                        readOnly = true,
                        modifier = Modifier.fillMaxWidth(),
                        label = { FieldLabel("พันธุ์", required = true) },
                        placeholder = { Text("เลือกพันธุ์จากรายการ") }
                    )
                    Button(
                        onClick = { breedExpanded = true },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)
                    ) {
                        Text(if (petForm.breed.isBlank()) "เลือกพันธุ์" else "เปลี่ยนพันธุ์")
                    }
                    if (breedExpanded) {
                        AlertDialog(
                            onDismissRequest = { breedExpanded = false },
                            title = { Text("เลือกพันธุ์สุนัข") },
                            text = {
                                LazyColumn(
                                    modifier = Modifier.height(280.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    items(breedOptions) { b ->
                                        Button(
                                            onClick = {
                                                onFormChange(
                                                    petForm.copy(
                                                        breed = b.nameTh,
                                                        breedId = b.id,
                                                        size = if (b.size == "large") "ใหญ่" else "เล็ก"
                                                    )
                                                )
                                                breedExpanded = false
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = if (petForm.breedId == b.id) AccentSoft else Color.White,
                                                contentColor = Color.Black
                                            )
                                        ) {
                                            Text(b.nameTh)
                                        }
                                    }
                                }
                            },
                            confirmButton = {
                                TextButton(onClick = { breedExpanded = false }) {
                                    Text("ปิด")
                                }
                            }
                        )
                    }
                    if (!breedErrorText.isNullOrBlank()) {
                        Text(
                            "โหลดสายพันธุ์ไม่สำเร็จ: $breedErrorText",
                            color = RequiredColor,
                            style = MaterialTheme.typography.bodySmall
                        )
                        TextButton(onClick = {
                            onRetryBreedLoad()
                        }) {
                            Text("ลองโหลดใหม่")
                        }
                    }
                }
                OptionPickerField(
                    label = "ประเภทขน",
                    value = petForm.coatType,
                    required = true,
                    options = if (coatTypeOptions.isNotEmpty()) coatTypeOptions else listOf("ขนสั้น", "ขนยาว", "ขนสองชั้น"),
                    placeholder = "เลือกประเภทขน",
                    onPick = { onFormChange(petForm.copy(coatType = it)) }
                )
                OutlinedTextField(
                    value = petForm.weightKg,
                    onValueChange = { onFormChange(petForm.copy(weightKg = it)) },
                    label = { FieldLabel("น้ำหนัก (กก.)", required = true) }
                )
                OutlinedTextField(
                    value = petForm.birthDate,
                    onValueChange = { onFormChange(petForm.copy(birthDate = it)) },
                    label = { FieldLabel("วันเกิด (YYYY-MM-DD)") }
                )
                OptionPickerField(
                    label = "ทำหมัน",
                    value = petForm.neuterStatus,
                    required = true,
                    options = listOf("ยังไม่เคยทำหมัน", "ทำหมันแล้ว"),
                    placeholder = "เลือกสถานะการทำหมัน",
                    onPick = { onFormChange(petForm.copy(neuterStatus = it)) }
                )
                OptionPickerField(
                    label = "ไมโครชิป",
                    value = petForm.microchipStatus,
                    required = true,
                    options = listOf("ไม่มี", "มี"),
                    placeholder = "เลือกสถานะไมโครชิป",
                    onPick = { onFormChange(petForm.copy(microchipStatus = it)) }
                )
                OutlinedTextField(
                    value = petForm.disease,
                    onValueChange = { onFormChange(petForm.copy(disease = it)) },
                    label = { FieldLabel("โรคประจำตัว") }
                )
                OutlinedTextField(
                    value = petForm.allergies,
                    onValueChange = { onFormChange(petForm.copy(allergies = it)) },
                    label = { FieldLabel("สิ่งที่แพ้") }
                )
                OutlinedTextField(
                    value = petForm.notes,
                    onValueChange = { onFormChange(petForm.copy(notes = it)) },
                    label = { FieldLabel("รายละเอียดเพิ่มเติม") }
                )
                Text("มื้ออาหาร", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = petForm.meals.breakfast,
                        onCheckedChange = { onFormChange(petForm.copy(meals = petForm.meals.copy(breakfast = it))) }
                    )
                    Text("เช้า")
                    Checkbox(
                        checked = petForm.meals.lateMorning,
                        onCheckedChange = { onFormChange(petForm.copy(meals = petForm.meals.copy(lateMorning = it))) }
                    )
                    Text("สาย")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = petForm.meals.lunch,
                        onCheckedChange = { onFormChange(petForm.copy(meals = petForm.meals.copy(lunch = it))) }
                    )
                    Text("เที่ยง")
                    Checkbox(
                        checked = petForm.meals.afternoon,
                        onCheckedChange = { onFormChange(petForm.copy(meals = petForm.meals.copy(afternoon = it))) }
                    )
                    Text("บ่าย")
                    Checkbox(
                        checked = petForm.meals.dinner,
                        onCheckedChange = { onFormChange(petForm.copy(meals = petForm.meals.copy(dinner = it))) }
                    )
                    Text("เย็น")
                }
                Button(
                    onClick = onSavePet,
                    enabled = !saving &&
                        petForm.name.isNotBlank() &&
                        petForm.gender.isNotBlank() &&
                        petForm.breedId != null &&
                        petForm.weightKg.isNotBlank() &&
                        petForm.coatType.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.White)
                ) {
                    Text(
                        if (saving) "กำลังบันทึก..."
                        else if (editingPetId == null) "บันทึกสุนัขใหม่" else "บันทึกการแก้ไข"
                    )
                }
                if (!saveErrorText.isNullOrBlank()) {
                    Text(saveErrorText, color = RequiredColor, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun ServiceStep(onBack: () -> Unit, onPick: (ServiceType) -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = CardBg), shape = MaterialTheme.shapes.large) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Step 2: Select service", fontWeight = FontWeight.SemiBold)
            Button(
                modifier = Modifier.fillMaxWidth(),
                onClick = { onPick(ServiceType.SWIMMING) },
                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.White)
            ) {
                Text("Swimming")
            }
            Spacer(modifier = Modifier.height(8.dp))
            Button(
                modifier = Modifier.fillMaxWidth(),
                onClick = onBack,
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)
            ) {
                Text("Back")
            }
        }
    }
}

@Composable
private fun BoardingStep(
    form: BoardingFormState,
    pets: List<PetPicked>,
    customerId: String,
    onChange: (BoardingFormState) -> Unit,
    onBack: () -> Unit,
    onNext: () -> Unit
) {
    val isPreview = LocalInspectionMode.current
    val nights = calcNights(form.startDate, form.endDate)
    val canContinue = form.startDate.isNotBlank() && form.endDate.isNotBlank() && nights > 0
    var availability by remember { mutableStateOf<BoardingAvailability?>(null) }
    var availabilityError by remember { mutableStateOf<String?>(null) }
    var availabilityLoading by remember { mutableStateOf(false) }
    var pricing by remember { mutableStateOf<BoardingPricing?>(null) }
    var pricingError by remember { mutableStateOf<String?>(null) }
    var pricingLoading by remember { mutableStateOf(false) }
    val availabilityErrorText = availabilityError
    val pricingErrorText = pricingError

    LaunchedEffect(form.startDate) {
        if (form.endDate.isNotBlank() && form.endDate <= form.startDate) {
            onChange(form.copy(endDate = ""))
        }
    }

    LaunchedEffect(form.startDate, form.endDate, form.startTime, form.endTime, form.plan, pets, customerId) {
        if (isPreview) {
            availability = BoardingAvailability(available = true, message = "Preview: room available")
            pricing = BoardingPricing(
                total = 1200.0,
                dogItems = listOf(
                    BoardingDogPrice("Milo", 600.0),
                    BoardingDogPrice("Luna", 600.0)
                )
            )
            availabilityError = null
            pricingError = null
            availabilityLoading = false
            pricingLoading = false
            return@LaunchedEffect
        }
        val baseCanCheck = pets.isNotEmpty() && canContinue && customerId.isNotBlank()
        if (!baseCanCheck) {
            availability = null
            availabilityError = null
            pricing = null
            pricingError = null
            return@LaunchedEffect
        }
        availabilityLoading = true
        availabilityError = null
        availability = fetchBoardingAvailability(
            dogIds = pets.map { it.id },
            start = "${form.startDate}T${form.startTime}:00",
            end = "${form.endDate}T${form.endTime}:00",
            packageName = planToPackage(form.plan),
            dogOwnerId = customerId
        )
        availabilityLoading = false
        if (availability == null) {
            availabilityError = "Failed to check availability"
            pricing = null
            return@LaunchedEffect
        }
        if (availability?.available == true) {
            pricingLoading = true
            pricingError = null
            pricing = fetchBoardingPricing(
                dogIds = pets.map { it.id },
                start = "${form.startDate}T${form.startTime}:00",
                end = "${form.endDate}T${form.endTime}:00",
                packageName = planToPackage(form.plan),
                dogOwnerId = customerId
            )
            pricingLoading = false
            if (pricing == null) pricingError = "Failed to load pricing"
        } else {
            pricing = null
        }
    }

    Card(colors = CardDefaults.cardColors(containerColor = CardBg), shape = MaterialTheme.shapes.large) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Boarding Details", fontWeight = FontWeight.SemiBold)
            Text("* Required fields", color = RequiredColor, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                DatePickerField(
                    label = "Check-in",
                    value = form.startDate,
                    required = true,
                    modifier = Modifier.weight(1f),
                    minDate = LocalDate.now(),
                    onDatePicked = { onChange(form.copy(startDate = it)) }
                )
                DatePickerField(
                    label = "Check-out",
                    value = form.endDate,
                    required = true,
                    modifier = Modifier.weight(1f),
                    minDate = runCatching {
                        if (form.startDate.isBlank()) LocalDate.now() else LocalDate.parse(form.startDate).plusDays(1)
                    }.getOrDefault(LocalDate.now()),
                    onDatePicked = { onChange(form.copy(endDate = it)) }
                )
            }
            OutlinedTextField(value = form.startTime, onValueChange = { onChange(form.copy(startTime = it)) }, label = { FieldLabel("Start Time") })
            OutlinedTextField(value = form.endTime, onValueChange = { onChange(form.copy(endTime = it)) }, label = { FieldLabel("End Time") })

            Text("Package", fontWeight = FontWeight.SemiBold)
            BoardingPlanSelector(
                plan = form.plan,
                onSelect = { onChange(form.copy(plan = it)) }
            )
            Card(
                colors = CardDefaults.cardColors(containerColor = AccentSoft),
                shape = MaterialTheme.shapes.medium
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        when (form.plan) {
                            1 -> "แบบ 1: มาตรฐาน (1 ตัว/ห้อง)"
                            2 -> "แบบ 2: นอนด้วยกัน (แชร์ห้อง)"
                            else -> "แบบ 3: VIP บ้านเดี่ยว"
                        },
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        if (nights > 0) "ระยะเวลาเข้าพัก $nights คืน" else "เลือกวันเข้า-ออกเพื่อคำนวณจำนวนคืน",
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedText
                    )
                }
            }

            when {
                availabilityLoading -> Text("Checking availability...", style = MaterialTheme.typography.bodySmall, color = MutedText)
                !availabilityErrorText.isNullOrBlank() -> Text(
                    availabilityErrorText,
                    style = MaterialTheme.typography.bodySmall,
                    color = RequiredColor
                )
                availability?.available == true -> Text(
                    availability?.message ?: "Room available for all nights",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF1B5E20)
                )
                availability?.available == false -> Text(
                    availability?.message ?: "Room not available",
                    style = MaterialTheme.typography.bodySmall,
                    color = RequiredColor
                )
            }

            when {
                pricingLoading -> Text("Loading pricing...", style = MaterialTheme.typography.bodySmall, color = MutedText)
                !pricingErrorText.isNullOrBlank() -> Text(
                    pricingErrorText,
                    style = MaterialTheme.typography.bodySmall,
                    color = RequiredColor
                )
                pricing != null -> Card(
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    shape = MaterialTheme.shapes.medium
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Estimated total: ${pricing?.total?.toInt() ?: 0} THB", fontWeight = FontWeight.Bold)
                        pricing?.dogItems?.forEach {
                            Text("- ${it.name}: ${it.subtotal.toInt()} THB", style = MaterialTheme.typography.bodySmall, color = MutedText)
                        }
                    }
                }
            }

            OutlinedTextField(
                value = form.note,
                onValueChange = { onChange(form.copy(note = it)) },
                label = { FieldLabel("Note") }
            )

            Row {
                Button(modifier = Modifier.weight(1f), onClick = onBack, colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)) { Text("Back") }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    modifier = Modifier.weight(1f),
                    onClick = onNext,
                    enabled = canContinue && availability?.available == true,
                    colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.White)
                ) { Text("Continue") }
            }
            if (!canContinue || availability?.available == false) {
                Text("Please select valid dates and availability", color = RequiredColor, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun BoardingPlanSelector(plan: Int, onSelect: (Int) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.White, shape = MaterialTheme.shapes.medium)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        val labels = listOf(1 to "แบบ 1", 2 to "แบบ 2", 3 to "VIP")
        labels.forEach { (value, label) ->
            val active = plan == value
            Button(
                onClick = { onSelect(value) },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (active) Accent else Color.Transparent,
                    contentColor = if (active) Color.White else Color.Black
                )
            ) {
                Text(label)
            }
        }
    }
}

private fun calcNights(start: String, end: String): Long {
    return try {
        if (start.isBlank() || end.isBlank()) return 0
        val s = LocalDate.parse(start)
        val e = LocalDate.parse(end)
        val diff = ChronoUnit.DAYS.between(s, e)
        if (diff <= 0) 0 else diff
    } catch (_: Exception) {
        0
    }
}

private fun toLocalOffsetIso(date: String, time: String): String {
    val parsedDate = LocalDate.parse(date)
    val parsedTime = LocalTime.parse(time)
    val localDateTime = LocalDateTime.of(parsedDate, parsedTime)
    val zone = ZoneId.systemDefault()
    val offset = zone.rules.getOffset(localDateTime)
    val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX")
    return localDateTime.atOffset(offset).format(formatter)
}

@Composable
private fun SwimmingStep(
    form: SwimmingFormState,
    pets: List<PetPicked>,
    customerId: String,
    onChange: (SwimmingFormState) -> Unit,
    onBack: () -> Unit,
    onNext: () -> Unit
) {
    val isPreview = LocalInspectionMode.current
    val slotTimes = listOf(
        "09:00", "10:00", "11:00",
        "12:00", "13:00", "14:00",
        "15:00", "16:00", "17:00"
    )
    var pricing by remember { mutableStateOf<SwimmingPricingResponse?>(null) }
    var pricingError by remember { mutableStateOf<String?>(null) }
    var pricingLoading by remember { mutableStateOf(false) }
    val pricingErrorText = pricingError

    LaunchedEffect(form.dateISO, form.isVip, pets, customerId) {
        if (isPreview) {
            pricing = SwimmingPricingResponse(
                hasDogInReservationInPeriod = false,
                slots = listOf(
                    SwimmingSlot("09:00", remaining = 2, isFull = false, isEverReserved = false, sizeBookedLarge = 0, sizeBookedSmall = 1),
                    SwimmingSlot("10:00", remaining = 0, isFull = true, isEverReserved = true, sizeBookedLarge = 1, sizeBookedSmall = 1)
                ),
                pricing = SwimmingPricing(
                    total = 700.0,
                    items = listOf(SwimmingPricingItem(dogId = 1, name = "Milo", breed = "Poodle", price = 700.0))
                ),
                lines = listOf(ReservationPreviewLine(label = "Swimming package", amount = 700.0)),
                rules = SwimmingRuleHints(
                    ownerPlayHint = "ฟรี (เลือกได้)",
                    slotHint = "เลือกรอบที่เหมาะสมกับจำนวนและขนาดสุนัข"
                ),
                petsSummary = SwimmingPetsSummary(total = 1, small = 1, large = 0, label = "สุนัขเล็ก 1")
            )
            pricingError = null
            pricingLoading = false
            return@LaunchedEffect
        }
        if (form.dateISO.isBlank() || pets.isEmpty()) {
            pricing = null
            pricingError = null
            return@LaunchedEffect
        }
        pricingLoading = true
        pricingError = null
        val (result, error) = fetchSwimmingPricing(
            dogIds = pets.map { it.id },
            date = form.dateISO,
            packageName = swimmingPackageName(form),
            dogOwnerId = customerId.toIntOrNull()
        )
        pricing = result
        pricingError = error
        pricingLoading = false
    }

    Card(colors = CardDefaults.cardColors(containerColor = CardBg), shape = MaterialTheme.shapes.large) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Swimming Details", fontWeight = FontWeight.SemiBold)
            Text("* Required fields", color = RequiredColor, style = MaterialTheme.typography.bodySmall)
            DatePickerField(
                label = "Date",
                value = form.dateISO,
                required = true,
                minDate = LocalDate.now(),
                onDatePicked = { onChange(form.copy(dateISO = it)) }
            )
            Text("เลือกรอบเวลา *", fontWeight = FontWeight.SemiBold)
            if (!pricing?.rules?.slotHint.isNullOrBlank()) {
                Text(
                    pricing?.rules?.slotHint.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedText
                )
            }
            slotTimes.chunked(3).forEach { rowSlots ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    rowSlots.forEach { slot ->
                        val slotInfo = pricing?.slots?.firstOrNull { it.time == slot }
                        val disabled = slotInfo?.isFull == true
                        val active = form.selectedTime == slot
                        Button(
                            onClick = { onChange(form.copy(selectedTime = slot)) },
                            enabled = !disabled,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (active) Accent else Color.White,
                                contentColor = if (active) Color.White else if (disabled) Color(0x66000000) else Color.Black
                            )
                        ) {
                            Text(slot)
                        }
                    }
                    repeat(3 - rowSlots.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }

            if (form.selectedTime.isNotBlank()) {
                Text(
                    "รอบที่เลือก: ${form.selectedTime}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedText
                )
            }
            when {
                pricingLoading -> Text("Loading swimming pricing...", style = MaterialTheme.typography.bodySmall, color = MutedText)
                !pricingErrorText.isNullOrBlank() -> Text(
                    pricingErrorText,
                    style = MaterialTheme.typography.bodySmall,
                    color = RequiredColor
                )
                pricing?.hasDogInReservationInPeriod == true -> Text(
                    "Warning: one or more selected dogs already has a reservation on this date.",
                    style = MaterialTheme.typography.bodySmall,
                    color = RequiredColor
                )
            }
            val selectedSlotInfo = pricing?.slots?.firstOrNull { it.time == form.selectedTime }
            if (selectedSlotInfo?.isEverReserved == true) {
                Text(
                    "Warning: selected dog has already reserved this slot.",
                    style = MaterialTheme.typography.bodySmall,
                    color = RequiredColor
                )
            }
            if (selectedSlotInfo != null) {
                Text(
                    "Remaining slots: ${selectedSlotInfo.remaining}",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (selectedSlotInfo.isFull) RequiredColor else Color(0xFF1B5E20)
                )
                Text(
                    "Size booked — large: ${selectedSlotInfo.sizeBookedLarge}, small: ${selectedSlotInfo.sizeBookedSmall}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedText
                )
            }
            if (pricing?.pricing != null && form.selectedTime.isNotBlank()) {
                val totalEstimate = pricing?.pricing?.total ?: 0.0
                val priceBreakdown = pricing?.pricing?.items.orEmpty()
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0x1A000000)),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("สรุป", fontWeight = FontWeight.ExtraBold)
                        Text(
                            "รายละเอียดราคาประมาณ",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color.White),
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (priceBreakdown.isNotEmpty()) {
                                    priceBreakdown.forEach { item ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                "${item.name} (${item.breed.ifBlank { "-" }})",
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                "${item.price.toInt()} THB",
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                } else {
                                    pets.forEach { pet ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                pet.name,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                "-",
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                                val previewLines = pricing?.lines.orEmpty()
                                if (previewLines.isNotEmpty()) {
                                    HorizontalDivider()
                                    previewLines.forEach { line ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(line.label, style = MaterialTheme.typography.bodySmall, color = MutedText)
                                            Text("${line.amount.toInt()} THB", style = MaterialTheme.typography.bodySmall, color = MutedText)
                                        }
                                    }
                                }
                                HorizontalDivider()
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("รวมทั้งหมด (ประมาณ)", fontWeight = FontWeight.Bold)
                                    Text(
                                        "${totalEstimate.toInt()} THB",
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Accent
                                    )
                                }
                            }
                        }
                        Text(
                            "* ราคานี้เป็นราคาโดยประมาณ ราคาจริงจะอิงจากน้ำหนักที่ชั่งที่ร้าน",
                            style = MaterialTheme.typography.bodySmall,
                            color = MutedText
                        )
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = form.isVip, onCheckedChange = { onChange(form.copy(isVip = it)) })
                Spacer(modifier = Modifier.width(8.dp))
                Text("VIP")
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = form.ownerPlay, onCheckedChange = { onChange(form.copy(ownerPlay = it)) })
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    if (!pricing?.rules?.ownerPlayHint.isNullOrBlank()) {
                        "Owner Play (${pricing?.rules?.ownerPlayHint})"
                    } else {
                        "Owner Play"
                    }
                )
            }
            OutlinedTextField(value = form.note, onValueChange = { onChange(form.copy(note = it)) }, label = { FieldLabel("Note") })

            Row {
                Button(modifier = Modifier.weight(1f), onClick = onBack, colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)) { Text("Back") }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    modifier = Modifier.weight(1f),
                    onClick = onNext,
                    enabled = form.dateISO.isNotBlank() &&
                        form.selectedTime.isNotBlank() &&
                        (selectedSlotInfo?.isFull != true) &&
                        (selectedSlotInfo?.isEverReserved != true),
                    colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.White)
                ) { Text("Continue") }
            }
        }
    }
}

@Composable
private fun DatePickerField(
    label: String,
    value: String,
    required: Boolean = false,
    modifier: Modifier = Modifier,
    minDate: LocalDate = LocalDate.now(),
    onDatePicked: (String) -> Unit
) {
    val context = LocalContext.current
    val initialDate = runCatching {
        if (value.isBlank()) minDate else LocalDate.parse(value)
    }.getOrDefault(minDate)

    val displayValue = if (value.isBlank()) "Select date" else value

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FieldLabel(label, required = required)
        Button(
            onClick = {
                val picker = DatePickerDialog(
                    context,
                    { _, year, month, dayOfMonth ->
                        val picked = LocalDate.of(year, month + 1, dayOfMonth)
                        val finalDate = if (picked.isBefore(minDate)) minDate else picked
                        onDatePicked(finalDate.toString())
                    },
                    initialDate.year,
                    initialDate.monthValue - 1,
                    initialDate.dayOfMonth
                )
                picker.datePicker.minDate = minDate.toEpochDay() * 24 * 60 * 60 * 1000
                picker.show()
            },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)
        ) {
            Text(displayValue)
        }
    }
}

@Composable
private fun OptionPickerField(
    label: String,
    value: String,
    required: Boolean = false,
    options: List<String>,
    placeholder: String = "เลือกข้อมูล",
    displayMapper: (String) -> String = { it },
    onPick: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedTextField(
            value = if (value.isBlank()) "" else displayMapper(value),
            onValueChange = {},
            readOnly = true,
            modifier = Modifier.fillMaxWidth(),
            label = { FieldLabel(label, required = required) },
            placeholder = { Text(placeholder) }
        )
        Button(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)
        ) {
            Text(if (value.isBlank()) "เลือก" else "เปลี่ยน")
        }
        if (expanded) {
            AlertDialog(
                onDismissRequest = { expanded = false },
                title = { Text(label) },
                text = {
                    LazyColumn(
                        modifier = Modifier.height(260.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(options) { option ->
                            Button(
                                onClick = {
                                    onPick(option)
                                    expanded = false
                                },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (option == value) AccentSoft else Color.White,
                                    contentColor = Color.Black
                                )
                            ) {
                                Text(displayMapper(option))
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { expanded = false }) { Text("ปิด") }
                }
            )
        }
    }
}

@Composable
private fun ConfirmStep(
    customer: CustomerDraft,
    pets: List<PetPicked>,
    booking: BookingDraft?,
    errorMessage: String?,
    onBack: () -> Unit,
    onConfirm: () -> Unit
) {
    Card(colors = CardDefaults.cardColors(containerColor = CardBg), shape = MaterialTheme.shapes.large) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Confirm Booking", fontWeight = FontWeight.SemiBold)
            Text("Customer: ${customer.name}")
            Text("Pets: ${pets.joinToString { it.name }}")
            Text("Service: ${booking?.serviceType ?: "-"}")
            Text("Detail: ${booking?.summary ?: "-"}")
            if (!errorMessage.isNullOrBlank()) {
                Text(errorMessage, color = RequiredColor, style = MaterialTheme.typography.bodySmall)
            }

            Row {
                Button(modifier = Modifier.weight(1f), onClick = onBack, colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)) { Text("Back") }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    modifier = Modifier.weight(1f),
                    onClick = onConfirm,
                    enabled = booking != null,
                    colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.White)
                ) { Text("Confirm") }
            }
        }
    }
}

@Composable
private fun SuccessStep(refCode: String, onReset: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = CardBg), shape = MaterialTheme.shapes.large) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Success", fontWeight = FontWeight.SemiBold)
            Text("Reference Code: $refCode")
            Button(
                modifier = Modifier.fillMaxWidth(),
                onClick = onReset,
                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.White)
            ) {
                Text("Create New Booking")
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ServiceStepPreview() {
    ServiceStep(onBack = {}, onPick = {})
}

@Preview(showBackground = true)
@Composable
private fun BoardingStepPreview() {
    BoardingStep(
        form = BoardingFormState(
            startDate = LocalDate.now().toString(),
            endDate = LocalDate.now().plusDays(2).toString(),
            startTime = "09:00",
            endTime = "18:00",
            plan = 2,
            note = "Preview note"
        ),
        pets = listOf(PetPicked(1, "Milo", size = "เล็ก")),
        customerId = "1",
        onChange = {},
        onBack = {},
        onNext = {}
    )
}

@Preview(showBackground = true)
@Composable
private fun SwimmingStepPreview() {
    SwimmingStep(
        form = SwimmingFormState(
            dateISO = LocalDate.now().toString(),
            selectedTime = "10:00",
            isVip = false,
            ownerPlay = true,
            note = "Preview swimming"
        ),
        pets = listOf(PetPicked(1, "Milo")),
        customerId = "1",
        onChange = {},
        onBack = {},
        onNext = {}
    )
}

@Preview(showBackground = true)
@Composable
private fun ConfirmStepPreview() {
    ConfirmStep(
        customer = CustomerDraft("1", "Demo User"),
        pets = listOf(PetPicked(1, "Milo"), PetPicked(2, "Luna")),
        booking = BookingDraft(serviceType = ServiceType.BOARDING, summary = "2 nights boarding"),
        errorMessage = null,
        onBack = {},
        onConfirm = {}
    )
}

@Preview(showBackground = true)
@Composable
private fun SuccessStepPreview() {
    SuccessStep(refCode = "WALK-123456", onReset = {})
}
