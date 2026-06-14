package com.example.ui.components

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.rememberAsyncImagePainter
import com.example.data.database.SMBPathEntity
import com.example.data.database.ZoneEntity
import com.example.data.repository.TelemetryData
import com.example.data.repository.SoapPacketLog
import com.example.domain.fsm.JukeboxState
import com.example.domain.model.Track
import com.example.ui.theme.*
import com.example.ui.viewmodel.JukeboxViewModel
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState

// Sleek Theme Color Constants
private val SleekBg = Color(0xFFF5F5F7)
private val SleekSlate900 = Color(0xFF0F172A)
private val SleekSlate800 = Color(0xFF1E293B)
private val SleekSlate400 = Color(0xFF94A3B8)
private val SleekSlate300 = Color(0xFFCBD5E1)
private val SleekSlate100 = Color(0xFFF1F5F9)
private val SleekBlue600 = Color(0xFF2563EB)
private val SleekBlue500 = Color(0xFF3B82F6)
private val SleekBlue50 = Color(0xFFEFF6FF)
private val SleekBlue100 = Color(0xFFDBEAFE)
private val SleekRed50 = Color(0xFFFEF2F2)
private val SleekRedLED = Color(0xFFEF4444)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JukeboxDashboard(
    viewModel: JukeboxViewModel,
    modifier: Modifier = Modifier
) {
    val fsmState by viewModel.fsmEngine.state.collectAsState()
    val queueList by viewModel.queueList.collectAsState()
    val selectedZone by viewModel.selectedZone.collectAsState()
    val zones by viewModel.zoneListFlow.collectAsState(initial = emptyList())
    val smbPaths by viewModel.smbPathsFlow.collectAsState(initial = emptyList())
    
    val logTail by viewModel.logTail.collectAsState()
    val snapshotJson by viewModel.snapshotJson.collectAsState()
    val soapLogs by viewModel.soapConsoleLogs.collectAsState()
    val upnpStatus by viewModel.upnpStatus.collectAsState()
    val telemetry by viewModel.telemetry.collectAsState()
    
    val connectedUser by viewModel.connectedUser.collectAsState()
    val authError by viewModel.authError.collectAsState()
    val searchProgress by viewModel.searchProgress.collectAsState()
    val failurePct by viewModel.failureInjectionPct.collectAsState()

    val isDiscovering by viewModel.isDiscovering.collectAsState()
    val connectionStatusMessage by viewModel.connectionStatusMessage.collectAsState()

    val youtubeSearchResults by viewModel.youtubeSearchResults.collectAsState()
    val youtubeSearchLoading by viewModel.youtubeSearchLoading.collectAsState()

    var showDiagnostics by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFFF5F5F7)) // macOS/Apple Premium background
    ) {
        // --- CORE APPLICATION CONTAINER ---
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // NAVBAR SECTION
            selectedZone?.let { zone ->
                TopNavBar(
                    selectedZone = zone,
                    zones = zones,
                    onZoneSelected = { viewModel.selectZone(it) },
                    networkStatus = telemetry.networkStatus,
                    currentUser = connectedUser ?: "",
                    onLogout = { viewModel.disconnectUser() },
                    isDiscovering = isDiscovering
                )
            }

            // BODY SECTION
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Main Control Column (Left side / Full screen depending on layout)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // NOW PLAYING SECTION
                    NowPlayingCard(
                        fsmState = fsmState,
                        onPause = { viewModel.pausePlayback() },
                        onResume = { viewModel.resumePlayback() },
                        onSkip = { viewModel.skipPlayback() },
                        onVolumeChange = { viewModel.setVolume(it) }
                    )

                    // INGEST SECTION (Add Tracks)
                    AddTrackCard(
                        onAddYouTube = { query, playNow -> viewModel.addGroundedYouTubeTrack(query, playNow) },
                        onAddSMB = { path, playNow -> viewModel.addSMBTrack(path, playNow) },
                        smbPaths = smbPaths,
                        searchProgress = searchProgress,
                        onRemoveSMBPath = { viewModel.removeSMBPathFromDb(it) },
                        onSearchYouTube = { query -> viewModel.searchYouTube(query) },
                        youtubeSearchResults = youtubeSearchResults,
                        youtubeSearchLoading = youtubeSearchLoading,
                        onAddYouTubeVideo = { video, playNow -> viewModel.addYouTubeVideo(video, playNow) },
                        onClearYouTubeSearch = { viewModel.clearYouTubeSearchResults() }
                    )

                    // Diagnostic Toggle Switch
                    Button(
                        onClick = { showDiagnostics = !showDiagnostics },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (showDiagnostics) SleekSlate900 else Color.White,
                            contentColor = if (showDiagnostics) Color.White else SleekSlate900
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .shadow(elevation = 1.dp, shape = RoundedCornerShape(12.dp))
                            .border(1.dp, SleekSlate100, RoundedCornerShape(12.dp)),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp)
                    ) {
                        Icon(
                            imageVector = if (showDiagnostics) Icons.Default.Close else Icons.Default.SettingsInputComponent,
                            contentDescription = "Diagnostics",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (showDiagnostics) "Ocultar Consola de Ingeniería" else "Mostrar Consola de Ingeniería",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    }

                    if (showDiagnostics) {
                        SonosDeveloperConsole(
                            upnpStatus = upnpStatus,
                            telemetry = telemetry,
                            soapLogs = soapLogs,
                            logTail = logTail,
                            stateJson = snapshotJson,
                            failurePct = failurePct,
                            onFailurePctChange = { viewModel.setFailureInjection(it) },
                            onManualDiscovery = { viewModel.triggerUpnpManualDiscovery() }
                        )
                    }
                }

                // Dynamic Queuing Sidebar (Right column - always visible in landscape or large viewports)
                Card(
                    modifier = Modifier
                        .weight(0.9f)
                        .fillMaxHeight()
                        .shadow(elevation = 6.dp, shape = RoundedCornerShape(24.dp), ambientColor = Color(0x06000000), spotColor = Color(0x06000000))
                        .border(1.dp, SleekSlate100, RoundedCornerShape(24.dp)),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    shape = RoundedCornerShape(24.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Cola de Reproducción",
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            color = SleekSlate900,
                            letterSpacing = (-0.25).sp
                        )
                        Text(
                            text = "Circular Ring Buffer local (${queueList.size}/25 slots)",
                            fontSize = 12.sp,
                            color = SleekSlate400,
                            fontWeight = FontWeight.Medium
                        )

                        HorizontalDivider(color = SleekSlate100)

                        if (queueList.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(
                                        imageVector = Icons.Default.QueueMusic,
                                        contentDescription = null,
                                        tint = SleekSlate300,
                                        modifier = Modifier.size(48.dp)
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text(
                                        text = "La cola está vacía",
                                        fontWeight = FontWeight.Bold,
                                        color = SleekSlate800,
                                        fontSize = 14.sp
                                    )
                                    Text(
                                        text = "Busca en SMB o añade de YouTube",
                                        fontSize = 12.sp,
                                        color = SleekSlate400,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                itemsIndexed(queueList) { index, track ->
                                    QueueItemRow(
                                        index = index + 1,
                                        track = track,
                                        onPlayNow = { viewModel.playFromQueue(index) },
                                        onRemove = { viewModel.removeFromQueue(index) }
                                    )
                                }
                            }
                        }

                        Button(
                            onClick = { viewModel.clearPlayback() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SleekRed50,
                                contentColor = SleekRedLED
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.DeleteSweep, contentDescription = "Clear Queue")
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Limpiar Todo", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        // --- AUTH OVERLAY BACKDROP ---
        if (connectedUser == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xE0F5F5F7)) // Semi-translucent white backdrop
                    .clickable(enabled = false) {}, // Intercept clicks
                contentAlignment = Alignment.Center
            ) {
                Card(
                    modifier = Modifier
                        .width(360.dp)
                        .padding(24.dp)
                        .shadow(elevation = 24.dp, shape = RoundedCornerShape(32.dp), ambientColor = Color(0x10000000), spotColor = Color(0x10000000))
                        .border(1.dp, Color.White, RoundedCornerShape(32.dp)),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    shape = RoundedCornerShape(32.dp)
                ) {
                    var usernameInput by remember { mutableStateOf("") }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        // High-fidelity setup icon
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .background(SleekSlate100, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.MusicNote,
                                contentDescription = "Logo",
                                tint = SleekBlue600,
                                modifier = Modifier.size(32.dp)
                            )
                        }

                        Text(
                            text = "Office Jukebox",
                            fontWeight = FontWeight.Bold,
                            fontSize = 24.sp,
                            color = SleekSlate900,
                            letterSpacing = (-0.5).sp
                        )
                        Text(
                            text = "Conéctate al controlador Sonos One SL para orquestar los flujos de audio del equipo.",
                            fontSize = 12.sp,
                            color = SleekSlate400,
                            textAlign = TextAlign.Center,
                            lineHeight = 16.sp
                        )

                        OutlinedTextField(
                            value = usernameInput,
                            onValueChange = { usernameInput = it },
                            label = { Text("Nombre de Usuario (ej: Jesús)") },
                            singleLine = true,
                            isError = authError != null,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = SleekBlue600,
                                focusedLabelColor = SleekBlue600,
                                unfocusedBorderColor = SleekSlate100,
                                focusedContainerColor = SleekSlate100,
                                unfocusedContainerColor = SleekSlate100,
                                errorBorderColor = SleekRedLED
                            ),
                            shape = RoundedCornerShape(12.dp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("username_input")
                        )

                        authError?.let { err ->
                            Text(
                                text = err,
                                color = SleekRedLED,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        Button(
                            onClick = { viewModel.connectUser(usernameInput) },
                            colors = ButtonDefaults.buttonColors(containerColor = SleekBlue600),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("connect_button")
                        ) {
                            Text("Conectar Controlador", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // --- CONNECTION OVERLAY ---
        connectionStatusMessage?.let { msg ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xD90F172A)) // Semi-translucent Slate-900 backdrop
                    .clickable(enabled = false) {}, // Intercept clicks
                contentAlignment = Alignment.Center
            ) {
                Card(
                    modifier = Modifier
                        .width(320.dp)
                        .padding(16.dp)
                        .shadow(elevation = 24.dp, shape = RoundedCornerShape(24.dp), ambientColor = Color(0x20000000), spotColor = Color(0x20000000))
                        .border(1.dp, Color(0x10FFFFFF), RoundedCornerShape(24.dp)),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    shape = RoundedCornerShape(24.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        CircularProgressIndicator(
                            color = SleekBlue600,
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            text = "Estableciendo Conexión",
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            color = SleekSlate900,
                            letterSpacing = (-0.25).sp
                        )
                        Text(
                            text = msg,
                            fontSize = 13.sp,
                            color = SleekSlate400,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TopNavBar(
    selectedZone: ZoneEntity,
    zones: List<ZoneEntity>,
    onZoneSelected: (ZoneEntity) -> Unit,
    networkStatus: String,
    currentUser: String,
    onLogout: () -> Unit,
    isDiscovering: Boolean = false
) {
    var dropdownExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Left Side: Rounded Zone Selector Pill & Scanner indicator
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box {
                Row(
                    modifier = Modifier
                        .shadow(elevation = 2.dp, shape = RoundedCornerShape(24.dp), ambientColor = Color(0x05000000), spotColor = Color(0x05000000))
                        .background(Color.White, RoundedCornerShape(24.dp))
                        .border(1.dp, SleekSlate100, RoundedCornerShape(24.dp))
                        .clickable { dropdownExpanded = true }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Connection glowing LED indicator
                    val isOnline = networkStatus == "CLOSED" || networkStatus == "HALF_OPEN"
                    val ledColor = if (isDiscovering) Color(0xFFF59E0B) else if (isOnline) GreenLed else SleekRedLED
                    
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .shadow(
                                elevation = if (isOnline || isDiscovering) 4.dp else 0.dp,
                                shape = CircleShape,
                                ambientColor = ledColor,
                                spotColor = ledColor,
                                clip = false
                            )
                            .background(ledColor, CircleShape)
                            .border(1.dp, Color.White, CircleShape)
                    )

                    Text(
                        text = selectedZone.name.uppercase(),
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = SleekSlate800,
                        letterSpacing = 0.5.sp
                    )
                    
                    Icon(
                        imageVector = Icons.Default.ArrowDropDown,
                        contentDescription = "Dropdown indicator",
                        tint = SleekSlate400,
                        modifier = Modifier.size(16.dp)
                    )
                }

                DropdownMenu(
                    expanded = dropdownExpanded,
                    onDismissRequest = { dropdownExpanded = false },
                    modifier = Modifier.background(Color.White)
                ) {
                    zones.forEach { zone ->
                        DropdownMenuItem(
                            text = { Text(zone.name, fontWeight = if (zone.id == selectedZone.id) FontWeight.Bold else FontWeight.Normal, color = SleekSlate900) },
                            onClick = {
                                onZoneSelected(zone)
                                dropdownExpanded = false
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.SpeakerGroup,
                                    contentDescription = null,
                                    tint = if (zone.id == selectedZone.id) SleekBlue600 else SleekSlate400
                                )
                            }
                        )
                    }
                }
            }

            if (isDiscovering) {
                Box(
                    modifier = Modifier
                        .background(SleekBlue50, RoundedCornerShape(12.dp))
                        .border(1.dp, SleekBlue100, RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(12.dp),
                            strokeWidth = 1.5.dp,
                            color = SleekBlue600
                        )
                        Text(
                            text = "SSDP SCANNING LAN",
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold,
                            color = SleekBlue600,
                            letterSpacing = 0.5.sp
                        )
                    }
                }
            }
        }

        // Right Side: Device Capsule & Profile Badge
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val deviceModelText = remember(selectedZone.name) {
                val nameUpper = selectedZone.name.uppercase()
                when {
                    nameUpper.contains("BEAM") -> "SONOS BEAM"
                    nameUpper.contains("FIVE") -> "SONOS FIVE"
                    nameUpper.contains("MOVE") -> "SONOS MOVE"
                    nameUpper.contains("ERA 300") -> "SONOS ERA 300"
                    nameUpper.contains("ONE SL") -> "SONOS ONE SL"
                    else -> "SONOS SPEAKER"
                }
            }

            Text(
                text = deviceModelText,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = SleekSlate400,
                letterSpacing = 1.2.sp,
                fontFamily = FontFamily.Monospace
            )

            // Profile initials avatar trigger
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .shadow(elevation = 1.dp, shape = CircleShape)
                    .background(Color.White, CircleShape)
                    .border(2.dp, Color.White, CircleShape)
                    .clickable { onLogout() },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(SleekSlate100, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = currentUser.take(2).uppercase(),
                        fontWeight = FontWeight.Bold,
                        color = SleekBlue600,
                        fontSize = 12.sp,
                        letterSpacing = (-0.25).sp
                    )
                }
            }
        }
    }
}

@Composable
fun NowPlayingCard(
    fsmState: JukeboxState,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onSkip: () -> Unit,
    onVolumeChange: (Int) -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(elevation = 12.dp, shape = RoundedCornerShape(24.dp), ambientColor = Color(0x06000000), spotColor = Color(0x06000000))
            .border(1.dp, Color.White, RoundedCornerShape(24.dp)),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Track metadata lookup
            val track = when (fsmState) {
                is JukeboxState.StatePlaying -> fsmState.track
                is JukeboxState.StatePaused -> fsmState.track
                is JukeboxState.StateTransitioning -> fsmState.currentTrack
                else -> null
            }

            val isPlaying = fsmState is JukeboxState.StatePlaying
            val isPaused = fsmState is JukeboxState.StatePaused
            val isTransitioning = fsmState is JukeboxState.StateTransitioning

            // Header state title
            val stateTitle = when (fsmState) {
                is JukeboxState.StatePlaying -> "Reproduciendo"
                is JukeboxState.StatePaused -> "En Pausa"
                is JukeboxState.StateTransitioning -> "Preparando Transmisión..."
                else -> "Espera"
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stateTitle.uppercase(),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isPlaying) SleekBlue600 else SleekSlate400,
                    letterSpacing = 1.sp
                )

                // Sub-indicator state badge
                Box(
                    modifier = Modifier
                        .background(if (isPlaying) SleekBlue50 else SleekSlate100, RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = if (track?.isSMB == true) "SMB LOCAL" else "YOUTUBE",
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isPlaying) SleekBlue600 else SleekSlate400
                    )
                }
            }

            // Big Artwork Container with Micro EQ overlay
            Box(
                modifier = Modifier
                    .size(220.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(SleekSlate100),
                contentAlignment = Alignment.Center
            ) {
                if (track?.thumbnailUrl != null) {
                    Image(
                        painter = rememberAsyncImagePainter(track.thumbnailUrl),
                        contentDescription = "Track Artwork",
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(24.dp))
                    )
                } else {
                    // Modern Minimalist high-fidelity vector placeholder
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = if (track?.isSMB == true) Icons.Default.FolderOpen else Icons.Default.MusicNote,
                            contentDescription = null,
                            tint = SleekSlate300,
                            modifier = Modifier.size(54.dp)
                        )
                        if (isTransitioning) {
                            Spacer(modifier = Modifier.height(8.dp))
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = SleekBlue600
                            )
                        }
                    }
                }

                // Micro EQ dynamic overlay in bottom right corner
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(12.dp)
                        .background(Color.White.copy(alpha = 0.85f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    BouncingEqualizer(isPlaying = isPlaying, modifier = Modifier.height(14.dp))
                }
            }

            // Track metadata labelings
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = track?.title ?: "Jukebox Desocupado",
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = SleekSlate900,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    letterSpacing = (-0.25).sp
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (track != null) "Agregado por ${track.addedBy}" else "Registra un stream en el formulario de abajo",
                    fontSize = 12.sp,
                    color = SleekSlate400,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center
                )
            }

            // Continuous Progress Bar showing Tabular-spaced times
            val progressSeconds = when (fsmState) {
                is JukeboxState.StatePlaying -> fsmState.progressSeconds
                is JukeboxState.StatePaused -> fsmState.progressSeconds
                else -> 0
            }
            val totalSeconds = track?.durationSeconds ?: 220
            val fraction = progressSeconds.toFloat() / totalSeconds.toFloat()

            Column(modifier = Modifier.fillMaxWidth()) {
                LinearProgressIndicator(
                    progress = { fraction },
                    color = SleekBlue600,
                    trackColor = SleekSlate100,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                )

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = formatTime(progressSeconds),
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = SleekSlate400
                    )
                    Text(
                        text = formatTime(totalSeconds),
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = SleekSlate400
                    )
                }
            }

            // Tactile controls (Premium single-center play toggle button design)
            val showPlayButton = isPaused || (!isPlaying && !isPaused)
            val centerAction = if (showPlayButton) onResume else onPause
            val centerIcon = if (showPlayButton) Icons.Default.PlayArrow else Icons.Default.Pause
            val controlsEnabled = isPlaying || isPaused

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Secondary Left Button: Skip Previous (Reset/Filler)
                IconButton(
                    onClick = { /* Rewind action - decorative */ },
                    enabled = controlsEnabled,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Default.SkipPrevious,
                        contentDescription = "Previous",
                        tint = if (controlsEnabled) SleekSlate400 else SleekSlate300,
                        modifier = Modifier.size(24.dp)
                    )
                }

                Spacer(modifier = Modifier.width(28.dp))

                // Center Button: Big Blue Circular Media control
                IconButton(
                    onClick = centerAction,
                    enabled = controlsEnabled,
                    modifier = Modifier
                        .size(64.dp)
                        .shadow(
                            elevation = if (controlsEnabled) 10.dp else 0.dp,
                            shape = CircleShape,
                            ambientColor = SleekBlue500,
                            spotColor = SleekBlue500
                        )
                        .background(
                            if (controlsEnabled) SleekBlue600 else SleekSlate100,
                            CircleShape
                        )
                ) {
                    Icon(
                        imageVector = centerIcon,
                        contentDescription = if (showPlayButton) "Play" else "Pause",
                        tint = if (controlsEnabled) Color.White else SleekSlate400,
                        modifier = Modifier.size(28.dp)
                    )
                }

                Spacer(modifier = Modifier.width(28.dp))

                // Secondary Right Button: Skip Next
                IconButton(
                    onClick = onSkip,
                    enabled = controlsEnabled,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Default.SkipNext,
                        contentDescription = "Skip",
                        tint = if (controlsEnabled) SleekSlate400 else SleekSlate300,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            // Master volume slider with live numerical feedback values
            val volume = when (fsmState) {
                is JukeboxState.StatePlaying -> fsmState.volume
                is JukeboxState.StatePaused -> fsmState.volume
                else -> 50
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.VolumeUp,
                    contentDescription = null,
                    tint = SleekSlate400,
                    modifier = Modifier.size(20.dp)
                )

                Slider(
                    value = volume.toFloat(),
                    onValueChange = { onVolumeChange(it.toInt()) },
                    valueRange = 0f..100f,
                    colors = SliderDefaults.colors(
                        activeTrackColor = SleekSlate400,
                        inactiveTrackColor = SleekSlate100,
                        thumbColor = Color.White
                    ),
                    modifier = Modifier.weight(1f)
                )

                Text(
                    text = "$volume%",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    color = SleekSlate800,
                    modifier = Modifier.width(36.dp),
                    textAlign = TextAlign.End
                )
            }
        }
    }
}

@Composable
fun AddTrackCard(
    onAddYouTube: (String, Boolean) -> Unit,
    onAddSMB: (String, Boolean) -> Unit,
    smbPaths: List<SMBPathEntity>,
    searchProgress: Boolean,
    onRemoveSMBPath: (String) -> Unit,
    onSearchYouTube: (String) -> Unit,
    youtubeSearchResults: List<com.example.data.repository.YouTubeVideoInfo>,
    youtubeSearchLoading: Boolean,
    onAddYouTubeVideo: (com.example.data.repository.YouTubeVideoInfo, Boolean) -> Unit,
    onClearYouTubeSearch: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(elevation = 1.dp, shape = RoundedCornerShape(16.dp))
            .border(1.dp, SleekSlate100, RoundedCornerShape(16.dp)),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(16.dp)
    ) {
        var inputUrl by remember { mutableStateOf("") }
        var isSMBMode by remember { mutableStateOf(false) }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Añadir Pista de Audio",
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = SleekSlate900,
                    letterSpacing = (-0.25).sp
                )

                // Source tab selectors
                Row(
                    modifier = Modifier
                        .background(SleekSlate100, RoundedCornerShape(8.dp))
                        .padding(2.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (!isSMBMode) Color.White else Color.Transparent)
                            .clickable { isSMBMode = false }
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "YouTube",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (!isSMBMode) SleekSlate900 else SleekSlate400
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (isSMBMode) Color.White else Color.Transparent)
                            .clickable { isSMBMode = true }
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "SMB Local",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isSMBMode) SleekSlate900 else SleekSlate400
                        )
                    }
                }
            }

            // Input field and optional Search Button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = inputUrl,
                    onValueChange = { inputUrl = it },
                    label = {
                        Text(
                            text = if (isSMBMode) "SMB Path" else "YouTube URL o Palabra Clave",
                            fontSize = 12.sp
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = if (isSMBMode) Icons.Default.Lan else Icons.Outlined.Search,
                            contentDescription = null,
                            tint = SleekSlate400,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    singleLine = true,
                    placeholder = {
                        Text(
                            text = if (isSMBMode) "smb://192.168.1.10/audio.wav" else "ej: Plastic Love Mariya Takeuchi",
                            fontSize = 13.sp
                        )
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = SleekBlue600,
                        unfocusedBorderColor = SleekSlate100,
                        focusedContainerColor = SleekSlate100,
                        unfocusedContainerColor = SleekSlate100,
                        focusedLabelColor = SleekBlue600,
                        unfocusedLabelColor = SleekSlate400
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        if (!isSMBMode && inputUrl.trim().isNotEmpty()) {
                            onSearchYouTube(inputUrl)
                        }
                    })
                )

                if (!isSMBMode) {
                    IconButton(
                        onClick = {
                            if (inputUrl.trim().isNotEmpty()) {
                                onSearchYouTube(inputUrl)
                            }
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .background(SleekBlue50, RoundedCornerShape(12.dp))
                            .border(1.dp, SleekBlue100, RoundedCornerShape(12.dp))
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = "Buscar en YouTube",
                            tint = SleekBlue600,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // --- YOUTUBE SEARCH RESULTS EXPANDABLE LIST ---
            if (!isSMBMode && (youtubeSearchLoading || youtubeSearchResults.isNotEmpty())) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize()
                        .border(1.dp, SleekSlate100, RoundedCornerShape(12.dp)),
                    colors = CardDefaults.cardColors(containerColor = SleekSlate100),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "RESULTADOS DE BÚSQUEDA YOUTUBE",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = SleekSlate400,
                                letterSpacing = 0.5.sp
                            )
                            IconButton(
                                onClick = { onClearYouTubeSearch() },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Limpiar resultados",
                                    tint = SleekSlate400,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        if (youtubeSearchLoading) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CircularProgressIndicator(
                                        color = SleekBlue600,
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp
                                    )
                                    Text(
                                        text = "Buscando en YouTube...",
                                        fontSize = 12.sp,
                                        color = SleekSlate800,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        } else {
                            youtubeSearchResults.forEach { video ->
                                YouTubeSearchResultRow(
                                    video = video,
                                    onEnqueue = {
                                        onAddYouTubeVideo(video, false)
                                    },
                                    onPlayNow = {
                                        onAddYouTubeVideo(video, true)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Quick Submit Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Button 1: Enqueue (Slate 900 Background, White Text)
                Button(
                    onClick = {
                        if (inputUrl.trim().isNotEmpty()) {
                            if (isSMBMode) {
                                onAddSMB(inputUrl, false)
                            } else {
                                onAddYouTube(inputUrl, false)
                            }
                            inputUrl = ""
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SleekSlate900, contentColor = Color.White),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.Queue, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Encolar", fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 0.5.sp)
                }

                // Button 2: Play Now (Blue 50 Background, Blue 600 Text, Blue 100 Border)
                OutlinedButton(
                    onClick = {
                        if (inputUrl.trim().isNotEmpty()) {
                            if (isSMBMode) {
                                onAddSMB(inputUrl, true)
                            } else {
                                onAddYouTube(inputUrl, true)
                            }
                            inputUrl = ""
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp),
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = SleekBlue50, contentColor = SleekBlue600),
                    border = BorderStroke(1.dp, SleekBlue100),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    if (searchProgress) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = SleekBlue600)
                    } else {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Sonar Ahora", fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 0.5.sp)
                }
            }

            // SMB Path historical cache listing
            if (isSMBMode && smbPaths.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text("Historial de Paths SMB (Sanitizados):", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = SleekSlate400)
                
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SleekSlate100, RoundedCornerShape(12.dp))
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    smbPaths.take(4).forEach { pathItem ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { inputUrl = pathItem.path },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.History, contentDescription = null, tint = SleekSlate400, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = pathItem.path,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = SleekSlate800,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { onRemoveSMBPath(pathItem.path) },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete", tint = SleekRedLED.copy(alpha = 0.7f), modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun YouTubeSearchResultRow(
    video: com.example.data.repository.YouTubeVideoInfo,
    onEnqueue: () -> Unit,
    onPlayNow: () -> Unit
) {
    val durationText = remember(video.durationSeconds) {
        val mins = video.durationSeconds / 60
        val secs = video.durationSeconds % 60
        "$mins:${if (secs < 10) "0" else ""}$secs"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.White, RoundedCornerShape(12.dp))
            .border(1.dp, SleekSlate100, RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Thumbnail Image with Clip and Border
        Box(
            modifier = Modifier
                .size(width = 72.dp, height = 48.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(SleekSlate100),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = rememberAsyncImagePainter(video.thumbnailUrl),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = androidx.compose.ui.layout.ContentScale.Crop
            )
            // Duration Badge on Thumbnail bottom-right corner
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
                    .background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            ) {
                Text(
                    text = durationText,
                    color = Color.White,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // Title and Author
        Column(
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = video.title,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                color = SleekSlate900,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = video.author,
                fontSize = 10.sp,
                color = SleekSlate400,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Action Buttons Row (micro icons)
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Minimalist enqueuer mini button
            IconButton(
                onClick = onEnqueue,
                modifier = Modifier
                    .size(32.dp)
                    .background(SleekSlate100, CircleShape)
                    .border(1.dp, SleekSlate100, CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Default.Queue,
                    contentDescription = "Encolar",
                    tint = SleekSlate800,
                    modifier = Modifier.size(14.dp)
                )
            }

            // Minimalist play now mini button
            IconButton(
                onClick = onPlayNow,
                modifier = Modifier
                    .size(32.dp)
                    .background(SleekBlue50, CircleShape)
                    .border(1.dp, SleekBlue100, CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "Sonar Ahora",
                    tint = SleekBlue600,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
fun QueueItemRow(
    index: Int,
    track: Track,
    onPlayNow: () -> Unit,
    onRemove: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(elevation = 1.dp, shape = RoundedCornerShape(12.dp))
            .border(1.dp, SleekSlate100, RoundedCornerShape(12.dp)),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Absolute index
                Text(
                    text = "#$index",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = SleekSlate400,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.width(24.dp)
                )

                // Artwork thumbnail
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(SleekSlate100),
                    contentAlignment = Alignment.Center
                ) {
                    if (track.thumbnailUrl != null) {
                        Image(
                            painter = rememberAsyncImagePainter(track.thumbnailUrl),
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = if (track.isSMB) Icons.Default.FolderOpen else Icons.Default.MusicNote,
                            contentDescription = null,
                            tint = SleekSlate400,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(10.dp))

                // Detail labels
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = SleekSlate900,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Por: " + track.addedBy,
                        fontSize = 10.sp,
                        color = SleekSlate400,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1
                    )
                }

                // Track duration tag
                Text(
                    text = formatTime(track.durationSeconds),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = SleekSlate400,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
            }

            // Play now and remove command items
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                IconButton(
                    onClick = onPlayNow,
                    modifier = Modifier
                        .size(32.dp)
                        .background(SleekBlue50, CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "Reproducir Ahora",
                        tint = SleekBlue600,
                        modifier = Modifier.size(16.dp)
                    )
                }

                IconButton(
                    onClick = onRemove,
                    modifier = Modifier
                        .size(32.dp)
                        .background(SleekSlate100, CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Eliminar de cola",
                        tint = SleekRedLED.copy(alpha = 0.8f),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun SonosDeveloperConsole(
    upnpStatus: String,
    telemetry: TelemetryData,
    soapLogs: List<SoapPacketLog>,
    logTail: List<String>,
    stateJson: String,
    failurePct: Double,
    onFailurePctChange: (Double) -> Unit,
    onManualDiscovery: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(elevation = 12.dp, shape = RoundedCornerShape(20.dp), ambientColor = Color(0x20000000), spotColor = Color(0x20000000)),
        colors = CardDefaults.cardColors(containerColor = SleekSlate900),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Consola de Ingeniería Hardcore",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = Color.White,
                    letterSpacing = (-0.25).sp
                )

                // Network telemetry metrics (Circuit Breaker Status Badge)
                Box(
                    modifier = Modifier
                        .background(
                            if (telemetry.networkStatus == "CLOSED") GreenLed else SleekRedLED,
                            RoundedCornerShape(6.dp)
                        )
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "CB: " + telemetry.networkStatus,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 0.25.sp
                    )
                }
            }

            // Fault Injection slide control
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Simulación Inyección de Fallos", fontSize = 11.sp, color = SleekSlate300)
                    Text(
                        text = "${failurePct.toInt()}% Pérdida",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (failurePct > 30) SleekRedLED else GreenLed,
                        fontFamily = FontFamily.Monospace
                    )
                }
                Slider(
                    value = failurePct.toFloat(),
                    onValueChange = { onFailurePctChange(it.toDouble()) },
                    valueRange = 0f..100f,
                    colors = SliderDefaults.colors(
                        activeTrackColor = SleekRedLED,
                        inactiveTrackColor = Color(0x33FFFFFF),
                        thumbColor = SleekRedLED
                    )
                )
            }

            // UPnP SSDP Area
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0x0FFFFFFF), RoundedCornerShape(10.dp))
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("UPnP Discovery (SSDP URN)", fontSize = 9.sp, color = SleekSlate400, fontWeight = FontWeight.Bold)
                    Text(
                        text = upnpStatus,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontFamily = FontFamily.Monospace
                    )
                }
                Button(
                    onClick = onManualDiscovery,
                    colors = ButtonDefaults.buttonColors(containerColor = SleekBlue600),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.height(30.dp)
                ) {
                    Text("SSDP SEARCH", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }

            // Real-time telemetry signals
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TelemetryCell(title = "Ping Latency", value = "${telemetry.pingMs} ms", modifier = Modifier.weight(1f))
                TelemetryCell(title = "Strength", value = "${telemetry.signalStrengthDbm} dBm", modifier = Modifier.weight(1f))
                TelemetryCell(title = "Packet Loss", value = "${telemetry.packetLossPct.toInt()}%", modifier = Modifier.weight(1f))
            }

            // State Transaction Logging tabs (state.log vs state.json state snapshots)
            var consoleSubTab by remember { mutableStateOf(0) }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { consoleSubTab = 0 },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (consoleSubTab == 0) Color.White else Color(0x18FFFFFF),
                        contentColor = if (consoleSubTab == 0) SleekSlate900 else Color.White
                    ),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
                ) {
                    Text("state.log (Deltas)", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = { consoleSubTab = 1 },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (consoleSubTab == 1) Color.White else Color(0x18FFFFFF),
                        contentColor = if (consoleSubTab == 1) SleekSlate900 else Color.White
                    ),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
                ) {
                    Text("state.json (Snapshot)", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = { consoleSubTab = 2 },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (consoleSubTab == 2) Color.White else Color(0x18FFFFFF),
                        contentColor = if (consoleSubTab == 2) SleekSlate900 else Color.White
                    ),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
                ) {
                    Text("SOAP Envelopes", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(130.dp)
                    .background(Color(0xFF070C15), RoundedCornerShape(10.dp))
                    .padding(8.dp)
            ) {
                if (consoleSubTab == 0) {
                    // Differential transactional files tail logs
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(logTail.size) { idx ->
                            Text(
                                text = logTail[idx],
                                color = Color(0xFF10B981),
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                } else if (consoleSubTab == 1) {
                    // JSON state snapshot
                    Box(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        Text(
                            text = stateJson,
                            color = Color(0xFF00D2FF),
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                } else {
                    // Display actual SOAP Action XML Logs
                    if (soapLogs.isEmpty()) {
                        Text(
                            text = "Realiza acciones para capturar sobres XML SOAP en tiempo real...",
                            color = SleekSlate400,
                            fontSize = 11.sp
                        )
                    } else {
                        Box(modifier = Modifier.verticalScroll(rememberScrollState())) {
                            val activeSoap = soapLogs.first()
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                    Text("ACTION: " + activeSoap.action, color = Color.Yellow, fontSize = 10.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                                    Text(if (activeSoap.isSuccess) "SOAP OK" else "SOAP FAULT", color = if (activeSoap.isSuccess) GreenLed else SleekRedLED, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                                Text("REQUEST ENVELOPE XML:", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                Text(activeSoap.payloadXml, color = Color(0xFFA6E22E), fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                                Text("RESPONSE STREAM XML:", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                Text(activeSoap.responseXml, color = Color(0xFF66D9EF), fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TelemetryCell(title: String, value: String, modifier: Modifier) {
    Box(
        modifier = modifier
            .background(Color(0x0EFFFFFF), RoundedCornerShape(10.dp))
            .border(1.dp, Color(0x15FFFFFF), RoundedCornerShape(10.dp))
            .padding(10.dp)
    ) {
        Column {
            Text(title, fontSize = 9.sp, color = SleekSlate400, fontWeight = FontWeight.Medium)
            Spacer(modifier = Modifier.height(2.dp))
            Text(value, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White, fontFamily = FontFamily.Monospace)
        }
    }
}

@Composable
fun BouncingEqualizer(isPlaying: Boolean, modifier: Modifier = Modifier) {
    val infiniteTransition = rememberInfiniteTransition(label = "eq_trans")
    
    val height1 by if (isPlaying) {
        infiniteTransition.animateFloat(
            initialValue = 0.2f,
            targetValue = 0.9f,
            animationSpec = infiniteRepeatable(
                animation = tween(400, delayMillis = 50, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "h1"
        )
    } else {
        remember { mutableStateOf(0.15f) }
    }
    
    val height2 by if (isPlaying) {
        infiniteTransition.animateFloat(
            initialValue = 0.3f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(550, delayMillis = 0, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "h2"
        )
    } else {
        remember { mutableStateOf(0.15f) }
    }
    
    val height3 by if (isPlaying) {
        infiniteTransition.animateFloat(
            initialValue = 0.1f,
            targetValue = 0.8f,
            animationSpec = infiniteRepeatable(
                animation = tween(350, delayMillis = 80, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "h3"
        )
    } else {
        remember { mutableStateOf(0.15f) }
    }
    
    val height4 by if (isPlaying) {
        infiniteTransition.animateFloat(
            initialValue = 0.4f,
            targetValue = 0.95f,
            animationSpec = infiniteRepeatable(
                animation = tween(450, delayMillis = 20, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "h4"
        )
    } else {
        remember { mutableStateOf(0.15f) }
    }
    
    val height5 by if (isPlaying) {
        infiniteTransition.animateFloat(
            initialValue = 0.18f,
            targetValue = 0.75f,
            animationSpec = infiniteRepeatable(
                animation = tween(500, delayMillis = 100, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "h5"
        )
    } else {
        remember { mutableStateOf(0.15f) }
    }

    Row(
        modifier = modifier.height(24.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        val heights = listOf(height1, height2, height3, height4, height5)
        heights.forEach { h ->
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .fillMaxHeight(h)
                    .background(AppleBlue, RoundedCornerShape(1.dp))
            )
        }
    }
}

fun formatTime(seconds: Int): String {
    val m = seconds / 60
    val s = seconds % 60
    return String.format("%02d:%02d", m, s)
}
