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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import com.andapos.android.data.PosFormat
import com.andapos.android.data.t
import com.andapos.android.ui.components.PaperCard
import com.andapos.android.ui.components.SecondaryActionButton
import com.andapos.android.ui.components.StatusPill
import com.andapos.android.ui.theme.AndaColors

@Composable
fun TablesScreen(
    state: AppState,
    onSelectTableToPos: (String) -> Unit,
    onTransferTable: (source: String, target: String) -> Unit
) {
    var sourceForTransfer by remember { mutableStateOf<String?>(null) }

    val displayTables = remember(state.tables, state.carts, state.splitBills) {
        PosFormat.floorTables(state)
    }

    val occupiedCount = displayTables.count {
        PosFormat.allOpenItems(state, "table:${it.id}").isNotEmpty()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AndaColors.WarmPaper)
            .padding(12.dp)
    ) {
        PaperCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(state.t("Denah Meja Restoran", "Restaurant Floor Map"), style = MaterialTheme.typography.headlineMedium)
                    Text(
                        text = "$occupiedCount ${state.t("terisi", "occupied")} · ${displayTables.size - occupiedCount} ${state.t("tersedia", "available")}",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 158.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 16.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(displayTables, key = { it.id }) { table ->
                val key = "table:${table.id}"
                val items = PosFormat.allOpenItems(state, key)
                val occupied = items.isNotEmpty()
                val splitBills = state.splitBills[key].orEmpty()
                val openSubtotal = items.sumOf { it.price * it.qty }
                val waiter = state.orderMeta[key]?.waiter.orEmpty()
                val activeInPos = state.orderType == "dineIn" && state.table.equals(table.id, ignoreCase = true)

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = if (occupied) AndaColors.AmberWash else AndaColors.PaperCard,
                    border = BorderStroke(
                        if (activeInPos) 2.dp else 1.dp,
                        if (activeInPos) AndaColors.BrandForest else if (occupied) AndaColors.ReceiptBorder else AndaColors.Hairline
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectTableToPos(table.id) }
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(14.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = table.id,
                                style = MaterialTheme.typography.headlineMedium,
                                modifier = Modifier.weight(1f).padding(end = 6.dp)
                            )
                            StatusPill(
                                text = if (occupied) state.t("Terisi", "Occupied") else state.t("Kosong", "Available"),
                                bgColor = if (occupied) AndaColors.BrandForest else AndaColors.SageBg,
                                fgColor = if (occupied) Color.White else AndaColors.LeafGreen
                            )
                        }

                        Text(
                            text = "${table.seats} ${state.t("kursi", "seats")}${if (waiter.isNotBlank()) " · $waiter" else ""}",
                            style = MaterialTheme.typography.bodySmall
                        )

                        if (activeInPos) {
                            Text(
                                text = state.t("Dibuka di Kasir", "Active in POS"),
                                style = MaterialTheme.typography.labelSmall.copy(color = AndaColors.BrandForest)
                            )
                        }

                        if (occupied) {
                            Text(
                                text = "${items.sumOf { it.qty }} item · ${PosFormat.idr(openSubtotal)}",
                                style = MaterialTheme.typography.labelLarge.copy(color = AndaColors.BrandForest)
                            )
                            if (splitBills.isNotEmpty()) {
                                Text(
                                    text = "${splitBills.size} ${state.t("split bill tersimpan", "saved split bills")}",
                                    style = MaterialTheme.typography.labelSmall.copy(color = AndaColors.AmberText)
                                )
                            }
                            Spacer(Modifier.height(2.dp))
                            SecondaryActionButton(
                                text = state.t("Pindah Meja", "Move Table"),
                                onClick = { sourceForTransfer = table.id },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }
    }

    sourceForTransfer?.let { source ->
        TransferTableDialog(
            state = state,
            sourceTable = source,
            onDismiss = { sourceForTransfer = null },
            onTransfer = { target ->
                onTransferTable(source, target)
                sourceForTransfer = null
            }
        )
    }
}

