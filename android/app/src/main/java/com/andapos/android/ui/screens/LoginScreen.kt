package com.andapos.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.andapos.android.data.AppState
import com.andapos.android.data.PosFormat
import com.andapos.android.data.t
import com.andapos.android.ui.components.BrandLogoMark
import com.andapos.android.ui.components.PaperCard
import com.andapos.android.ui.theme.AndaColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LoginScreen(
    state: AppState,
    errorMessage: String?,
    onToggleLanguage: () -> Unit,
    onLogin: (userId: Long, pin: String) -> Unit
) {
    val activeUsers = remember(state.users) {
        state.users.filter { it.active }.ifEmpty { state.users }
    }
    var selectedUserId by remember(activeUsers) {
        mutableStateOf(
            activeUsers.firstOrNull { it.id == state.user.id }?.id
                ?: activeUsers.firstOrNull()?.id
                ?: 1L
        )
    }
    var pin by remember { mutableStateOf("") }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(AndaColors.WarmPaper)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 20.dp)
    ) {
        PaperCard(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    BrandLogoMark(
                        logoDataUri = state.settings.brandLogo,
                        restaurantName = state.settings.restaurantName,
                        size = 44.dp
                    )
                    Spacer(Modifier.size(12.dp))
                    Column {
                        Text(
                            text = state.settings.restaurantName,
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = state.t("Masuk dengan PIN Staf", "Staff PIN Sign In"),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = AndaColors.CanvasCream,
                    border = BorderStroke(1.dp, AndaColors.Hairline),
                    modifier = Modifier.clickable(onClick = onToggleLanguage)
                ) {
                    Text(
                        text = state.language.uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            Text(
                text = state.t("Pilih Pengguna", "Select User"),
                style = MaterialTheme.typography.labelMedium.copy(color = AndaColors.MutedSage)
            )
            Spacer(Modifier.height(8.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                activeUsers.forEach { user ->
                    val selected = user.id == selectedUserId
                    val roleTitle = PosFormat.roleLabel(state.roles, user.role, state.language)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) AndaColors.BrandForest else AndaColors.CanvasCream,
                        border = BorderStroke(
                            1.dp,
                            if (selected) AndaColors.BrandForest else AndaColors.Hairline
                        ),
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .clickable {
                                selectedUserId = user.id
                                pin = ""
                            }
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = user.name,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    color = if (selected) Color.White else AndaColors.InkDark
                                )
                            )
                            Text(
                                text = roleTitle,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = if (selected) Color(0xFFD5E4DA) else AndaColors.MutedSage
                                )
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            // Visual PIN dots indicator (4 to 8 digits)
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(AndaColors.CanvasCream)
                    .padding(vertical = 14.dp)
            ) {
                val slots = maxOf(4, pin.length).coerceAtMost(8)
                repeat(slots) { idx ->
                    val filled = idx < pin.length
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(if (filled) AndaColors.BrandForest else AndaColors.Hairline)
                    )
                }
            }

            if (!errorMessage.isNullOrBlank()) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = AndaColors.TerracottaBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = errorMessage,
                        color = AndaColors.Terracotta,
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            val rows = listOf(
                listOf("1", "2", "3"),
                listOf("4", "5", "6"),
                listOf("7", "8", "9"),
                listOf("C", "0", "DEL")
            )
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                rows.forEach { row ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        row.forEach { key ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (key == "C" || key == "DEL") AndaColors.WarmPaper else AndaColors.CanvasCream,
                                border = BorderStroke(1.dp, AndaColors.Hairline),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(54.dp)
                                    .clickable {
                                        when (key) {
                                            "C" -> pin = ""
                                            "DEL" -> if (pin.isNotEmpty()) pin = pin.dropLast(1)
                                            else -> if (pin.length < 8) pin += key
                                        }
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = if (key == "DEL") state.t("Hapus", "Del") else key,
                                        style = if (key == "DEL") {
                                            MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                                        } else {
                                            MaterialTheme.typography.headlineMedium.copy(
                                                fontFamily = MaterialTheme.typography.titleMedium.fontFamily,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            Button(
                onClick = { onLogin(selectedUserId, pin) },
                enabled = pin.length >= 4,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AndaColors.BrandForest,
                    contentColor = Color.White,
                    disabledContainerColor = AndaColors.Hairline,
                    disabledContentColor = AndaColors.MutedSage
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Text(
                    text = state.t("Masuk Kasir", "Sign In"),
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}

