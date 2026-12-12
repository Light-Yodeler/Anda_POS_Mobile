package com.andapos.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.andapos.android.data.AppState
import com.andapos.android.data.PosFormat
import com.andapos.android.data.RoleRecord
import com.andapos.android.data.UserRecord
import com.andapos.android.data.t
import com.andapos.android.ui.components.PaperCard
import com.andapos.android.ui.components.PrimaryActionButton
import com.andapos.android.ui.components.SecondaryActionButton
import com.andapos.android.ui.components.StatusPill
import com.andapos.android.ui.theme.AndaColors

private val ALL_PERMISSIONS = listOf(
    "pos" to "Kasir POS",
    "tables" to "Denah Meja",
    "kitchen" to "Dapur",
    "inventory" to "Stok / Inventory",
    "menuManagement" to "Kelola Menu",
    "tableManagement" to "Atur Meja",
    "users" to "Staf & Role",
    "shift" to "Shift Kasir",
    "reports" to "Laporan",
    "settings" to "Pengaturan",
    "voidTransactions" to "Void Transaksi"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UsersRolesScreen(
    state: AppState,
    onSaveUser: (id: Long?, name: String, role: String, pin: String?, active: Boolean) -> Unit,
    onToggleUserActive: (Long) -> Unit,
    onSaveRole: (roleId: String?, nameId: String, nameEn: String, permissions: List<String>) -> Unit,
    onDeleteRole: (String) -> Unit
) {
    var tab by remember { mutableStateOf("users") }
    var editingUser by remember { mutableStateOf<UserRecord?>(null) }
    var editingRole by remember { mutableStateOf<RoleRecord?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AndaColors.WarmPaper)
            .padding(12.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            listOf("users" to state.t("Pengguna & PIN", "Users & PIN"), "roles" to state.t("Role & Hak Akses", "Roles & RBAC"))
                .forEach { (id, label) ->
                    val active = tab == id
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (active) AndaColors.BrandForest else AndaColors.PaperCard,
                        border = BorderStroke(1.dp, if (active) AndaColors.BrandForest else AndaColors.Hairline),
                        modifier = Modifier
                            .weight(1f)
                            .clickable { tab = id }
                    ) {
                        Text(
                            text = label,
                            color = if (active) Color.White else AndaColors.InkDark,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }
        }

        Spacer(Modifier.height(10.dp))

        if (tab == "users") {
            PrimaryActionButton(
                text = state.t("+ Tambah Pengguna", "+ Add User"),
                onClick = {
                    editingUser = UserRecord(id = 0L, name = "", role = "cashier", active = true)
                },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(state.users, key = { it.id }) { user ->
                    PaperCard {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(user.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    PosFormat.roleLabel(state.roles, user.role, state.language),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            StatusPill(
                                text = if (user.active) state.t("Aktif", "Active") else state.t("Nonaktif", "Inactive"),
                                bgColor = if (user.active) AndaColors.SageBg else AndaColors.TerracottaBg,
                                fgColor = if (user.active) AndaColors.LeafGreen else AndaColors.Terracotta
                            )
                            TextButton(onClick = { editingUser = user }) {
                                Text(state.t("Ubah", "Edit"), color = AndaColors.BrandForest)
                            }
                        }
                        if (user.id != state.user.id) {
                            Spacer(Modifier.height(6.dp))
                            SecondaryActionButton(
                                text = if (user.active) state.t("Nonaktifkan", "Deactivate") else state.t("Aktifkan", "Activate"),
                                onClick = { onToggleUserActive(user.id) }
                            )
                        }
                    }
                }
            }
        } else {
            PrimaryActionButton(
                text = state.t("+ Tambah Role Kustom", "+ Add Custom Role"),
                onClick = {
                    editingRole = RoleRecord(id = "", nameId = "", nameEn = "", system = false, permissions = listOf("pos", "tables"))
                },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(state.roles, key = { it.id }) { role ->
                    PaperCard {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(if (state.language == "en") role.nameEn else role.nameId, style = MaterialTheme.typography.titleMedium)
                                Text("${role.permissions.size} hak akses", style = MaterialTheme.typography.bodySmall)
                            }
                            if (role.id != "owner") {
                                Row {
                                    TextButton(onClick = { editingRole = role }) {
                                        Text(state.t("Ubah", "Edit"), color = AndaColors.BrandForest)
                                    }
                                    if (!role.system) {
                                        TextButton(onClick = { onDeleteRole(role.id) }) {
                                            Text(state.t("Hapus", "Delete"), color = AndaColors.Terracotta)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editingUser?.let { target ->
        var name by remember(target.id) { mutableStateOf(target.name) }
        var roleId by remember(target.id) { mutableStateOf(target.role) }
        var pin by remember(target.id) { mutableStateOf("") }
        var active by remember(target.id) { mutableStateOf(target.active) }
        AlertDialog(
            onDismissRequest = { editingUser = null },
            containerColor = AndaColors.PaperCard,
            title = { Text(if (target.id == 0L) state.t("Pengguna Baru", "New User") else state.t("Edit Pengguna", "Edit User"), style = MaterialTheme.typography.headlineMedium) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .heightIn(max = 380.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nama") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Text("Role", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        state.roles.forEach { role ->
                            val sel = roleId == role.id
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (sel) AndaColors.BrandForest else AndaColors.CanvasCream,
                                border = BorderStroke(1.dp, AndaColors.Hairline),
                                modifier = Modifier.clickable { roleId = role.id }
                            ) {
                                Text(
                                    if (state.language == "en") role.nameEn else role.nameId,
                                    color = if (sel) Color.White else AndaColors.InkDark,
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = pin,
                        onValueChange = { if (it.length <= 8) pin = it.filter { c -> c.isDigit() } },
                        label = { Text(if (target.id == 0L) "PIN (4-8 digit)" else "PIN Baru (kosongkan jika tetap)") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(checked = active, onCheckedChange = { active = it })
                        Text(state.t(" Akun Aktif", " Active"), modifier = Modifier.padding(start = 6.dp))
                    }
                }
            },
            confirmButton = {
                PrimaryActionButton(
                    text = state.t("Simpan", "Save"),
                    enabled = name.isNotBlank() && ((target.id != 0L && pin.isEmpty()) || pin.length in 4..8),
                    onClick = {
                        onSaveUser(
                            if (target.id == 0L) null else target.id,
                            name.trim(),
                            roleId,
                            pin.ifBlank { null },
                            active
                        )
                        editingUser = null
                    }
                )
            },
            dismissButton = { TextButton(onClick = { editingUser = null }) { Text(state.t("Batal", "Cancel")) } }
        )
    }

    editingRole?.let { target ->
        var nameId by remember(target.id) { mutableStateOf(target.nameId) }
        var nameEn by remember(target.id) { mutableStateOf(target.nameEn) }
        val perms = remember(target.id) { mutableStateListOf<String>().apply { addAll(target.permissions) } }
        AlertDialog(
            onDismissRequest = { editingRole = null },
            containerColor = AndaColors.PaperCard,
            title = { Text(if (target.id.isEmpty()) state.t("Role Baru", "New Role") else state.t("Edit Role", "Edit Role"), style = MaterialTheme.typography.headlineMedium) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .heightIn(max = 380.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    OutlinedTextField(value = nameId, onValueChange = { nameId = it }, label = { Text("Nama Role (ID)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = nameEn, onValueChange = { nameEn = it }, label = { Text("Role Name (EN)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    ALL_PERMISSIONS.forEach { (permKey, permLabel) ->
                        val checked = perms.contains(permKey)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (checked) perms.remove(permKey) else perms.add(permKey)
                                }
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = {
                                    if (it) { if (!perms.contains(permKey)) perms.add(permKey) }
                                    else perms.remove(permKey)
                                }
                            )
                            Text(permLabel, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            },
            confirmButton = {
                PrimaryActionButton(
                    text = state.t("Simpan", "Save"),
                    enabled = nameId.isNotBlank() && perms.isNotEmpty(),
                    onClick = {
                        onSaveRole(
                            target.id.ifEmpty { null },
                            nameId.trim(),
                            nameEn.trim().ifEmpty { nameId.trim() },
                            perms.toList()
                        )
                        editingRole = null
                    }
                )
            },
            dismissButton = { TextButton(onClick = { editingRole = null }) { Text(state.t("Batal", "Cancel")) } }
        )
    }
}

