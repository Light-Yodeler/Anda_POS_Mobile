package com.andapos.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.andapos.android.data.AppState
import com.andapos.android.data.t
import com.andapos.android.ui.components.PaperCard
import com.andapos.android.ui.components.PrimaryActionButton
import com.andapos.android.ui.components.StatusPill
import com.andapos.android.ui.theme.AndaColors

@Composable
fun KitchenScreen(
    state: AppState,
    onAdvanceTicket: (String) -> Unit
) {
    var filter by remember { mutableStateOf("all") }
    val filtered = remember(state.tickets, filter) {
        when (filter) {
            "cooking" -> state.tickets.filter { it.status == "cooking" }
            "ready" -> state.tickets.filter { it.status == "ready" }
            else -> state.tickets
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AndaColors.WarmPaper)
            .padding(12.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            listOf(
                "all" to "${state.t("Semua", "All")} (${state.tickets.size})",
                "cooking" to state.t("Dimasak", "Cooking"),
                "ready" to state.t("Siap Saji", "Ready")
            ).forEach { (id, label) ->
                val active = filter == id
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (active) AndaColors.BrandForest else AndaColors.PaperCard,
                    border = BorderStroke(1.dp, if (active) AndaColors.BrandForest else AndaColors.Hairline),
                    modifier = Modifier.clickable { filter = id }
                ) {
                    Text(
                        text = label,
                        color = if (active) Color.White else AndaColors.InkDark,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        if (filtered.isEmpty()) {
            PaperCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = state.t(
                        "Belum ada tiket dapur aktif. Tiket akan muncul saat pesanan dibuat di Kasir.",
                        "No active kitchen tickets. Tickets appear once orders are placed on POS."
                    ),
                    style = MaterialTheme.typography.bodyMedium.copy(color = AndaColors.MutedSage)
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(filtered, key = { it.id }) { ticket ->
                    val cooking = ticket.status == "cooking"
                    PaperCard(
                        borderColor = if (cooking) AndaColors.ReceiptBorder else AndaColors.SageSuccess
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = "${ticket.id} · ${ticket.table}",
                                    style = MaterialTheme.typography.titleLarge
                                )
                                Text(
                                    text = listOfNotNull(ticket.orderId?.takeIf { it.isNotBlank() }, ticket.time.takeIf { it.isNotBlank() }).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            StatusPill(
                                text = if (cooking) state.t("Dimasak", "Cooking") else state.t("Siap", "Ready"),
                                bgColor = if (cooking) AndaColors.AmberWash else AndaColors.SageBg,
                                fgColor = if (cooking) AndaColors.AmberText else AndaColors.LeafGreen
                            )
                        }

                        Spacer(Modifier.height(8.dp))
                        ticket.items.forEach { itemLine ->
                            Text("• $itemLine", style = MaterialTheme.typography.bodyMedium)
                        }

                        Spacer(Modifier.height(10.dp))
                        PrimaryActionButton(
                            text = if (cooking) state.t("Tandai Siap Saji", "Mark Ready")
                            else state.t("Selesai & Hapus Tiket", "Complete & Clear"),
                            containerColor = if (cooking) AndaColors.SunAmber else AndaColors.LeafGreen,
                            contentColor = if (cooking) AndaColors.InkDark else Color.White,
                            onClick = { onAdvanceTicket(ticket.id) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

