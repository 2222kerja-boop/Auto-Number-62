package com.example.autonumberchecker

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.autonumberchecker.data.AutomationState
import com.example.autonumberchecker.data.NumberQueueManager
import com.example.autonumberchecker.data.NumberStatus
import com.example.autonumberchecker.data.PhoneItem
import com.example.autonumberchecker.service.AutoScreenService
import com.example.autonumberchecker.service.FloatingControlService

private enum class QueueFilterTab {
    ALL, OTP_FOUND, SKIPPED
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color(0xFF08111A)
                ) {
                    MainAutomationScreen()
                }
            }
        }
    }
}

@Composable
fun MainAutomationScreen() {
    val context = LocalContext.current
    val state by NumberQueueManager.state.collectAsState()
    var selectedTab by remember { mutableStateOf(QueueFilterTab.ALL) }
    var searchExpanded by remember { mutableStateOf(false) }
    var showPasteDialog by remember { mutableStateOf(false) }
    var pasteInputText by remember { mutableStateOf("") }

    val txtPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            NumberQueueManager.loadFromTxtUri(context, uri)
        }
    }

    val filteredEntries = remember(state.items, selectedTab, state.searchQuery) {
        val q = state.searchQuery.trim()
        state.items.mapIndexedNotNull { originalIndex, item ->
            val matchFilter = when (selectedTab) {
                QueueFilterTab.ALL -> true
                QueueFilterTab.OTP_FOUND -> item.status == NumberStatus.VERIFIED
                QueueFilterTab.SKIPPED -> item.status == NumberStatus.SKIPPED
            }
            val matchQuery = q.isEmpty() ||
                item.cleanNumber.contains(q, ignoreCase = true) ||
                item.rawNumber.contains(q, ignoreCase = true) ||
                item.fullIndonesiaNumber.contains(q, ignoreCase = true)

            if (matchFilter && matchQuery) originalIndex to item else null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(14.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "AutoNumber AI +62",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Web Manager • Prioritas SMS",
                    color = Color(0xFF38E8FF),
                    fontSize = 12.sp
                )
            }

            IconButton(
                onClick = { NumberQueueManager.resetAllToPending() },
                modifier = Modifier.background(Color(0xFF132232), RoundedCornerShape(10.dp))
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Reset Antrean",
                    tint = Color(0xFF38E8FF)
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Statistik 4 Kartu
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StatBoxCard("Total", state.totalCount.toString(), Color(0xFF38E8FF), Modifier.weight(1f))
            StatBoxCard("OTP Muncul", state.verifiedCount.toString(), Color(0xFF00E676), Modifier.weight(1f))
            StatBoxCard("Skip", state.skippedCount.toString(), Color(0xFFFF5252), Modifier.weight(1f))
            StatBoxCard("Sisa", state.pendingCount.toString(), Color(0xFF80D8FF), Modifier.weight(1f))
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Kartu Nomor Aktif & Kontrol
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, Color(0xFF1E3246)),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF0D1926))
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                val activeDisplayIdx = if (state.currentIndex >= 0) state.currentIndex + 1 else 0
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Antrean: $activeDisplayIdx / ${state.totalCount}",
                        color = Color(0xFF38E8FF),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = state.statusMessage,
                        color = Color(0xFFFFB74D),
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = state.currentItem?.fullIndonesiaNumber ?: "+62 -",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    OutlinedButton(
                        onClick = {
                            val num = state.currentItem?.cleanNumber ?: return@OutlinedButton
                            copyToClipboard(context, num)
                            Toast.makeText(context, "Disalin: $num", Toast.LENGTH_SHORT).show()
                        },
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("Salin", color = Color.White, fontSize = 12.sp)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            startFloatingAndLaunchWhatsApp(context, state)
                        },
                        modifier = Modifier.weight(1.2f),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF38E8FF)),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("▶ Salin & Cek", color = Color(0xFF05131D), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }

                    Button(
                        onClick = {
                            NumberQueueManager.markCurrentAs(NumberStatus.VERIFIED, "OTP Muncul")
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00C853)),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("✓ OTP", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }

                    Button(
                        onClick = {
                            NumberQueueManager.markCurrentAs(NumberStatus.SKIPPED, "Skip Manual")
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3B1820)),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("✕ Skip", color = Color(0xFFFF8A80), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Tombol Upload .TXT & Tempel Nomor
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = { txtPickerLauncher.launch(arrayOf("text/plain", "*/*")) },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Upload .TXT", color = Color.White, fontSize = 12.sp)
            }

            OutlinedButton(
                onClick = {
                    pasteInputText = ""
                    showPasteDialog = true
                },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Tempel Nomor", color = Color.White, fontSize = 12.sp)
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Baris Filter: Semua | OTP Muncul | Skip | Cari (di samping Skip)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(
                selected = selectedTab == QueueFilterTab.ALL,
                onClick = { selectedTab = QueueFilterTab.ALL },
                label = { Text("Semua", fontSize = 11.sp) }
            )
            FilterChip(
                selected = selectedTab == QueueFilterTab.OTP_FOUND,
                onClick = { selectedTab = QueueFilterTab.OTP_FOUND },
                label = { Text("OTP Muncul", fontSize = 11.sp) }
            )
            FilterChip(
                selected = selectedTab == QueueFilterTab.SKIPPED,
                onClick = { selectedTab = QueueFilterTab.SKIPPED },
                label = { Text("Skip", fontSize = 11.sp) }
            )

            // Tombol Cari Nomor tepat di samping Skip
            OutlinedButton(
                onClick = {
                    searchExpanded = !searchExpanded
                    if (!searchExpanded) {
                        NumberQueueManager.updateSearchQuery("")
                    }
                },
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                border = BorderStroke(
                    1.dp,
                    if (state.searchQuery.isNotEmpty() || searchExpanded) Color(0xFF38E8FF) else Color(0xFF37474F)
                )
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "Cari Nomor",
                    tint = Color(0xFF38E8FF),
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("Cari", color = Color.White, fontSize = 11.sp, maxLines = 1)
            }
        }

        // Kotak Input Pencarian Nomor (misal: 55888)
        if (searchExpanded || state.searchQuery.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = { NumberQueueManager.updateSearchQuery(it) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("Cari nomor (contoh: 55888)...", fontSize = 13.sp) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = Color(0xFF38E8FF)
                    )
                },
                trailingIcon = {
                    if (state.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { NumberQueueManager.updateSearchQuery("") }) {
                            Icon(
                                imageVector = Icons.Default.Clear,
                                contentDescription = "Hapus pencarian"
                            )
                        }
                    }
                },
                shape = RoundedCornerShape(12.dp)
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Daftar Antrean Nomor
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(filteredEntries, key = { _, pair -> pair.second.id }) { _, (originalIndex, item) ->
                val isSelected = originalIndex == state.currentIndex
                NumberQueueItemCard(
                    orderNumber = originalIndex + 1,
                    item = item,
                    isSelected = isSelected,
                    onClick = {
                        val chosen = NumberQueueManager.selectNumberAtIndex(originalIndex)
                        if (chosen != null) {
                            copyToClipboard(context, chosen.cleanNumber)
                            Toast.makeText(
                                context,
                                "Nomor #${originalIndex + 1} (${chosen.cleanNumber}) dipilih & siap di Gboard",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                )
            }
        }
    }

    if (showPasteDialog) {
        AlertDialog(
            onDismissRequest = { showPasteDialog = false },
            title = { Text("Tempel Daftar Nomor") },
            text = {
                OutlinedTextField(
                    value = pasteInputText,
                    onValueChange = { pasteInputText = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp),
                    placeholder = { Text("Tempel nomor per baris...") }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        NumberQueueManager.loadFromRawText(pasteInputText)
                        showPasteDialog = false
                    }
                ) {
                    Text("Muat Nomor")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPasteDialog = false }) {
                    Text("Batal")
                }
            }
        )
    }
}

@Composable
private fun StatBoxCard(title: String, value: String, accentColor: Color, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0E1A26))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = value, color = accentColor, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(text = title, color = Color(0xFF90A4AE), fontSize = 11.sp)
        }
    }
}

@Composable
private fun NumberQueueItemCard(
    orderNumber: Int,
    item: PhoneItem,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val (badgeText, badgeColor, badgeBg) = when (item.status) {
        NumberStatus.PENDING -> Triple("Menunggu", Color(0xFFB0BEC5), Color(0xFF1C2B3A))
        NumberStatus.PROCESSING -> Triple("Proses...", Color(0xFF38E8FF), Color(0xFF10344A))
        NumberStatus.VERIFIED -> Triple("OTP", Color(0xFF00E676), Color(0xFF0E3324))
        NumberStatus.SKIPPED -> Triple("Skip", Color(0xFFFF8A80), Color(0xFF3B1820))
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) Color(0xFF38E8FF) else Color(0xFF1E3246)
        ),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0E1A26))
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
                    text = "#$orderNumber • ${item.fullIndonesiaNumber}",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Text(
                    text = "Asli: ${item.rawNumber}",
                    color = Color(0xFF78909C),
                    fontSize = 12.sp
                )
            }

            Surface(shape = RoundedCornerShape(8.dp), color = badgeBg) {
                Text(
                    text = badgeText,
                    color = badgeColor,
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

private fun startFloatingAndLaunchWhatsApp(context: Context, state: AutomationState) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context)) {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        )
        context.startActivity(intent)
        return
    }

    val overlayIntent = Intent(context, FloatingControlService::class.java)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.startForegroundService(overlayIntent)
    } else {
        context.startService(overlayIntent)
    }

    val service = AutoScreenService.instance
    if (service == null) {
        Toast.makeText(
            context,
            "Aktifkan layanan Aksesibilitas AutoNumber AI +62 terlebih dahulu!",
            Toast.LENGTH_LONG
        ).show()
        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        return
    }

    val currentItem = state.currentItem
    if (currentItem != null) {
        copyToClipboard(context, currentItem.cleanNumber)
    }

    NumberQueueManager.setRunning(true, "Membuka WhatsApp...")
    service.startAutomationCycle()

    val waIntent = context.packageManager.getLaunchIntentForPackage("com.whatsapp")
        ?: context.packageManager.getLaunchIntentForPackage("com.whatsapp.w4b")
    if (waIntent != null) {
        waIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(waIntent)
    }
}
