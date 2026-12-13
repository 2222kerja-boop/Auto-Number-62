package com.example.autonumberchecker

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.autonumberchecker.data.NumberQueueManager
import com.example.autonumberchecker.data.NumberStatus
import com.example.autonumberchecker.data.PhoneItem
import com.example.autonumberchecker.service.AutoScreenService
import com.example.autonumberchecker.service.FloatingControlService
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = Color(0xFF0A111A),
                    surface = Color(0xFF121C29),
                    primary = Color(0xFF38E8FF)
                )
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color(0xFF0A111A)
                ) {
                    AutoNumberDashboardScreen()
                }
            }
        }
    }
}

private enum class FilterTab(val label: String) {
    ALL("Semua"),
    VERIFIED("OTP Muncul"),
    SKIPPED("Skip")
}

@Composable
fun AutoNumberDashboardScreen() {
    val context = LocalContext.current
    val state by NumberQueueManager.state.collectAsState()
    val coroutineScope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var selectedTab by remember { mutableStateOf(FilterTab.ALL) }
    var searchQuery by remember { mutableStateOf("") }
    var showPasteDialog by remember { mutableStateOf(false) }
    var pasteInputText by remember { mutableStateOf("") }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            NumberQueueManager.loadFromTxtUri(context, uri)
            searchQuery = ""
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    // Filter berdasarkan tab & pencarian nomor (contoh: "55888") atau urutan (contoh: "#30001" / "30001")
    val filteredItems = remember(state.items, selectedTab, searchQuery) {
        val trimmed = searchQuery.trim()
        val isOrderSearch = trimmed.startsWith("#")
        val cleanQuery = trimmed.removePrefix("#").replace(Regex("[^0-9]"), "")

        state.items.mapIndexedNotNull { index, item ->
            val tabMatches = when (selectedTab) {
                FilterTab.ALL -> true
                FilterTab.VERIFIED -> item.status == NumberStatus.VERIFIED
                FilterTab.SKIPPED -> item.status == NumberStatus.SKIPPED
            }
            if (!tabMatches) return@mapIndexedNotNull null

            if (cleanQuery.isEmpty()) {
                Pair(index, item)
            } else {
                val orderNumberStr = (index + 1).toString()
                val matchesOrder = orderNumberStr == cleanQuery || (!isOrderSearch && orderNumberStr.contains(cleanQuery))
                val matchesPhone = !isOrderSearch && (
                    item.cleanNumber.contains(cleanQuery) ||
                    item.fullIndonesiaNumber.replace("+", "").contains(cleanQuery)
                )
                if (matchesOrder || matchesPhone) Pair(index, item) else null
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header Utama
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color(0xFF111B28),
            border = BorderStroke(1.dp, Color(0xFF1F3147)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF192B3E)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.SmartToy,
                            contentDescription = null,
                            tint = Color(0xFF38E8FF),
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "AutoNumber AI +62",
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Web Manager • Prioritas SMS",
                            color = Color(0xFF38E8FF),
                            fontSize = 11.sp
                        )
                    }
                }

                IconButton(
                    onClick = { NumberQueueManager.resetAllToPending() },
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF192B3E))
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Reset",
                        tint = Color(0xFF38E8FF),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // Statistik 4 Kartu
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StatCard(
                title = "Total",
                value = state.totalCount.toString(),
                valueColor = Color(0xFF38E8FF),
                modifier = Modifier.weight(1f)
            )
            StatCard(
                title = "OTP Muncul",
                value = state.verifiedCount.toString(),
                valueColor = Color(0xFF2EE59D),
                modifier = Modifier.weight(1f)
            )
            StatCard(
                title = "Skip",
                value = state.skippedCount.toString(),
                valueColor = Color(0xFFFF5252),
                modifier = Modifier.weight(1f)
            )
            StatCard(
                title = "Sisa",
                value = state.pendingCount.toString(),
                valueColor = Color(0xFFFFB74D),
                modifier = Modifier.weight(1f)
            )
        }

        // Kartu Nomor Aktif & Kontrol Cepat
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color(0xFF111B28),
            border = BorderStroke(1.dp, Color(0xFF1F3147)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val currentPos = if (state.currentIndex >= 0) state.currentIndex + 1 else 0
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color(0xFF132D3E)
                    ) {
                        Text(
                            text = "Antrean: $currentPos / ${state.totalCount}",
                            color = Color(0xFF38E8FF),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    Text(
                        text = "Timer OTP: ${state.otpTimeoutSeconds}d",
                        color = Color(0xFFFFB74D),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                // Kotak Display Nomor Aktif
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFF0A111A),
                    border = BorderStroke(1.dp, Color(0xFF1F3147)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "+62",
                                color = Color(0xFF38E8FF),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = state.currentItem?.cleanNumber ?: "-",
                                color = Color.White,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                val num = state.currentItem?.cleanNumber ?: return@OutlinedButton
                                copyToClipboard(context, num)
                                Toast.makeText(context, "Disalin: $num", Toast.LENGTH_SHORT).show()
                            },
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, Color(0xFF38E8FF)),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier.height(32.dp)
                        ) {
                            Text("Salin", color = Color(0xFF38E8FF), fontSize = 12.sp)
                        }
                    }
                }

                // 3 Tombol Aksi Utama
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            if (!Settings.canDrawOverlays(context)) {
                                Toast.makeText(context, "Izinkan tampil di atas aplikasi lain", Toast.LENGTH_LONG).show()
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                        Uri.parse("package:${context.packageName}")
                                    )
                                )
                                return@Button
                            }
                            if (!isAccessibilityServiceEnabled(context)) {
                                Toast.makeText(context, "Aktifkan Layanan Aksesibilitas AutoNumber AI", Toast.LENGTH_LONG).show()
                                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                                return@Button
                            }
                            state.currentItem?.let { copyToClipboard(context, it.cleanNumber) }
                            val overlayIntent = Intent(context, FloatingControlService::class.java)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                context.startForegroundService(overlayIntent)
                            } else {
                                context.startService(overlayIntent)
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF38E8FF)),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = "▶ Salin & Cek",
                            color = Color(0xFF06131D),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }

                    Button(
                        onClick = {
                            NumberQueueManager.markCurrentAs(NumberStatus.VERIFIED, "OTP Muncul")
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF22C55E)),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = "✓ OTP Muncul",
                            color = Color(0xFF04140A),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }

                    Button(
                        onClick = {
                            NumberQueueManager.markCurrentAs(NumberStatus.SKIPPED, "Skip Manual")
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3B1822)),
                        border = BorderStroke(1.dp, Color(0xFF7F1D1D)),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = "✕ Skip / Cooldown",
                            color = Color(0xFFFF6B6B),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // Baris Upload .TXT & Tempel Nomor
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = { filePickerLauncher.launch(arrayOf("text/plain", "*/*")) },
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = Color(0xFF111B28)),
                border = BorderStroke(1.dp, Color(0xFF1F3147)),
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.FolderOpen,
                    contentDescription = null,
                    tint = Color(0xFFFFCA28),
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Upload .TXT", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }

            OutlinedButton(
                onClick = {
                    pasteInputText = ""
                    showPasteDialog = true
                },
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = Color(0xFF111B28)),
                border = BorderStroke(1.dp, Color(0xFF1F3147)),
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.ContentPaste,
                    contentDescription = null,
                    tint = Color(0xFFB0BEC5),
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Tempel Nomor", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        // Baris Filter Tab + KOTAK CARI NOMOR / URUTAN DI SAMPING SKIP
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterTab.entries.forEach { tab ->
                val isSelected = selectedTab == tab
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isSelected) Color(0xFF283548) else Color(0xFF111B28),
                    border = BorderStroke(
                        1.dp,
                        if (isSelected) Color(0xFF38E8FF) else Color(0xFF1F3147)
                    ),
                    modifier = Modifier
                        .height(34.dp)
                        .clickable { selectedTab = tab }
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 10.dp)
                    ) {
                        Text(
                            text = tab.label,
                            color = if (isSelected) Color.White else Color(0xFF90A4AE),
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }

            // Kolom Cari Nomor (contoh: 55888) atau Urutan (contoh: #30001) di samping Skip
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color(0xFF111B28),
                border = BorderStroke(
                    1.dp,
                    if (searchQuery.isNotEmpty()) Color(0xFF38E8FF) else Color(0xFF1F3147)
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "Cari",
                        tint = Color(0xFF38E8FF),
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = "Cari 55888 / #30001",
                                color = Color(0xFF607D8B),
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { newValue ->
                                searchQuery = newValue
                                coroutineScope.launch {
                                    listState.scrollToItem(0)
                                }
                            },
                            singleLine = true,
                            textStyle = TextStyle(
                                color = Color.White,
                                fontSize = 12.sp
                            ),
                            cursorBrush = SolidColor(Color(0xFF38E8FF)),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (searchQuery.isNotEmpty()) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Hapus pencarian",
                            tint = Color(0xFF90A4AE),
                            modifier = Modifier
                                .size(15.dp)
                                .clickable { searchQuery = "" }
                        )
                    }
                }
            }
        }

        // Info hasil pencarian bila sedang mencari
        if (searchQuery.isNotBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Hasil pencarian \"${searchQuery.trim()}\": ${filteredItems.size} nomor",
                    color = Color(0xFF38E8FF),
                    fontSize = 11.sp
                )
                Text(
                    text = "Reset Cari",
                    color = Color(0xFFFFB74D),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { searchQuery = "" }
                )
            }
        }

        // Daftar Nomor Antrean
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 16.dp)
        ) {
            itemsIndexed(
                items = filteredItems,
                key = { _, pair -> pair.first }
            ) { _, (originalIndex, item) ->
                val isCurrent = originalIndex == state.currentIndex
                PhoneQueueRowItem(
                    orderNumber = originalIndex + 1,
                    item = item,
                    isSelected = isCurrent,
                    onClick = {
                        val selected = NumberQueueManager.selectNumberAtIndex(originalIndex)
                        if (selected != null) {
                            copyToClipboard(context, selected.cleanNumber)
                            Toast.makeText(
                                context,
                                "Nomor #${originalIndex + 1} (${selected.cleanNumber}) dipilih & siap di Gboard",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                )
            }
        }
    }

    // Dialog Tempel Nomor
    if (showPasteDialog) {
        AlertDialog(
            onDismissRequest = { showPasteDialog = false },
            containerColor = Color(0xFF121C29),
            title = { Text("Tempel Daftar Nomor", color = Color.White) },
            text = {
                OutlinedTextField(
                    value = pasteInputText,
                    onValueChange = { pasteInputText = it },
                    placeholder = { Text("Tempel nomor per baris...", color = Color.Gray) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (pasteInputText.isNotBlank()) {
                            NumberQueueManager.loadFromRawText(pasteInputText)
                            searchQuery = ""
                        }
                        showPasteDialog = false
                    }
                ) {
                    Text("Simpan", color = Color(0xFF38E8FF), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showPasteDialog = false }) {
                    Text("Batal", color = Color(0xFF90A4AE))
                }
            }
        )
    }
}

@Composable
private fun StatCard(
    title: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color(0xFF111B28),
        border = BorderStroke(1.dp, Color(0xFF1F3147)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                color = valueColor,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = title,
                color = Color(0xFF90A4AE),
                fontSize = 11.sp,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun PhoneQueueRowItem(
    orderNumber: Int,
    item: PhoneItem,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val (statusLabel, statusBg, statusTextColor) = when (item.status) {
        NumberStatus.PENDING -> Triple("Menunggu", Color(0xFF1E293B), Color(0xFF94A3B8))
        NumberStatus.PROCESSING -> Triple("Proses...", Color(0xFF0E3A4D), Color(0xFF38E8FF))
        NumberStatus.VERIFIED -> Triple("OTP Muncul", Color(0xFF103824), Color(0xFF2EE59D))
        NumberStatus.SKIPPED -> Triple("Skip", Color(0xFF3D1922), Color(0xFFFF6B6B))
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isSelected) Color(0xFF142738) else Color(0xFF111B28),
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) Color(0xFF38E8FF) else Color(0xFF1F3147)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "#$orderNumber • +62${item.cleanNumber}",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Asli: ${item.rawNumber}",
                    color = Color(0xFF78909C),
                    fontSize = 11.sp
                )
            }

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = statusBg
            ) {
                Text(
                    text = statusLabel,
                    color = statusTextColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }
    }
}

private fun copyToClipboard(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("gboard_phone_number", text))
}

private fun isAccessibilityServiceEnabled(context: Context): Boolean {
    val expectedComponentName = "${context.packageName}/${AutoScreenService::class.java.canonicalName}"
    val enabledServicesSetting = Settings.Secure.getString(
        context.contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
    ) ?: return false
    val colonSplitter = TextUtils.SimpleStringSplitter(':')
    colonSplitter.setString(enabledServicesSetting)
    while (colonSplitter.hasNext()) {
        val componentName = colonSplitter.next()
        if (componentName.equals(expectedComponentName, ignoreCase = true)) {
            return true
        }
    }
    return false
}
