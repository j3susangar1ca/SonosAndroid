package com.example.data.persistence

import android.content.Context
import android.util.Log
import com.example.domain.model.Track
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileWriter
import java.io.IOException

class JukeboxTransactionLogger(private val context: Context) {
    private val logFileName = "state.log"
    private val snapshotFileName = "state.json"
    
    // Internal counters representing operations
    private var operationCount = 0

    init {
        // Prepare files if not existing
        verifyFileAssets()
    }

    private fun verifyFileAssets() {
        val logFile = File(context.filesDir, logFileName)
        if (!logFile.exists()) {
            try {
                logFile.createNewFile()
                Log.d("TxLogger", "Created state.log at ${logFile.absolutePath}")
            } catch (e: Exception) {
                Log.e("TxLogger", "Failed to create state.log: ${e.message}")
            }
        }
        val snapshotFile = File(context.filesDir, snapshotFileName)
        if (!snapshotFile.exists()) {
            try {
                snapshotFile.createNewFile()
                saveSnapshot(emptyList(), "Executive Suite")
            } catch (e: Exception) {
                Log.e("TxLogger", "Failed to create state.json: ${e.message}")
            }
        }
    }

    @Synchronized
    fun appendLog(delta: String, currentQueue: List<Track>, currentZone: String) {
        operationCount++
        val timestamp = System.currentTimeMillis()
        val formattedLogLine = "[$timestamp] OP:$operationCount DELTA:$delta\n"
        
        try {
            val logFile = File(context.filesDir, logFileName)
            FileWriter(logFile, true).use { writer ->
                writer.append(formattedLogLine)
            }
            Log.d("TxLogger", "Appended to state.log: $formattedLogLine")
        } catch (e: IOException) {
            Log.e("TxLogger", "Failed to write state.log: ${e.message}")
        }

        // Generate full structural snapshot every 1000 operations, or every 5 operations as a visible diagnostic showcase
        if (operationCount > 0 && (operationCount % 1000 == 0 || operationCount % 5 == 0)) {
            Log.i("TxLogger", "Delta Threshold reached ($operationCount). Generating state.json structural snapshot...")
            saveSnapshot(currentQueue, currentZone)
        }
    }

    private fun saveSnapshot(currentQueue: List<Track>, currentZone: String) {
        try {
            val snapObject = JSONObject().apply {
                put("snapshotVersion", 2)
                put("totalOperations", operationCount)
                put("timestamp", System.currentTimeMillis())
                put("activeZone", currentZone)
                put("queue", JSONArray().apply {
                    currentQueue.forEach { track ->
                        put(JSONObject().apply {
                            put("id", track.id)
                            put("title", track.title)
                            put("addedBy", track.addedBy)
                            put("durationSeconds", track.durationSeconds)
                            put("thumbnail", track.thumbnailUrl ?: "")
                            put("isSMB", track.isSMB)
                            put("sourcePath", track.sourcePath ?: "")
                        })
                    }
                })
            }

            val snapFile = File(context.filesDir, snapshotFileName)
            FileWriter(snapFile, false).use { writer ->
                writer.write(snapObject.toString(2))
            }
            Log.d("TxLogger", "Wrote state.json snapshot successfully ($operationCount items serialized).")
        } catch (e: Exception) {
            Log.e("TxLogger", "Failed to generate state.json snapshot: ${e.message}")
        }
    }

    fun readLogTail(linesCount: Int = 15): List<String> {
        val file = File(context.filesDir, logFileName)
        if (!file.exists()) return emptyList()
        return try {
            file.readLines().takeLast(linesCount)
        } catch (e: Exception) {
            listOf("Error reading state.log: ${e.message}")
        }
    }

    fun getLogFilePath(): String {
        return File(context.filesDir, logFileName).absolutePath
    }

    fun getSnapshotFilePath(): String {
        return File(context.filesDir, snapshotFileName).absolutePath
    }

    fun readSnapshotContent(): String {
        val file = File(context.filesDir, snapshotFileName)
        if (!file.exists()) return "{}"
        return try {
            file.readText()
        } catch (e: Exception) {
            "{\"error\": \"Could not read snap: ${e.message}\"}"
        }
    }

    fun getOperationCount() = operationCount

    // Strict Zero-Trust Input Path Sanitization boundary: completely block relative traverses
    companion object {
        fun sanitizeAndValidatePath(input: String): String {
            val trimmed = input.trim()
            if (trimmed.contains("..") || trimmed.contains("/.") || trimmed.contains("./") || trimmed.contains(".\\") || trimmed.contains("\\.")) {
                throw IllegalArgumentException("PATH_TRAVERSAL_VULNERABILITY: Path references containing '..' or system relative subcomponents are strictly blocked.")
            }
            // Block other potential malicious path components
            if (trimmed.contains(":") && !trimmed.startsWith("smb://", ignoreCase = true) && !trimmed.startsWith("file://", ignoreCase = true)) {
                throw IllegalArgumentException("PATH_TRAVERSAL_VULNERABILITY: Invalid host scheme or path separator detected.")
            }
            return trimmed
        }
    }
}
