package com.example.autonumberchecker

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.autonumberchecker.data.NumberQueueManager
import com.example.autonumberchecker.data.NumberStatus
import com.example.autonumberchecker.data.PhoneItem
import com.example.autonumberchecker.service.AutoScreenService
import com.example.autonumberchecker.service.FloatingControlService
import com.example.autonumberchecker.ui.theme.AutoNumberCheckerTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AutoNumberCheckerTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color(0xFF070D14)
                ) {
                    MainLobbyScreen()
                }
            }
        }
    }
}

fun copyNumberToGboardClipboard(context: Context, number: String, toastText: String? = null) {
    if (number.isBlank() || number == "-") return
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip = ClipData.newPlainText("gboard_phone_number", number)
    clipboard.setPrimaryClip(clip)
    if (toastText != null) {
        Toast.makeText(context, toastText, Toast.LENGTH_SHORT).show()
    }
}

fun isAccessibilityServiceEnabled(context: Context): Boolean {
    if (AutoScreenService.instance != null) return true
    val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
    val enabledServices = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
    return enabledServices.any {
        it.resolveInfo.serviceInfo.packageName == context.packageName
    }
}

@Composable
fun LobbyRobotMascot(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0x3838E8FF), Color.Transparent)
            ),
            radius = w * 0.5f
        )

        drawRoundRect(
            color = Color(0xFFDCE4EC),
            topLeft = Offset(w * 0.42f, h * 0.13f),
            size = Size(w * 0.16f, h * 0.08f),
            cornerRadius = CornerRadius(8f, 8f)
        )

        drawRoundRect(
            color = Color(0xFFCFD8E3),
            topLeft = Offset(w * 0.18f, h * 0.34f),
            size = Size(w * 0.08f, h * 0.18f),
            cornerRadius = CornerRadius(8f, 8f)
        )
        drawRoundRect(
            color = Color(0xFFCFD8E3),
            topLeft = Offset(w * 0.74f, h * 0.34f),
            size = Size(w * 0.08f, h * 0.18f),
            cornerRadius = CornerRadius(8f, 8f)
        )

        drawRoundRect(
            color = Color(0xFFF4F7FA),
            topLeft = Offset(w * 0.23f, h * 0.20f),
            size = Size(w * 0.54f, h * 0.44f),
            cornerRadius = CornerRadius(w * 0.16f, w * 0.16f)
        )

        drawRoundRect(
            color = Color(0xFF0B2230),
            topLeft = Offset(w * 0.29f, h * 0.26f),
            size = Size(w * 0.42f, h * 0.32f),
            cornerRadius = CornerRadius(w * 0.11f, w * 0.11f)
        )

        drawArc(
            color = Color(0xFF38E8FF),
            startAngle = 190f,
            sweepAngle = 160f,
            useCenter = false,
            topLeft = Offset(w * 0.35f, h * 0.35f),
            size = Size(w * 0.10f, h * 0.09f),
            style = Stroke(width = w * 0.032f, cap = StrokeCap.Round)
        )
        drawArc(
            color = Color(0xFF38E8FF),
            startAngle = 190f,
            sweepAngle = 160f,
            useCenter = false,
            topLeft = Offset(w * 0.55f, h * 0.35f),
            size = Size(w * 0.10f, h * 0.09f),
            style = Stroke(width = w * 0.032f, cap = StrokeCap.Round)
        )

        drawArc(
            color = Color(0xFF38E8FF),
            startAngle = 10f,
            sweepAngle = 160f,
            useCenter = true,
            topLeft = Offset(w * 0.45f, h * 0.43f),
            size = Size(w * 0.10f, h * 0.08f)
        )

        drawRoundRect(
            color = Color(0xFFE8EEF5),
            topLeft = Offset(w * 0.32f, h * 0.67f),
            size = Size(w * 0.36f, h * 0.24f),
            cornerRadius = CornerRadius(w * 0.12f, w * 0.12f)
        )
    }
}

@Composable
fun LobbyStatCard(label: String, count: Int, accentColor: Color, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.border(1.dp, Color(0xFF1A2E44), RoundedCornerShape(14.dp)),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF101C2B)),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = count.toString(),
                color = accentColor,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 18.sp
            )
            Text(
                text = label,
                color = Color(0xFF90A4AE),
                fontSize = 11.sp,
                maxLines = 1
            )
        }
    }
}

@Composable
fun LobbyPhoneRow(numberOrder: Int, item: PhoneItem, isActive: Boolean, onSelectNumber: () -> Unit) {
    val (label, color) = when (item.status) {
        NumberStatus.PENDING -> "Menunggu" to Color(0xFF90A4AE)
        NumberStatus.PROCESSING -> "Proses..." to Color(0xFF38E8FF)
        NumberStatus.VERIFIED -> "OTP Muncul" to Color(0xFF00E676)
        NumberStatus.SKIPPED -> "Skip" to Color(0xFFFF5252)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (isActive) Color(0xFF162B42) else Color(0xFF132234))
            .border(
                width = if (isActive) 1.dp else 0.dp,
                color = if (isActive) Color(0xFF38E8FF) else Color.Transparent,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable { onSelectNumber() }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "#$numberOrder • ${item.fullIndonesiaNumber}",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
            Text(
                text = "Asli: ${item.rawNumber}",
                color = Color(0xFF78909C),
                fontSize = 11.sp
            )
        }
        Surface(
            color = color.copy(alpha = 0.16f),
            shape = RoundedCornerShape(8.dp)
        ) {
            Text(
                text = label,
                color = color,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
fun MainLobbyScreen() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by NumberQueueManager.state.collectAsState()

    var hasOverlayPermission by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var hasAccessibilityPermission by remember { mutableStateOf(isAccessibilityServiceEnabled(context)) }
    var selectedFilter by remember { mutableStateOf<NumberStatus?>(null) }
    var showPasteDialog by remember { mutableStateOf(false) }
    var pasteInputText by remember { mutableStateOf("") }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasOverlayPermission = Settings.canDrawOverlays(context)
                hasAccessibilityPermission = isAccessibilityServiceEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val txtPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            NumberQueueManager.loadFromTxtUri(context, uri)
            val firstNum = NumberQueueManager.state.value.items.firstOrNull()?.cleanNumber
            if (firstNum != null) {
                copyNumberToGboardClipboard(context, firstNum)
            }
            Toast.makeText(context, "Daftar nomor dimuat & siap di Gboard", Toast.LENGTH_SHORT).show()
        }
    }

    val activeIndex = if (state.currentIndex in state.items.indices) {
        state.currentIndex
    } else {
        state.items.indexOfFirst { it.status == NumberStatus.PENDING || it.status == NumberStatus.PROCESSING }
    }
    val activeItem = state.items.getOrNull(activeIndex)
    val activeIndexDisplay = if (activeItem != null && activeIndex >= 0) activeIndex + 1 else 0

    val filteredItems = remember(state.items, selectedFilter) {
        if (selectedFilter == null) state.items.mapIndexed { idx, item -> idx to item }
        else state.items.mapIndexedNotNull { idx, item -> if (item.status == selectedFilter) idx to item else null }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF070D14))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF0D1724)),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, Color(0xFF1A2E44), RoundedCornerShape(18.dp))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LobbyRobotMascot(modifier = Modifier.size(46.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "AutoNumber AI +62",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                        Text(
                            text = "Web Manager • Prioritas SMS",
                            color = Color(0xFF38E8FF),
                            fontSize = 11.sp
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF13263A))
                        .border(1.dp, Color(0xFF234768), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    IconButton(
                        onClick = {
                            if (!hasOverlayPermission) {
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                        Uri.parse("package:${context.packageName}")
                                    )
                                )
                            } else if (!hasAccessibilityPermission) {
                                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                            } else {
                                NumberQueueManager.resetAllToPending()
                                NumberQueueManager.state.value.items.firstOrNull()?.let {
                                    copyNumberToGboardClipboard(context, it.cleanNumber)
                                }
                                Toast.makeText(context, "Antrean di-reset", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            imageVector = if (!hasOverlayPermission || !hasAccessibilityPermission)
                                Icons.Default.Settings
                            else
                                Icons.Default.Refresh,
                            contentDescription = "Reset / Izin",
                            tint = Color(0xFF38E8FF),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LobbyStatCard("Total", state.totalCount, Color(0xFF38E8FF), Modifier.weight(1f))
            LobbyStatCard("OTP Muncul", state.verifiedCount, Color(0xFF00E676), Modifier.weight(1f))
            LobbyStatCard("Skip", state.skippedCount, Color(0xFFFF5252), Modifier.weight(1f))
            LobbyStatCard("Sisa", state.pendingCount, Color(0xFFFFD740), Modifier.weight(1f))
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = Color(0xFF0E1B2B)),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, Color(0xFF287A96), RoundedCornerShape(18.dp))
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
                    Surface(
                        color = Color(0xFF153147),
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Text(
                            text = "Antrean: $activeIndexDisplay / ${state.totalCount}",
                            color = Color(0xFF38E8FF),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    Text(
                        text = if (state.isRunning) state.statusMessage else "Timer OTP: ${state.otpTimeoutSeconds}d",
                        color = Color(0xFFFFD740),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF08101A))
                        .border(1.dp, Color(0xFF192C40), RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Text(
                            text = "+62",
                            color = Color(0xFF38E8FF),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = activeItem?.cleanNumber ?: "-",
                            color = Color.White,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            val num = activeItem?.cleanNumber
                            if (num != null) {
                                copyNumberToGboardClipboard(context, num, "Disalin ke Gboard: $num")
                            } else {
                                Toast.makeText(context, "Belum ada nomor aktif", Toast.LENGTH_SHORT).show()
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Text("Salin", color = Color(0xFF38E8FF), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            if (!hasOverlayPermission || !hasAccessibilityPermission) {
                                Toast.makeText(
                                    context,
                                    "Aktifkan izin Overlay & Aksesibilitas dulu!",
                                    Toast.LENGTH_LONG
                                ).show()
                                return@Button
                            }
                            if (state.totalCount == 0) {
                                Toast.makeText(context, "Upload atau tempel nomor dulu!", Toast.LENGTH_SHORT).show()
                                return@Button
                            }
                            activeItem?.let {
                                copyNumberToGboardClipboard(context, it.cleanNumber)
                            }
                            val intent = Intent(context, FloatingControlService::class.java)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                context.startForegroundService(intent)
                            } else {
                                context.startService(intent)
                            }
                            Toast.makeText(context, "Ikon kontrol aktif & nomor siap di Gboard", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1.25f).height(44.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF38E8FF),
                            contentColor = Color(0xFF05131D)
                        ),
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) {
                        Text(
                            text = "▶ Salin & Cek",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            maxLines = 1
                        )
                    }

                    Button(
                        onClick = {
                            if (activeItem != null) {
                                NumberQueueManager.markCurrentAs(NumberStatus.VERIFIED, "OTP Muncul")
                                val nextNum = NumberQueueManager.state.value.currentItem?.cleanNumber
                                if (nextNum != null) {
                                    copyNumberToGboardClipboard(context, nextNum)
                                }
                                Toast.makeText(context, "${activeItem.fullIndonesiaNumber} ditandai OTP Muncul", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, "Belum ada nomor dimuat", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.weight(1f).height(44.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF00E676),
                            contentColor = Color(0xFF041A0C)
                        ),
                        contentPadding = PaddingValues(horizontal = 6.dp)
                    ) {
                        Text(
                            text = "✓ OTP Muncul",
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            maxLines = 1
                        )
                    }

                    Button(
                        onClick = {
                            if (activeItem != null) {
                                NumberQueueManager.markCurrentAs(NumberStatus.SKIPPED, "Skip / Cooldown")
                                val nextItem = NumberQueueManager.state.value.currentItem
                                if (nextItem != null) {
                                    copyNumberToGboardClipboard(context, nextItem.cleanNumber, "Skip! Nomor berikut: ${nextItem.cleanNumber}")
                                }
                            } else {
                                Toast.makeText(context, "Belum ada nomor dimuat", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.weight(1f).height(44.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF2B141A),
                            contentColor = Color(0xFFFF5252)
                        ),
                        contentPadding = PaddingValues(horizontal = 6.dp)
                    ) {
                        Text(
                            text = "✕ Skip / Cooldown",
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            lineHeight = 12.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = { txtPickerLauncher.launch(arrayOf("text/plain", "*/*")) },
                modifier = Modifier.weight(1f).height(44.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.FolderOpen, contentDescription = null, tint = Color(0xFFFFD740), modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Upload .TXT", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
            }

            OutlinedButton(
                onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    val clipText = clipboard.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                    if (clipText.isNotBlank()) {
                        pasteInputText = clipText
                    }
                    showPasteDialog = true
                },
                modifier = Modifier.weight(1f).height(44.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.ContentPaste, contentDescription = null, tint = Color(0xFFE1BEE7), modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Tempel Nomor", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
            }
        }

        if (state.verifiedCount > 0) {
            Button(
                onClick = {
                    copyNumberToGboardClipboard(
                        context,
                        NumberQueueManager.getVerifiedNumbersText(),
                        "${state.verifiedCount} nomor OTP disalin!"
                    )
                },
                modifier = Modifier.fillMaxWidth().height(38.dp),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF00C853),
                    contentColor = Color(0xFF041A0C)
                )
            ) {
                Text("Salin Semua Nomor OTP (${state.verifiedCount})", fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = selectedFilter == null,
                onClick = { selectedFilter = null },
                label = { Text("Semua", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
            )
            FilterChip(
                selected = selectedFilter == NumberStatus.VERIFIED,
                onClick = { selectedFilter = NumberStatus.VERIFIED },
                label = { Text("OTP Muncul", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
            )
            FilterChip(
                selected = selectedFilter == NumberStatus.SKIPPED,
                onClick = { selectedFilter = NumberStatus.SKIPPED },
                label = { Text("Skip", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
            )
        }

        Card(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .border(1.dp, Color(0xFF1A2E44), RoundedCornerShape(18.dp)),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF0D1724)),
            shape = RoundedCornerShape(18.dp)
        ) {
            if (filteredItems.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (state.totalCount == 0)
                            "Belum ada nomor dimuat. Unggah file .TXT atau ketuk Tempel Nomor untuk mulai memproses nomor Indonesia (+62)."
                        else
                            "Tidak ada nomor di kategori ini.",
                        color = Color(0xFF8FA3B8),
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    itemsIndexed(filteredItems, key = { _, pair -> pair.second.id }) { _, (originalIndex, item) ->
                        LobbyPhoneRow(
                            numberOrder = originalIndex + 1,
                            item = item,
                            isActive = activeIndex == originalIndex,
                            onSelectNumber = {
                                val chosen = NumberQueueManager.selectNumberAtIndex(originalIndex)
                                if (chosen != null) {
                                    copyNumberToGboardClipboard(
                                        context,
                                        chosen.cleanNumber,
                                        "Nomor #${originalIndex + 1} (${chosen.cleanNumber}) dipilih & siap di Gboard"
                                    )
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    if (showPasteDialog) {
        AlertDialog(
            onDismissRequest = { showPasteDialog = false },
            containerColor = Color(0xFF101C2B),
            title = {
                Text(
                    text = "Tempel Daftar Nomor (+62)",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                OutlinedTextField(
                    value = pasteInputText,
                    onValueChange = { pasteInputText = it },
                    placeholder = {
                        Text(
                            text = "081234567890 / 6285712345678",
                            color = Color(0xFF607D8B)
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = Color(0xFF38E8FF),
                        unfocusedBorderColor = Color(0xFF1D334A)
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        NumberQueueManager.loadFromRawText(pasteInputText)
                        val firstNum = NumberQueueManager.state.value.items.firstOrNull()?.cleanNumber
                        if (firstNum != null) {
                            copyNumberToGboardClipboard(context, firstNum)
                        }
                        showPasteDialog = false
                        Toast.makeText(context, "Nomor dimuat & siap ditempel di Gboard", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF38E8FF),
                        contentColor = Color(0xFF05131D)
                    )
                ) {
                    Text("Muat Nomor", fontWeight = FontWeight.Bold)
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
