package com.example.mobileapp.ui

import android.app.DatePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.Calendar
import java.util.Locale

private fun todayIso(): String {
    val c = Calendar.getInstance()
    return String.format(
        "%04d-%02d-%02d",
        c.get(Calendar.YEAR),
        c.get(Calendar.MONTH) + 1,
        c.get(Calendar.DAY_OF_MONTH)
    )
}

private fun isValidDateIso(s: String): Boolean {
    val p = Regex("^\\d{4}-\\d{2}-\\d{2}$")
    if (!p.matches(s)) return false
    val parts = s.split("-").mapNotNull { it.toIntOrNull() }
    if (parts.size != 3) return false
    val (y, m, d) = parts
    if (m !in 1..12 || d !in 1..31) return false
    return y in 2000..2100
}

private fun calendarFromYmd(iso: String): Calendar {
    val c = Calendar.getInstance()
    val parts = iso.split("-").mapNotNull { it.toIntOrNull() }
    if (parts.size == 3) {
        c.set(Calendar.YEAR, parts[0])
        c.set(Calendar.MONTH, parts[1] - 1)
        c.set(Calendar.DAY_OF_MONTH, parts[2])
    }
    return c
}

/**
 * Staff swimming day capacity (GET /offering/available → `swimming`), parity with web `availability/page.tsx` swimming table.
 */
@Composable
fun SwimmingAvailabilityScreen() {
    val context = LocalContext.current
    var dateInput by remember { mutableStateOf(todayIso()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var data by remember { mutableStateOf<OfferingSwimmingDayAvailability?>(null) }
    var loadToken by remember { mutableStateOf(0) }

    fun showDatePickerModal() {
        val initial = calendarFromYmd(dateInput)
        val dlg = DatePickerDialog(
            context,
            { _, year, month, dayOfMonth ->
                dateInput = String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, dayOfMonth)
                loadToken++
            },
            initial.get(Calendar.YEAR),
            initial.get(Calendar.MONTH),
            initial.get(Calendar.DAY_OF_MONTH)
        )
        dlg.datePicker.minDate = Calendar.getInstance().apply {
            set(2020, Calendar.JANUARY, 1)
        }.timeInMillis
        dlg.datePicker.maxDate = Calendar.getInstance().apply {
            add(Calendar.YEAR, 5)
        }.timeInMillis
        dlg.show()
    }

    LaunchedEffect(dateInput, loadToken) {
        val d = dateInput.trim()
        if (!isValidDateIso(d)) {
            loading = false
            return@LaunchedEffect
        }
        loading = true
        error = null
        val (result, err) = fetchOfferingAvailableSwimming(d)
        data = result
        error = err
        loading = false
    }

    val displayDate = data?.date?.takeIf { it.isNotBlank() } ?: dateInput.trim()
    val slots = data?.slots ?: emptyList()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF7F4E8))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("ตารางว่าง — สระว่ายน้ำ", fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.titleMedium)
        Text(
            "แตะเพื่อเปิดปฏิทินเลือกวันที่ แล้วดูความจุ / จองแล้ว / ว่าง ต่อรอบ",
            style = MaterialTheme.typography.bodySmall,
            color = Color(0x88000000)
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("วันที่", style = MaterialTheme.typography.labelMedium, color = Color(0xFF5D4037))
                OutlinedButton(
                    onClick = { showDatePickerModal() },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Filled.CalendarToday,
                            contentDescription = null,
                            modifier = Modifier.padding(end = 8.dp),
                            tint = Color(0xFF5D4037)
                        )
                        Text(
                            dateInput,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
            Button(
                onClick = { dateInput = todayIso(); loadToken++ },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF0A23A))
            ) {
                Text("วันนี้")
            }
        }

        Text(
            "ข้อมูลวันที่: $displayDate",
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFF5D4037),
            fontWeight = FontWeight.SemiBold
        )

        if (slots.isNotEmpty()) {
            val totalBooked = slots.sumOf { it.booked }
            val totalRemaining = slots.sumOf { it.remaining }
            val fullRounds = slots.count { it.isFull }
            val openRounds = slots.count { !it.isFull && it.remaining > 0 }
            Text(
                "สรุป: ${slots.size} รอบ · จองแล้วรวม $totalBooked · ว่างรวม $totalRemaining · เต็ม $fullRounds รอบ · ยังรับได้ $openRounds รอบ",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFF33691E),
                fontWeight = FontWeight.Medium
            )
        }

        when {
            loading -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center
                ) {
                    CircularProgressIndicator()
                }
            }
            !error.isNullOrBlank() -> {
                Text(error ?: "", color = Color.Red, style = MaterialTheme.typography.bodySmall)
            }
            slots.isEmpty() -> {
                Text("ไม่มีข้อมูลรอบในวันนี้", color = Color(0x88000000))
            }
            else -> {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = true)
                ) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("เวลา", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1.2f))
                                Text("ความจุ", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                Text("จองแล้ว", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                Text("ว่าง", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            }
                        }
                        items(slots, key = { "${displayDate}_${it.time}" }) { slot ->
                            val rowBg = when {
                                slot.isFull -> Color(0xFFFFEBEE)
                                slot.isEmpty -> Color(0xFFE8F5E9)
                                else -> Color(0xFFF5F5F5)
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(rowBg)
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1.2f)) {
                                    Text(slot.time.ifBlank { "-" }, fontWeight = FontWeight.Medium)
                                    if (slot.statusLabel.isNotBlank()) {
                                        Text(
                                            slot.statusLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color(0xFF5D4037)
                                        )
                                    }
                                }
                                Text("${slot.capacity}", modifier = Modifier.weight(1f))
                                Text("${slot.booked}", modifier = Modifier.weight(1f))
                                Text("${slot.remaining}", modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}
