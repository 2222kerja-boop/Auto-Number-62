package com.example.autonumberchecker.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.BufferedReader
import java.io.InputStreamReader

enum class NumberStatus {
    PENDING,
    PROCESSING,
    VERIFIED,
    SKIPPED
}

data class PhoneItem(
    val id: Int,
    val rawNumber: String,
    val cleanNumber: String,
    val status: NumberStatus = NumberStatus.PENDING
) {
    val fullIndonesiaNumber: String get() = "+62$cleanNumber"
}

data class AutomationState(
    val fileName: String = "Belum ada file dipilih",
    val items: List<PhoneItem> = emptyList(),
    val currentIndex: Int = -1,
    val isRunning: Boolean = false,
    val statusMessage: String = "Siap",
    val otpTimeoutSeconds: Int = 15,
    val actionDelayMillis: Long = 800L
) {
    val totalCount: Int get() = items.size
    val verifiedCount: Int get() = items.count { it.status == NumberStatus.VERIFIED }
    val skippedCount: Int get() = items.count { it.status == NumberStatus.SKIPPED }
    val pendingCount: Int get() = items.count { it.status == NumberStatus.PENDING || it.status == NumberStatus.PROCESSING }
    val currentItem: PhoneItem? get() = items.getOrNull(currentIndex)
}

object NumberQueueManager {

    private val _state = MutableStateFlow(AutomationState())
    val state: StateFlow<AutomationState> = _state.asStateFlow()

    fun loadFromTxtUri(context: Context, uri: Uri) {
        val fileName = getFileName(context, uri)
        val rawText = context.contentResolver.openInputStream(uri)?.use { inputStream ->
            BufferedReader(InputStreamReader(inputStream)).readText()
        }.orEmpty()
        applyRawLines(fileName, rawText)
    }

    fun loadFromRawText(rawText: String) {
        applyRawLines("Tempelan Gboard", rawText)
    }

    private fun applyRawLines(sourceName: String, rawText: String) {
        val parsedList = mutableListOf<PhoneItem>()
        var index = 0
        rawText.lineSequence().forEach { line ->
            val cleaned = cleanIndonesiaNumber(line)
            if (cleaned.length >= 8) {
                parsedList.add(
                    PhoneItem(
                        id = index++,
                        rawNumber = line.trim(),
                        cleanNumber = cleaned
                    )
                )
            }
        }

        val initialIndex = if (parsedList.isNotEmpty()) 0 else -1

        _state.update {
            it.copy(
                fileName = sourceName,
                items = parsedList,
                currentIndex = initialIndex,
                isRunning = false,
                statusMessage = if (parsedList.isEmpty()) "Nomor kosong" else "Siap dijalankan"
            )
        }
    }

    private fun cleanIndonesiaNumber(raw: String): String {
        val digits = raw.replace(Regex("[^0-9]"), "")
        return when {
            digits.startsWith("62") -> digits.removePrefix("62")
            digits.startsWith("0") -> digits.removePrefix("0")
            else -> digits
        }
    }

    private fun getFileName(context: Context, uri: Uri): String {
        var name = "nomor_indo.txt"
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (cursor.moveToFirst() && nameIndex >= 0) {
                name = cursor.getString(nameIndex)
            }
        }
        return name
    }

    fun selectNumberAtIndex(index: Int): PhoneItem? {
        val currentList = _state.value.items
        if (index !in currentList.indices) return null

        val updatedList = currentList.mapIndexed { idx, item ->
            if (idx == index && item.status == NumberStatus.SKIPPED) {
                item.copy(status = NumberStatus.PENDING)
            } else {
                item
            }
        }
        val selected = updatedList[index]

        _state.update {
            it.copy(
                items = updatedList,
                currentIndex = index,
                statusMessage = "Dipilih #${index + 1}: ${selected.cleanNumber}"
            )
        }
        return selected
    }

    fun setRunning(running: Boolean, message: String? = null) {
        _state.update {
            it.copy(
                isRunning = running,
                statusMessage = message ?: if (running) "Berjalan..." else "Dijeda"
            )
        }
    }

    fun updateStatusMessage(message: String) {
        _state.update { it.copy(statusMessage = message) }
    }

    /**
     * Mengambil nomor aktif saat ini atau nomor berikutnya secara berurutan ke depan.
     * Hanya dipanggil saat berada di kotak input nomor.
     */
    fun acquireNextSequential(): PhoneItem? {
        val currentState = _state.value
        val currentList = currentState.items
        if (currentList.isEmpty()) return null

        val startIdx = if (currentState.currentIndex in currentList.indices) {
            currentState.currentIndex
        } else {
            0
        }

        val nextIndex = (startIdx until currentList.size).firstOrNull { idx ->
            currentList[idx].status != NumberStatus.VERIFIED
        } ?: return null

        val updatedList = currentList.toMutableList()
        val target = updatedList[nextIndex].copy(status = NumberStatus.PROCESSING)
        updatedList[nextIndex] = target

        _state.update {
            it.copy(
                items = updatedList,
                currentIndex = nextIndex,
                statusMessage = "Ketik ${target.cleanNumber}..."
            )
        }
        return target
    }

    /**
     * Menandai nomor aktif saat ini lalu menggeser currentIndex ke nomor berikutnya (+1)
     * secara berurutan ke depan. Hanya dipanggil saat berada di kotak input nomor.
     */
    fun markCurrentAs(status: NumberStatus, message: String) {
        val currentState = _state.value
        val currentList = currentState.items
        if (currentList.isEmpty()) return

        val targetIdx = when {
            currentState.currentIndex in currentList.indices -> currentState.currentIndex
            else -> currentList.indexOfFirst { it.status == NumberStatus.PROCESSING || it.status == NumberStatus.PENDING }
        }
        if (targetIdx !in currentList.indices) return

        val updatedList = currentList.toMutableList()
        updatedList[targetIdx] = updatedList[targetIdx].copy(status = status)

        val nextSequentialIdx = ((targetIdx + 1) until updatedList.size).firstOrNull { idx ->
            updatedList[idx].status != NumberStatus.VERIFIED
        }

        val nextIndex = nextSequentialIdx ?: targetIdx

        _state.update {
            it.copy(
                items = updatedList,
                currentIndex = nextIndex,
                statusMessage = message
            )
        }
    }

    fun resetAllToPending() {
        val currentList = _state.value.items
        _state.update { current ->
            current.copy(
                items = current.items.map { it.copy(status = NumberStatus.PENDING) },
                currentIndex = if (currentList.isNotEmpty()) 0 else -1,
                isRunning = false,
                statusMessage = "Antrean di-reset"
            )
        }
    }

    fun getVerifiedNumbersText(): String {
        return _state.value.items
            .filter { it.status == NumberStatus.VERIFIED }
            .joinToString("\n") { it.fullIndonesiaNumber }
    }
}
