package com.andapos.android.ui.components

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.andapos.android.data.AppState
import com.andapos.android.data.NativeReceipt
import com.andapos.android.data.PosFormat
import com.andapos.android.data.TransactionRecord
import com.andapos.android.data.UserRecord
import com.andapos.android.data.t
import com.andapos.android.ui.theme.AndaColors

@Composable
fun BrandLogoMark(
    logoDataUri: String,
    restaurantName: String,
    size: Dp = 36.dp
) {
    val bitmap = remember(logoDataUri) {
        if (!logoDataUri.startsWith("data:image")) null
        else {
            val comma = logoDataUri.indexOf(',')
            if (comma <= 0) null
            else try {
                val bytes = Base64.decode(logoDataUri.substring(comma + 1), Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            } catch (_: Throwable) {
                null
            }
        }
    }

    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = restaurantName,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(10.dp))
                .background(AndaColors.PaperCard)
        )
    } else {
        val initials = restaurantName.trim()
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifEmpty { "AP" }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(10.dp))
                .background(AndaColors.SunAmber)
        ) {
            Text(
                text = initials,
                style = MaterialTheme.typography.titleMedium.copy(
                    color = AndaColors.InkDark,
                    fontWeight = FontWeight.Bold
                )
            )
        }
    }
}

@Composable
fun PaperCard(
    modifier: Modifier = Modifier,
    borderColor: Color = AndaColors.Hairline,
    backgroundColor: Color = AndaColors.PaperCard,
    contentPadding: PaddingValues = PaddingValues(14.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = backgroundColor,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = 0.dp
    ) {
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
}

@Composable
fun StatusPill(
    text: String,
    bgColor: Color,
    fgColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = bgColor
    ) {
        Text(
            text = text,
            color = fgColor,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
fun PrimaryActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = AndaColors.BrandForest,
    contentColor: Color = Color.White
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
            disabledContainerColor = AndaColors.Hairline,
            disabledContentColor = AndaColors.MutedSage
        ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        modifier = modifier.heightIn(min = 46.dp)
    ) {
        Text(text = text, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

@Composable
fun SecondaryActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    borderColor: Color = AndaColors.Hairline,
    textColor: Color = AndaColors.InkDark
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, borderColor),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        modifier = modifier.heightIn(min = 44.dp)
    ) {
        Text(text = text, color = textColor, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

@Composable
fun EditorialTopBar(
    state: AppState,
    currentView: String,
    sunmiReady: Boolean,
    onOpenMenu: () -> Unit,
    onToggleLanguage: () -> Unit,
    onOpenShift: () -> Unit,
    onLogout: () -> Unit
) {
    Surface(
        color = AndaColors.BrandForest,
        contentColor = Color.White
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color(0x29FFFFFF),
                modifier = Modifier
                    .heightIn(min = 40.dp)
                    .clickable(onClick = onOpenMenu)
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Text(
                        text = "Menu",
                        style = MaterialTheme.typography.labelMedium.copy(color = Color.White)
                    )
                }
            }

            Spacer(Modifier.width(8.dp))

            BrandLogoMark(
                logoDataUri = state.settings.brandLogo,
                restaurantName = state.settings.restaurantName,
                size = 34.dp
            )

            Spacer(Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = PosFormat.viewLabel(currentView, state.language),
                    style = MaterialTheme.typography.titleLarge.copy(color = Color.White),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${state.user.name} · ${if (state.shift.open) state.shift.name ?: "Shift Aktif" else state.t("Shift Tutup", "Shift Closed")}${if (sunmiReady) " · Printer OK" else ""}",
                    style = MaterialTheme.typography.labelSmall.copy(color = Color(0xFFDDE8E1)),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color(0x29FFFFFF),
                modifier = Modifier
                    .clickable(onClick = onOpenShift)
                    .padding(end = 4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (state.shift.open) AndaColors.SageSuccess else AndaColors.SunAmber)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = if (state.shift.open) "Shift" else state.t("Buka", "Open"),
                        style = MaterialTheme.typography.labelSmall.copy(color = Color.White)
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color(0x29FFFFFF),
                modifier = Modifier.clickable(onClick = onToggleLanguage)
            ) {
                Text(
                    text = state.language.uppercase(),
                    style = MaterialTheme.typography.labelSmall.copy(color = Color.White),
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                )
            }

            Spacer(Modifier.width(6.dp))

            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color(0x29FFFFFF),
                modifier = Modifier.clickable(onClick = onLogout)
            ) {
                Text(
                    text = state.t("Keluar", "Logout"),
                    style = MaterialTheme.typography.labelSmall.copy(color = Color.White),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
fun AuthorizationPinDialog(
    title: String,
    subtitle: String,
    users: List<UserRecord>,
    requireReason: Boolean = false,
    confirmLabel: String = "Konfirmasi",
    onDismiss: () -> Unit,
    onSubmit: (authorizerId: Long, pin: String, reason: String) -> Unit
) {
    val activeAuthorizers = remember(users) {
        users.filter { it.active && (it.role == "owner" || it.role == "admin") }
            .ifEmpty { users.filter { it.active } }
    }
    var selectedUserId by remember(activeAuthorizers) {
        mutableStateOf(activeAuthorizers.firstOrNull()?.id ?: 1L)
    }
    var pin by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AndaColors.PaperCard,
        title = {
            Text(text = title, style = MaterialTheme.typography.headlineMedium)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(text = subtitle, style = MaterialTheme.typography.bodyMedium)
                if (activeAuthorizers.size > 1) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        activeAuthorizers.forEach { u ->
                            val selected = u.id == selectedUserId
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (selected) AndaColors.BrandForest else AndaColors.WarmPaper,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) AndaColors.BrandForest else AndaColors.Hairline
                                ),
                                modifier = Modifier.clickable { selectedUserId = u.id }
                            ) {
                                Text(
                                    text = u.name,
                                    color = if (selected) Color.White else AndaColors.InkDark,
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = pin,
                    onValueChange = { if (it.length <= 8) pin = it.filter { ch -> ch.isDigit() } },
                    label = { Text("PIN Otorisasi (4-8 digit)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                if (requireReason) {
                    OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it },
                        label = { Text("Alasan Void") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            PrimaryActionButton(
                text = confirmLabel,
                enabled = pin.length >= 4 && (!requireReason || reason.trim().isNotEmpty()),
                onClick = { onSubmit(selectedUserId, pin, reason.trim()) }
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal", color = AndaColors.MutedSage)
            }
        }
    )
}

@Composable
fun ReceiptPreviewDialog(
    transaction: TransactionRecord,
    language: String,
    onLoadReceiptModel: suspend (String) -> Result<NativeReceipt>,
    onPrint: (copyType: String) -> Unit,
    onDismiss: () -> Unit
) {
    var copyType by remember { mutableStateOf("guest") }
    var model by remember { mutableStateOf<NativeReceipt?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(transaction.id, transaction.status, copyType, language) {
        onLoadReceiptModel(copyType)
            .onSuccess {
                model = it
                loadError = null
            }
            .onFailure {
                loadError = it.message
            }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AndaColors.PaperCard,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (language == "en") "Thermal Receipt Preview" else "Pratinjau Struk Thermal",
                    style = MaterialTheme.typography.headlineMedium
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("guest" to if (language == "en") "Guest Copy" else "Salinan Tamu",
                        "restaurant" to if (language == "en") "Restaurant Copy" else "Salinan Resto"
                    ).forEach { (code, label) ->
                        val active = copyType == code
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (active) AndaColors.BrandForest else AndaColors.WarmPaper,
                            border = BorderStroke(1.dp, if (active) AndaColors.BrandForest else AndaColors.Hairline),
                            modifier = Modifier.clickable { copyType = code }
                        ) {
                            Text(
                                text = label,
                                color = if (active) Color.White else AndaColors.InkDark,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        },
        text = {
            Surface(
                color = AndaColors.ReceiptBg,
                border = BorderStroke(1.dp, AndaColors.ReceiptBorder),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
            ) {
                val r = model
                if (loadError != null) {
                    Text(
                        text = loadError ?: "",
                        color = AndaColors.Terracotta,
                        modifier = Modifier.padding(14.dp)
                    )
                } else if (r == null) {
                    Text(
                        text = "Memuat struk...",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(14.dp)
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = r.heading,
                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                        r.meta.forEach { m ->
                            Text(
                                text = m,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    color = AndaColors.InkDark,
                                    fontFamily = FontFamily.Monospace
                                ),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        r.rows.forEach { row ->
                            if (row.sectionStart) {
                                HorizontalDivider(
                                    color = AndaColors.ReceiptBorder,
                                    modifier = Modifier.padding(vertical = 4.dp)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = row.left,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        color = AndaColors.InkDark,
                                        fontWeight = if (row.emphasis) FontWeight.Bold else FontWeight.Normal
                                    ),
                                    modifier = Modifier.weight(1f)
                                )
                                if (row.right.isNotBlank()) {
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = row.right,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                            color = AndaColors.InkDark,
                                            fontWeight = if (row.emphasis) FontWeight.Bold else FontWeight.Normal
                                        ),
                                        textAlign = TextAlign.End
                                    )
                                }
                            }
                        }
                        r.notes.forEach { n ->
                            Text(
                                text = n,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                        if (r.footer.isNotEmpty()) {
                            HorizontalDivider(
                                color = AndaColors.ReceiptBorder,
                                modifier = Modifier.padding(vertical = 6.dp)
                            )
                            r.footer.forEach { f ->
                                Text(
                                    text = f,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        color = AndaColors.MutedSage
                                    ),
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onPrint(copyType) },
                colors = ButtonDefaults.buttonColors(containerColor = AndaColors.BrandForest),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.heightIn(min = 44.dp)
            ) {
                Text(if (language == "en") "Print Receipt" else "Cetak Struk")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (language == "en") "Close" else "Tutup", color = AndaColors.MutedSage)
            }
        }
    )
}

