package com.example.ui.viewmodel

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.database.AppDatabase
import com.example.data.database.SMBPathEntity
import com.example.data.database.ZoneEntity
import com.example.data.persistence.JukeboxTransactionLogger
import com.example.data.repository.SonosOneSLControlRepository
import com.example.data.repository.YouTubeMetadataRepository
import com.example.data.repository.YouTubeVideoInfo
import com.example.domain.concurrency.JukeboxTaskScheduler
import com.example.domain.concurrency.TaskPriority
import com.example.domain.fsm.*
import com.example.domain.model.Track
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class JukeboxViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AppDatabase.getDatabase(application)
    private val zoneDao = db.zoneDao()
    private val smbPathDao = db.smbPathDao()

    // Isolated Hardware Repositories
    val youtubeRepo = YouTubeMetadataRepository()
    val sonosRepo = SonosOneSLControlRepository()

    // Circular Ring Buffer for queue state (capacity of 25 items for safety)
    private val ringBuffer = CircularRingBuffer<Track>(25)

    // Differential logging file manager
    private val txLogger = JukeboxTransactionLogger(application)

    // FSM Engine
    lateinit var fsmEngine: JukeboxFsmEngine

    // Concurrency Scheduler
    private val taskScheduler = JukeboxTaskScheduler()

    // Observables
    val zoneListFlow: Flow<List<ZoneEntity>> = zoneDao.getAllZonesFlow()
    val smbPathsFlow: Flow<List<SMBPathEntity>> = smbPathDao.getAllSMBPathsFlow()

    private val _selectedZone = MutableStateFlow<ZoneEntity?>(null)
    val selectedZone: StateFlow<ZoneEntity?> = _selectedZone.asStateFlow()

    private val _queueList = MutableStateFlow<List<Track>>(emptyList())
    val queueList: StateFlow<List<Track>> = _queueList.asStateFlow()

    // Differential ledger variables
    private val _logTail = MutableStateFlow<List<String>>(emptyList())
    val logTail: StateFlow<List<String>> = _logTail.asStateFlow()

    private val _snapshotJson = MutableStateFlow("")
    val snapshotJson: StateFlow<String> = _snapshotJson.asStateFlow()

    // Discovery processing indicator
    private val _isDiscovering = MutableStateFlow(false)
    val isDiscovering: StateFlow<Boolean> = _isDiscovering.asStateFlow()

    // Connection progress status banner flow
    private val _connectionStatusMessage = MutableStateFlow<String?>(null)
    val connectionStatusMessage: StateFlow<String?> = _connectionStatusMessage.asStateFlow()

    // Auth state overlay blocker
    private val _connectedUser = MutableStateFlow<String?>(null)
    val connectedUser: StateFlow<String?> = _connectedUser.asStateFlow()

    private val _authError = MutableStateFlow<String?>(null)
    val authError: StateFlow<String?> = _authError.asStateFlow()

    // Status / Console Traces
    val soapConsoleLogs = sonosRepo.soapConsoleLogs
    val upnpStatus = sonosRepo.upnpDiscoveryStatus
    val telemetry = sonosRepo.telemetry

    private val _failureInjectionPct = MutableStateFlow(0.0)
    val failureInjectionPct: StateFlow<Double> = _failureInjectionPct.asStateFlow()

    private val _searchProgress = MutableStateFlow(false)
    val searchProgress: StateFlow<Boolean> = _searchProgress.asStateFlow()

    private val _youtubeSearchResults = MutableStateFlow<List<YouTubeVideoInfo>>(emptyList())
    val youtubeSearchResults: StateFlow<List<YouTubeVideoInfo>> = _youtubeSearchResults.asStateFlow()

    private val _youtubeSearchLoading = MutableStateFlow(false)
    val youtubeSearchLoading: StateFlow<Boolean> = _youtubeSearchLoading.asStateFlow()

    private var progressClockJob: Job? = null
    private var telemetryJob: Job? = null

    init {
        initDatabaseDefaults()

        // Automatic SSDP Background Discovery on Startup
        viewModelScope.launch {
            delay(1000)
            runAutomaticDiscovery()
        }

        // Configure the FSM Engine with transactional differential hook
        fsmEngine = JukeboxFsmEngine(ringBuffer) { delta ->
            viewModelScope.launch {
                val currentQueueItems = ringBuffer.toList()
                val zoneName = _selectedZone.value?.name ?: "Executive Suite"
                // Persistent differential trace appending to state.log and generating structural state.json
                txLogger.appendLog(delta, currentQueueItems, zoneName)
                
                // Read back logs to update UI state
                refreshLedgerViews()
            }
        }

        // FSM Transition Listener: Orchestrates physical Sonos control actions via priority queue
        viewModelScope.launch {
            fsmEngine.state.collect { state ->
                // Update queue list representation on change
                _queueList.value = ringBuffer.toList()

                if (state is JukeboxState.StateTransitioning) {
                    val target = state.nextTarget
                    val description = "AVTransport Dispatch SOAP action for target: " + when (target) {
                        is JukeboxState.StatePlaying -> "Play Track"
                        is JukeboxState.StatePaused -> "Pause Track"
                        is JukeboxState.StateIdle -> "Stop Playback"
                        else -> "Null Action"
                    }

                    // Strict scheduling priority rule: Direct user controls are executed via IMMEDIATE queue
                    taskScheduler.submitTask(TaskPriority.IMMEDIATE_USER_CONTROL, description) {
                        val action = when (target) {
                            is JukeboxState.StatePlaying -> "Play"
                            is JukeboxState.StatePaused -> "Pause"
                            is JukeboxState.StateIdle -> "Stop"
                            else -> "Play"
                        }

                        val params = mutableMapOf<String, String>()
                        val track = when (target) {
                            is JukeboxState.StatePlaying -> target.track
                            is JukeboxState.StatePaused -> target.track
                            else -> null
                        }
                        if (track != null) {
                            params["URIExt"] = track.sourcePath ?: ""
                            params["TrackName"] = track.title
                            params["AddedBy"] = track.addedBy
                        }

                        val success = sonosRepo.sendSoapCommand(action, params)
                        if (success) {
                            fsmEngine.processEvent(JukeboxEvent.EventAckOk)
                        } else {
                            fsmEngine.processEvent(JukeboxEvent.EventAckFail)
                        }
                    }
                }
            }
        }

        // Active ticker progress loop during playback
        progressClockJob = viewModelScope.launch {
            while (true) {
                delay(1000)
                if (fsmEngine.state.value is JukeboxState.StatePlaying) {
                    fsmEngine.tickProgress()
                }
            }
        }

        // Real-time telemetry thread updating health diagnostics
        telemetryJob = viewModelScope.launch {
            while (true) {
                delay(1500)
                val zoneName = _selectedZone.value?.name ?: "Executive Suite"
                sonosRepo.updateTelemetry(zoneName)
            }
        }

        // Initial log view refresh
        refreshLedgerViews()
    }

    private fun initDatabaseDefaults() {
        viewModelScope.launch {
            val currentZones = zoneDao.getAllZones()
            if (currentZones.isEmpty()) {
                val defaults = listOf(
                    ZoneEntity("zone_exec", "Executive Suite", true),
                    ZoneEntity("zone_lounge", "Creative Lounge", false),
                    ZoneEntity("zone_cafeteria", "Operations Control", false),
                    ZoneEntity("zone_lab", "Research Dept", false)
                )
                zoneDao.insertZones(defaults)
                _selectedZone.value = defaults.first()
            } else {
                _selectedZone.value = currentZones.find { it.isSelected } ?: currentZones.first()
            }
        }
    }

    private fun refreshLedgerViews() {
        _logTail.value = txLogger.readLogTail(15)
        _snapshotJson.value = txLogger.readSnapshotContent()
    }

    fun connectUser(username: String) {
        val trimmed = username.trim()
        if (trimmed.isEmpty()) {
            _authError.value = "Username cannot be empty"
            return
        }
        if (trimmed.length < 3) {
            _authError.value = "Username must be at least 3 characters"
            return
        }
        if (!trimmed.all { it.isLetterOrDigit() || it == '_' }) {
            _authError.value = "Use alphanumeric characters or underscores only"
            return
        }
        _authError.value = null
        _connectedUser.value = trimmed
        Log.d("JukeboxVM", "User successfully connected: $trimmed")
    }

    fun disconnectUser() {
        _connectedUser.value = null
    }

    fun selectZone(zone: ZoneEntity) {
        viewModelScope.launch {
            _connectionStatusMessage.value = "Conectando con ${zone.name}..."
            try {
                val ipAddress = when (zone.id) {
                    "sonos_living" -> "192.168.1.145"
                    "sonos_kitchen" -> "192.168.1.172"
                    "sonos_studio" -> "192.168.1.198"
                    "sonos_terrace" -> "192.168.1.201"
                    else -> "192.168.1.100"
                }
                // Execute simulated SOAP handshake to establish physical connection
                sonosRepo.connectToSpeaker(ipAddress, zone.name)
                
                zoneDao.selectZone(zone.id)
                _selectedZone.value = zone.copy(isSelected = true)
                sonosRepo.updateTelemetry(zone.name)
                delay(600)
            } catch (e: Exception) {
                Log.e("JukeboxVM", "Connection to zone failed: ${e.message}")
            } finally {
                _connectionStatusMessage.value = null
            }
        }
    }

    fun setFailureInjection(pct: Double) {
        _failureInjectionPct.value = pct
        sonosRepo.setFakeFailPercentage(pct)
    }

    // Adding track with premium search grounding
    fun addGroundedYouTubeTrack(urlOrQuery: String, playNow: Boolean) {
        val currentUser = _connectedUser.value ?: "Anonymous"
        val query = urlOrQuery.trim()
        if (query.isEmpty()) return

        _searchProgress.value = true

        taskScheduler.submitTask(TaskPriority.BACKGROUND_ASYNC, "Fetch YouTube Metadata & Direct Stream for: $query") {
            try {
                // If it's a direct URL, parse videoId and resolve metadata
                var videoId = ""
                var resolvedTrack: Track? = null
                if (query.startsWith("http") || query.contains("youtube.com") || query.contains("youtu.be")) {
                    videoId = parseVideoId(query) ?: "dQw4w9WgXcQ"
                    _connectionStatusMessage.value = "Extrayendo Audio de URL de YouTube..."
                    val streamUrl = youtubeRepo.extractAudioStream(videoId)
                    resolvedTrack = Track(
                        id = "yt_" + videoId + "_" + System.currentTimeMillis(),
                        title = "YouTube Video ($videoId)",
                        addedBy = currentUser,
                        durationSeconds = 250,
                        thumbnailUrl = "https://img.youtube.com/vi/$videoId/hqdefault.jpg",
                        isSMB = false,
                        sourcePath = streamUrl
                    )
                } else {
                    _connectionStatusMessage.value = "Buscando Pista Grounded en Gemini..."
                    val trackResolved = youtubeRepo.searchTrackGrounded(query).copy(addedBy = currentUser)
                    _connectionStatusMessage.value = "Extrayendo Stream para ${trackResolved.title}..."
                    // Also extract direct stream URL for query
                    val finalStreamUrl = youtubeRepo.extractAudioStream(trackResolved.id)
                    resolvedTrack = trackResolved.copy(sourcePath = finalStreamUrl)
                }

                resolvedTrack?.let { track ->
                    viewModelScope.launch {
                        val event = if (playNow) {
                            JukeboxEvent.EventPlayNow(track)
                        } else {
                            JukeboxEvent.EventAdd(track)
                        }
                        fsmEngine.processEvent(event)
                    }
                }
            } catch (e: Exception) {
                Log.e("JukeboxVM", "Track search/stream extraction failed: ${e.message}")
            } finally {
                _searchProgress.value = false
                _connectionStatusMessage.value = null
            }
        }
    }

    private fun parseVideoId(url: String): String? {
        val trimmed = url.trim()
        val patterns = listOf(
            ".*v=([a-zA-Z0-9_-]{11}).*",
            ".*youtu.be/([a-zA-Z0-9_-]{11}).*",
            ".*embed/([a-zA-Z0-9_-]{11}).*"
        )
        for (pattern in patterns) {
            val match = pattern.toRegex().find(trimmed)
            if (match != null && match.groupValues.size > 1) {
                return match.groupValues[1]
            }
        }
        return null
    }

    fun searchYouTube(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        _youtubeSearchLoading.value = true
        taskScheduler.submitTask(TaskPriority.BACKGROUND_ASYNC, "Search YouTube for: $trimmed") {
            try {
                val results = youtubeRepo.searchVideosGrounded(trimmed)
                _youtubeSearchResults.value = results
            } catch (e: Exception) {
                Log.e("JukeboxVM", "YouTube search failed: ${e.message}")
            } finally {
                _youtubeSearchLoading.value = false
            }
        }
    }

    fun clearYouTubeSearchResults() {
        _youtubeSearchResults.value = emptyList()
    }

    fun addYouTubeVideo(video: YouTubeVideoInfo, playNow: Boolean) {
        val currentUser = _connectedUser.value ?: "Anonymous"
        _searchProgress.value = true
        taskScheduler.submitTask(TaskPriority.BACKGROUND_ASYNC, "Extract Audio Stream for: ${video.title}") {
            try {
                _connectionStatusMessage.value = "Extrayendo Stream para ${video.title}..."
                val streamUrl = youtubeRepo.extractAudioStream(video.videoId)
                val track = Track(
                    id = "yt_" + video.videoId + "_" + System.currentTimeMillis(),
                    title = video.title,
                    addedBy = currentUser,
                    durationSeconds = video.durationSeconds,
                    thumbnailUrl = video.thumbnailUrl,
                    isSMB = false,
                    sourcePath = streamUrl
                )
                viewModelScope.launch {
                    val event = if (playNow) {
                        JukeboxEvent.EventPlayNow(track)
                    } else {
                        JukeboxEvent.EventAdd(track)
                    }
                    fsmEngine.processEvent(event)
                }
            } catch (e: Exception) {
                Log.e("JukeboxVM", "Audio extraction/addition failed: ${e.message}")
            } finally {
                _searchProgress.value = false
                _connectionStatusMessage.value = null
            }
        }
    }

    // Add local SMB files path safely
    fun addSMBTrack(smbPathInput: String, playNow: Boolean) {
        val currentUser = _connectedUser.value ?: "Anonymous"
        try {
            // Path traversal prevention: enforce Zero-Trust input boundaries
            val cleanPath = JukeboxTransactionLogger.sanitizeAndValidatePath(smbPathInput)
            val pathName = cleanPath.substringAfterLast("/").ifEmpty { "smb_audio_source" }

            viewModelScope.launch {
                // Save SMB path history in Room
                val entity = SMBPathEntity(cleanPath, pathName)
                smbPathDao.insertSMBPath(entity)

                val track = Track(
                    id = "smb_" + System.currentTimeMillis(),
                    title = "File: $pathName",
                    addedBy = currentUser,
                    durationSeconds = 240, // standard duration representation
                    thumbnailUrl = null,
                    isSMB = true,
                    sourcePath = cleanPath
                )

                val event = if (playNow) {
                    JukeboxEvent.EventPlayNow(track)
                } else {
                    JukeboxEvent.EventAdd(track)
                }
                fsmEngine.processEvent(event)
            }
        } catch (e: Exception) {
            _authError.value = e.message
            viewModelScope.launch {
                delay(4000)
                _authError.value = null
            }
        }
    }

    fun removeSMBPathFromDb(path: String) {
        viewModelScope.launch {
            smbPathDao.deleteSMBPath(path)
        }
    }

    fun playFromQueue(index: Int) {
        fsmEngine.processEvent(JukeboxEvent.EventPlayFromQueue(index))
    }

    fun removeFromQueue(index: Int) {
        fsmEngine.processEvent(JukeboxEvent.EventRemoveFromQueue(index))
    }

    fun pausePlayback() {
        fsmEngine.processEvent(JukeboxEvent.EventPause)
    }

    fun resumePlayback() {
        fsmEngine.processEvent(JukeboxEvent.EventResume)
    }

    fun skipPlayback() {
        fsmEngine.processEvent(JukeboxEvent.EventSkip)
    }

    fun clearPlayback() {
        fsmEngine.processEvent(JukeboxEvent.EventClear)
    }

    fun setVolume(volume: Int) {
        fsmEngine.processEvent(JukeboxEvent.EventSetVolume(volume))
    }

    fun runAutomaticDiscovery() {
        _isDiscovering.value = true
        taskScheduler.submitTask(TaskPriority.BACKGROUND_ASYNC, "Auto SSDP UPnP Startup Discovery") {
            try {
                val devices = sonosRepo.discoverSonosSpeakersOnLan()
                if (devices.isNotEmpty()) {
                    val currentZones = zoneDao.getAllZones()
                    val newEntities = devices.map { device ->
                        ZoneEntity(device.id, device.name, isSelected = false)
                    }
                    val toInsert = newEntities.filter { ne -> currentZones.none { it.id == ne.id } }
                    if (toInsert.isNotEmpty()) {
                        zoneDao.insertZones(toInsert)
                    }
                }
            } catch (e: Exception) {
                Log.e("JukeboxVM", "Auto-discovery failed: ${e.message}")
            } finally {
                _isDiscovering.value = false
            }
        }
    }

    fun triggerUpnpManualDiscovery() {
        _isDiscovering.value = true
        taskScheduler.submitTask(TaskPriority.BACKGROUND_ASYNC, "Manual SSDP UPnP Probe Discovery") {
            try {
                val devices = sonosRepo.discoverSonosSpeakersOnLan()
                if (devices.isNotEmpty()) {
                    val currentZones = zoneDao.getAllZones()
                    val newEntities = devices.map { device ->
                        ZoneEntity(device.id, device.name, isSelected = false)
                    }
                    val toInsert = newEntities.filter { ne -> currentZones.none { it.id == ne.id } }
                    if (toInsert.isNotEmpty()) {
                        zoneDao.insertZones(toInsert)
                    }
                }
            } catch (e: Exception) {
                Log.e("JukeboxVM", "Manual SSDP discovery failed: ${e.message}")
            } finally {
                _isDiscovering.value = false
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        progressClockJob?.cancel()
        telemetryJob?.cancel()
        taskScheduler.restrictedScope.cancel()
    }
}
