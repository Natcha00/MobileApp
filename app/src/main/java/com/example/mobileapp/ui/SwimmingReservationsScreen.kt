package com.example.mobileapp.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private data class ReservationTabUi(
    val label: String,
    /** Sent as query tab; null = all statuses (omit param). */
    val tabParam: String?
)

private val SWIMMING_RESERVATION_TABS = listOf(
    ReservationTabUi("All", null),
    ReservationTabUi("Pending", "PENDING"),
    ReservationTabUi("Pay store", "PAY_AT_STORE"),
    ReservationTabUi("Active", "CHECK_IN"),
    ReservationTabUi("Finished", "FINISHED"),
    ReservationTabUi("Cancelled", "CANCELLED")
)

private fun badgeCount(tabParam: String?, counts: Map<String, Int>): Int? {
    if (counts.isEmpty()) return null
    if (tabParam == null) return counts.values.sum()
    val key = tabParam.lowercase()
    return counts[key] ?: counts.entries.find { it.key.equals(key, ignoreCase = true) }?.value
}

/** Backend `item.status` is snake_case; must match selected tab query. */
private fun apiStatusForTab(tabParam: String?): String? {
    if (tabParam == null) return null
    return when (tabParam.uppercase()) {
        "PENDING" -> "pending"
        "PAY_AT_STORE" -> "pay_at_store"
        "CHECK_IN" -> "check_in"
        "FINISHED" -> "finished"
        "CANCELLED" -> "cancelled"
        else -> tabParam.lowercase()
    }
}

private fun SwimmingReservationItem.matchesSelectedTab(tab: ReservationTabUi): Boolean {
    val expected = apiStatusForTab(tab.tabParam) ?: return true
    return status.trim().lowercase() == expected
}

@Composable
fun SwimmingReservationsScreen() {
    var selectedTab by remember { mutableStateOf(SWIMMING_RESERVATION_TABS[1]) }
    var reservationCodeQuery by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var reservationItems by remember { mutableStateOf<List<SwimmingReservationItem>>(emptyList()) }
    var counts by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var refreshTrigger by remember { mutableStateOf(0) }
    var busyReservationCode by remember { mutableStateOf<String?>(null) }
    var cancelDialogItem by remember { mutableStateOf<SwimmingReservationItem?>(null) }
    var confirmApproveDialogItem by remember { mutableStateOf<SwimmingReservationItem?>(null) }
    var confirmCheckInDialogItem by remember { mutableStateOf<SwimmingReservationItem?>(null) }
    var confirmCheckoutDialogItem by remember { mutableStateOf<SwimmingReservationItem?>(null) }
    var checkoutDialogError by remember { mutableStateOf<String?>(null) }
    var cancelReasonText by remember { mutableStateOf("") }
    var dialogError by remember { mutableStateOf<String?>(null) }
    var actionFeedback by remember { mutableStateOf<String?>(null) }
    var actionFeedbackIsError by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()

    val reservationCodeQueryNormalized = reservationCodeQuery.trim().lowercase()

    val displayedItems = remember(reservationItems, selectedTab, reservationCodeQueryNormalized) {
        reservationItems
            .filter { it.matchesSelectedTab(selectedTab) }
            .filter { item ->
                reservationCodeQueryNormalized.isBlank() || item.id.lowercase().contains(reservationCodeQueryNormalized)
            }
            .sortedWith(
                compareByDescending<SwimmingReservationItem> { it.date.ifBlank { "0000-00-00" } }
            )
    }

    LaunchedEffect(selectedTab, refreshTrigger) {
        loading = true
        error = null
        val (page, err) = fetchSwimmingReservations(
            tab = selectedTab.tabParam
        )
        reservationItems = page?.items ?: emptyList()
        counts = page?.counts ?: emptyMap()
        error = err
        loading = false
    }

    val showPendingActions = selectedTab.tabParam == "PENDING"
    val showPayStoreActions = selectedTab.tabParam == "PAY_AT_STORE"
    val showActiveCheckoutActions = selectedTab.tabParam == "CHECK_IN"

    cancelDialogItem?.let { dialogItem ->
        AlertDialog(
            onDismissRequest = {
                cancelDialogItem = null
                cancelReasonText = ""
                dialogError = null
            },
            title = { Text("ยกเลิกการจอง") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "รหัส: ${dialogItem.id}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = cancelReasonText,
                        onValueChange = { cancelReasonText = it.take(220) },
                        label = { Text("หมายเหตุ (บังคับ, สูงสุด 220 ตัวอักษร)") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                        isError = dialogError != null
                    )
                    if (!dialogError.isNullOrBlank()) {
                        Text(dialogError!!, color = Color.Red, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val ownerId = dialogItem.dogOwnerId
                        if (ownerId == null) {
                            dialogError =
                                "ไม่มี dogOwnerId ในรายการนี้ กรุณาตรวจสอบข้อมูลจากระบบ"
                            return@TextButton
                        }
                        if (cancelReasonText.trim().isEmpty()) {
                            dialogError = "กรุณาระบุหมายเหตุการยกเลิก"
                            return@TextButton
                        }
                        dialogError = null
                        scope.launch {
                            busyReservationCode = dialogItem.id
                            val (ok, err) = cancelReservationStaff(
                                dialogItem.id,
                                ownerId,
                                cancelReasonText
                            )
                            busyReservationCode = null
                            if (ok) {
                                cancelDialogItem = null
                                cancelReasonText = ""
                                actionFeedback = "ยกเลิกการจองแล้ว"
                                actionFeedbackIsError = false
                                refreshTrigger++
                            } else {
                                dialogError = err ?: "ยกเลิกไม่สำเร็จ"
                            }
                        }
                    },
                    enabled = busyReservationCode != dialogItem.id
                ) {
                    Text("ยืนยันยกเลิก")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        cancelDialogItem = null
                        cancelReasonText = ""
                        dialogError = null
                    }
                ) {
                    Text("ปิด")
                }
            }
        )
    }

    confirmApproveDialogItem?.let { dialogItem ->
        AlertDialog(
            onDismissRequest = { confirmApproveDialogItem = null },
            title = { Text("ยืนยันการอนุมัติ") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "อนุมัติการจองนี้และดำเนินการต่อตามขั้นตอนของร้าน?",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        "รหัส: ${dialogItem.id.ifBlank { "-" }}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "วันที่: ${dialogItem.date.ifBlank { "-" }} · น้องหมา: ${dialogItem.dogNames.joinToString().ifBlank { "-" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF5D4037)
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmApproveDialogItem = null
                        actionFeedback = null
                        scope.launch {
                            busyReservationCode = dialogItem.id
                            val (ok, err) = approveReservation(dialogItem.id)
                            busyReservationCode = null
                            if (ok) {
                                actionFeedback = "อนุมัติการจองสำเร็จ"
                                actionFeedbackIsError = false
                                refreshTrigger++
                            } else {
                                actionFeedback = err ?: "อนุมัติไม่สำเร็จ"
                                actionFeedbackIsError = true
                            }
                        }
                    },
                    enabled = busyReservationCode != dialogItem.id
                ) {
                    Text("ยืนยัน")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmApproveDialogItem = null },
                    enabled = busyReservationCode != dialogItem.id
                ) {
                    Text("ยกเลิก")
                }
            }
        )
    }

    confirmCheckInDialogItem?.let { dialogItem ->
        AlertDialog(
            onDismissRequest = { confirmCheckInDialogItem = null },
            title = { Text("ยืนยันการเช็คอิน") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "ยืนยันว่าลูกค้าชำระหน้าร้านแล้ว และต้องการเช็คอินรายการนี้หรือไม่?",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        "รหัส: ${dialogItem.id.ifBlank { "-" }}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "วันที่: ${dialogItem.date.ifBlank { "-" }} · น้องหมา: ${dialogItem.dogNames.joinToString().ifBlank { "-" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF5D4037)
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmCheckInDialogItem = null
                        actionFeedback = null
                        scope.launch {
                            busyReservationCode = dialogItem.id
                            val (ok, err) = confirmPayAtStore(dialogItem.id)
                            busyReservationCode = null
                            if (ok) {
                                actionFeedback = "ยืนยันชำระหน้าร้านสำเร็จ"
                                actionFeedbackIsError = false
                                refreshTrigger++
                            } else {
                                actionFeedback = err ?: "ยืนยันชำระหน้าร้านไม่สำเร็จ"
                                actionFeedbackIsError = true
                            }
                        }
                    },
                    enabled = busyReservationCode != dialogItem.id
                ) {
                    Text("ยืนยัน")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmCheckInDialogItem = null },
                    enabled = busyReservationCode != dialogItem.id
                ) {
                    Text("ยกเลิก")
                }
            }
        )
    }

    confirmCheckoutDialogItem?.let { dialogItem ->
        AlertDialog(
            onDismissRequest = {
                confirmCheckoutDialogItem = null
                checkoutDialogError = null
            },
            title = { Text("ยืนยันเช็คเอาต์") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "ยืนยันว่าบริการเสร็จแล้ว และต้องการเช็คเอาต์รายการนี้หรือไม่? (เฉพาะรายการที่อยู่ระหว่างให้บริการ)",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        "รหัส: ${dialogItem.id.ifBlank { "-" }}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    val ownerId = dialogItem.dogOwnerId
                    Text(
                        "dogOwnerId: ${ownerId ?: "—"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF5D4037)
                    )
                    Text(
                        "วันที่: ${dialogItem.date.ifBlank { "-" }} · น้องหมา: ${dialogItem.dogNames.joinToString().ifBlank { "-" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF5D4037)
                    )
                    if (!checkoutDialogError.isNullOrBlank()) {
                        Text(checkoutDialogError!!, color = Color.Red, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val ownerId = dialogItem.dogOwnerId
                        if (ownerId == null) {
                            checkoutDialogError =
                                "ไม่มี dogOwnerId ในรายการนี้ กรุณาตรวจสอบข้อมูลจากระบบ"
                            return@TextButton
                        }
                        checkoutDialogError = null
                        scope.launch {
                            busyReservationCode = dialogItem.id
                            val (ok, err) = checkoutReservation(dialogItem.id, ownerId)
                            busyReservationCode = null
                            if (ok) {
                                confirmCheckoutDialogItem = null
                                actionFeedback = "เช็คเอาต์สำเร็จ"
                                actionFeedbackIsError = false
                                refreshTrigger++
                            } else {
                                checkoutDialogError = err ?: "เช็คเอาต์ไม่สำเร็จ"
                            }
                        }
                    },
                    enabled = busyReservationCode != dialogItem.id
                ) {
                    Text("ยืนยัน")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        confirmCheckoutDialogItem = null
                        checkoutDialogError = null
                    },
                    enabled = busyReservationCode != dialogItem.id
                ) {
                    Text("ยกเลิก")
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF7F4E8))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Swimming Reservations", fontWeight = FontWeight.ExtraBold)
        Text(
            "Staff: ค้นหาด้วย Reservation code · แสดงเฉพาะ serviceType = swimming",
            style = MaterialTheme.typography.bodySmall,
            color = Color(0x88000000)
        )

        OutlinedTextField(
            value = reservationCodeQuery,
            onValueChange = { reservationCodeQuery = it.take(40) },
            label = { Text("Reservation code (optional)") },
            placeholder = { Text("เช่น RSV-ABC123") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(scroll),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SWIMMING_RESERVATION_TABS.forEach { tab ->
                val active = selectedTab == tab
                val badge = badgeCount(tab.tabParam, counts)
                val label = if (badge != null) "${tab.label} ($badge)" else tab.label
                Button(
                    onClick = { selectedTab = tab },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (active) Color(0xFFF0A23A) else Color.White,
                        contentColor = if (active) Color.White else Color.Black
                    )
                ) {
                    Text(label, style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        if (!loading && error.isNullOrBlank()) {
            Text(
                text = if (selectedTab.tabParam == null) {
                    "แสดงทุกสถานะ (swimming)"
                } else {
                    "แสดงเฉพาะสถานะ: ${selectedTab.label} (${apiStatusForTab(selectedTab.tabParam)})"
                },
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFF5D4037),
                fontWeight = FontWeight.SemiBold
            )
        }

        if (!actionFeedback.isNullOrBlank()) {
            Text(
                actionFeedback!!,
                color = if (actionFeedbackIsError) Color.Red else Color(0xFF2E7D32),
                style = MaterialTheme.typography.bodySmall
            )
        }

        when {
            loading -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator()
                }
            }
            !error.isNullOrBlank() -> {
                Text(error ?: "Unknown error", color = Color.Red)
            }
            displayedItems.isEmpty() -> {
                Text(
                    "ไม่มีรายการในสถานะนี้ (swimming)",
                    color = Color(0x88000000)
                )
            }
            else -> {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(displayedItems, key = { it.id }) { item ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color.White),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    item.statusLabel.ifBlank { item.status },
                                    fontWeight = FontWeight.Bold
                                )
                                Text("Reservation code: ${item.id.ifBlank { "-" }}")
                                if (!item.dogOwnerLabel.isNullOrBlank()) {
                                    Text("Owner: ${item.dogOwnerLabel} (${item.dogOwnerId ?: "-"})")
                                }
                                Text("Dog: ${item.dogNames.joinToString().ifBlank { "-" }}")
                                Text("Date: ${item.date.ifBlank { "-" }}")
                                val start = item.timeSlot?.start?.ifBlank { "-" } ?: "-"
                                val end = item.timeSlot?.end?.ifBlank { "-" } ?: "-"
                                Text("Time: $start - $end")
                                if (showPendingActions) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 8.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        val busy = busyReservationCode == item.id
                                        Button(
                                            onClick = {
                                                actionFeedback = null
                                                confirmApproveDialogItem = item
                                            },
                                            modifier = Modifier.weight(1f),
                                            enabled = !busy,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = Color(0xFF2E7D32)
                                            )
                                        ) {
                                            Text("อนุมัติ")
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                actionFeedback = null
                                                dialogError = null
                                                cancelReasonText = ""
                                                cancelDialogItem = item
                                            },
                                            modifier = Modifier.weight(1f),
                                            enabled = !busy
                                        ) {
                                            Text("ยกเลิก")
                                        }
                                    }
                                }
                                if (showPayStoreActions) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 8.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        val busy = busyReservationCode == item.id
                                        Button(
                                            onClick = {
                                                actionFeedback = null
                                                confirmCheckInDialogItem = item
                                            },
                                            modifier = Modifier.weight(1f),
                                            enabled = !busy,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = Color(0xFF2E7D32)
                                            )
                                        ) {
                                            Text("เช็คอิน")
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                actionFeedback = null
                                                dialogError = null
                                                cancelReasonText = ""
                                                cancelDialogItem = item
                                            },
                                            modifier = Modifier.weight(1f),
                                            enabled = !busy
                                        ) {
                                            Text("ยกเลิก")
                                        }
                                    }
                                }
                                if (showActiveCheckoutActions) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 8.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        val busy = busyReservationCode == item.id
                                        Button(
                                            onClick = {
                                                actionFeedback = null
                                                checkoutDialogError = null
                                                confirmCheckoutDialogItem = item
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                            enabled = !busy,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = Color(0xFF1565C0)
                                            )
                                        ) {
                                            Text("เช็คเอาต์")
                                        }
                                    }
                                }
                            }
                        }
                    }
                    item { Spacer(modifier = Modifier.height(8.dp)) }
                }
            }
        }
    }
}
