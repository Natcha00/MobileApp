package com.example.mobileapp.ui

import androidx.compose.foundation.background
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private enum class SwimmingReservationTab(
    val label: String,
    val backendValue: String
) {
    Pending("Pending", "PENDING"),
    PayAtStore("Pay at store", "PAY_AT_STORE"),
    CheckIn("Checkin", "CHECK_IN"),
    Finish("Finish", "FINISHED")
}

private fun isStatusInTab(status: String, tab: SwimmingReservationTab): Boolean {
    return when (tab) {
        SwimmingReservationTab.Pending -> status == "pending"
        SwimmingReservationTab.PayAtStore -> status == "pay_at_store"
        SwimmingReservationTab.CheckIn -> status == "check_in"
        // Keep cancelled in Finish tab because mobile has only 4 tabs.
        SwimmingReservationTab.Finish -> status == "finished" || status == "cancelled"
    }
}

@Composable
fun SwimmingReservationsScreen() {
    var selectedTab by remember { mutableStateOf(SwimmingReservationTab.Pending) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var items by remember { mutableStateOf<List<SwimmingReservationItem>>(emptyList()) }
    val filteredItems = remember(items, selectedTab) {
        items.filter { isStatusInTab(it.status.trim().lowercase(), selectedTab) }
    }

    LaunchedEffect(selectedTab) {
        loading = true
        error = null
        val result = fetchSwimmingReservationsByTab(tab = selectedTab.backendValue)
        items = result.first
        error = result.second
        loading = false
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
            "Showing serviceType = swimming only",
            style = MaterialTheme.typography.bodySmall,
            color = Color(0x88000000)
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SwimmingReservationTab.entries.forEach { tab ->
                val active = selectedTab == tab
                Button(
                    onClick = { selectedTab = tab },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (active) Color(0xFFF0A23A) else Color.White,
                        contentColor = if (active) Color.White else Color.Black
                    )
                ) {
                    Text(tab.label)
                }
            }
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
            filteredItems.isEmpty() -> {
                Text("No swimming reservations for this tab.", color = Color(0x88000000))
            }
            else -> {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(filteredItems) { item ->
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
                                Text("Dog: ${item.dogNames.joinToString().ifBlank { "-" }}")
                                Text("Date: ${item.date.ifBlank { "-" }}")
                                val start = item.timeSlot?.start?.ifBlank { "-" } ?: "-"
                                val end = item.timeSlot?.end?.ifBlank { "-" } ?: "-"
                                Text("Time: $start - $end")
                            }
                        }
                    }
                    item { Spacer(modifier = Modifier.height(8.dp)) }
                }
            }
        }
    }
}
