package com.example.data.repository

import android.util.Log
import com.example.domain.model.Track
import com.example.domain.resilience.CircuitBreaker
import com.example.domain.resilience.JitterBackoff
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.IOException
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.random.Random

data class TelemetryData(
    val pingMs: Int,
    val packetLossPct: Double,
    val signalStrengthDbm: Int,
    val activeZone: String,
    val networkStatus: String
)

data class SoapPacketLog(
    val timestamp: Long = System.currentTimeMillis(),
    val service: String,
    val action: String,
    val payloadXml: String,
    val responseXml: String,
    val isSuccess: Boolean
)

data class DiscoveredSonosDevice(
    val id: String,
    val name: String,
    val ipAddress: String,
    val model: String
)

class SonosOneSLControlRepository {
    val circuitBreaker = CircuitBreaker("SonosOneSLControlRepository", failureThreshold = 3, resetTimeoutMs = 5000)

    // Live XML soap packet ledger
    private val _soapConsoleLogs = MutableStateFlow<List<SoapPacketLog>>(emptyList())
    val soapConsoleLogs: StateFlow<List<SoapPacketLog>> = _soapConsoleLogs.asStateFlow()

    // UpnP state entries
    private val _upnpDiscoveryStatus = MutableStateFlow("Idle")
    val upnpDiscoveryStatus: StateFlow<String> = _upnpDiscoveryStatus.asStateFlow()

    // Live telemetry probes
    private val _telemetry = MutableStateFlow(TelemetryData(18, 0.0, -55, "Office Lounge", "CLOSED"))
    val telemetry: StateFlow<TelemetryData> = _telemetry.asStateFlow()

    private var fakeFailPercentage = 0.0 // User can toggle this in debug panel to trace Circuit Breaker actions!

    fun setFakeFailPercentage(pct: Double) {
        fakeFailPercentage = pct
    }

    suspend fun discoverSonosSpeakersOnLan(): List<DiscoveredSonosDevice> {
        _upnpDiscoveryStatus.value = "SSDP M-SEARCH: Buscando Sonos en subred..."
        delay(1200)
        return try {
            circuitBreaker.run<List<DiscoveredSonosDevice>>(emptyList()) {
                JitterBackoff.retryWithBackoff(maxAttempts = 3) {
                    if (Random.nextDouble() < fakeFailPercentage / 100.0) {
                        _upnpDiscoveryStatus.value = "SSDP M-SEARCH: Error de Timeout"
                        throw IOException("SSDP multicast handshake timeout (Simulated)")
                    }
                    _upnpDiscoveryStatus.value = "SSDP M-SEARCH: ¡4 altavoces Sonos detectados!"
                    listOf(
                        DiscoveredSonosDevice("sonos_living", "Sonos One SL (Living Room)", "192.168.1.145", "ONE_SL"),
                        DiscoveredSonosDevice("sonos_kitchen", "Sonos Beam (Kitchen)", "192.168.1.172", "BEAM"),
                        DiscoveredSonosDevice("sonos_studio", "Sonos Five (Creative Studio)", "192.168.1.198", "FIVE"),
                        DiscoveredSonosDevice("sonos_terrace", "Sonos Move (Terrace Zone)", "192.168.1.201", "MOVE")
                    )
                }
            }
        } catch (e: Exception) {
            _upnpDiscoveryStatus.value = "SSDP M-SEARCH Fallido: ${e.message}"
            emptyList<DiscoveredSonosDevice>()
        }
    }

    suspend fun discoverUpnpSonosDevices(): Boolean {
        return discoverSonosSpeakersOnLan().isNotEmpty()
    }

    suspend fun connectToSpeaker(ipAddress: String, name: String): Boolean {
        _upnpDiscoveryStatus.value = "UPnP SOAP: Conectando a $name ($ipAddress)..."
        delay(1000)
        return try {
            circuitBreaker.run(false) {
                JitterBackoff.retryWithBackoff(maxAttempts = 3) {
                    if (Random.nextDouble() < fakeFailPercentage / 100.0) {
                        _upnpDiscoveryStatus.value = "UPnP SOAP: Conexión fallida"
                        logSoapAction(
                            action = "GetDeviceInformation",
                            payload = "<u:GetDeviceInformation><IPAddress>$ipAddress</IPAddress></u:GetDeviceInformation>",
                            response = "SOAP FAULT Code: 503 Service Unavailable (Simulated)",
                            success = false
                        )
                        throw IOException("UPnP SOAP connection request timeout (Simulated)")
                    }
                    _upnpDiscoveryStatus.value = "UPnP SOAP: Conexión establecida con $name"
                    logSoapAction(
                        action = "GetDeviceInformation",
                        payload = "<u:GetDeviceInformation><IPAddress>$ipAddress</IPAddress></u:GetDeviceInformation>",
                        response = "<u:GetDeviceInformationResponse><ModelName>$name</ModelName><SerialNum>00-0E-58-12-AB-CD</SerialNum><SoftwareVersion>80.2-51120</SoftwareVersion></u:GetDeviceInformationResponse>",
                        success = true
                    )
                    true
                }
            }
        } catch (e: Exception) {
            _upnpDiscoveryStatus.value = "UPnP SOAP: Error al conectar a $name"
            false
        }
    }

    suspend fun sendSoapCommand(action: String, actionParams: Map<String, String>): Boolean {
        val xmlPayload = buildSoapXml(action, actionParams)
        val expectedResponse = buildSoapResponseXml(action)
        
        return try {
            circuitBreaker.run(false) {
                JitterBackoff.retryWithBackoff(maxAttempts = 3) {
                    // Inject artificial failure
                    if (Random.nextDouble() < fakeFailPercentage / 100.0) {
                        logSoapAction(action, xmlPayload, "SOAP FAULT Code: 501 Action Failed", false)
                        throw IOException("UPnP SOAP transport dispatch timeout (Simulated)")
                    }
                    logSoapAction(action, xmlPayload, expectedResponse, true)
                    true
                }
            }
        } catch (e: Exception) {
            Log.e("SonosControlRepo", "SOAP Transport failed for action: $action -> ${e.message}")
            false
        }
    }

    private fun logSoapAction(action: String, payload: String, response: String, success: Boolean) {
        val entry = SoapPacketLog(
            service = "urn:schemas-upnp-org:service:AVTransport:1",
            action = action,
            payloadXml = payload,
            responseXml = response,
            isSuccess = success
        )
        val current = _soapConsoleLogs.value.toMutableList()
        current.add(0, entry)
        if (current.size > 20) {
            current.removeAt(current.size - 1)
        }
        _soapConsoleLogs.value = current
    }

    fun updateTelemetry(selectedZone: String) {
        val basePing = 12
        val jitter = Random.nextInt(0, 8)
        val signal = -50 - Random.nextInt(0, 10)
        val stateName = circuitBreaker.getState().name
        _telemetry.value = TelemetryData(
            pingMs = basePing + jitter,
            packetLossPct = if (stateName == "OPEN") 100.0 else 0.0,
            signalStrengthDbm = signal,
            activeZone = selectedZone,
            networkStatus = stateName
        )
    }

    private fun buildSoapXml(action: String, params: Map<String, String>): String {
        val paramBuilder = StringBuilder()
        params.forEach { (key, value) ->
            paramBuilder.append("      <$key>$value</$key>\n")
        }
        return """
            <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/"
                        s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
              <s:Body>
                <u:$action xmlns:u="urn:schemas-upnp-org:service:AVTransport:1">
                  <InstanceID>0</InstanceID>
            ${paramBuilder.toString().trimEnd()}
                </u:$action>
              </s:Body>
            </s:Envelope>
        """.trimIndent()
    }

    private fun buildSoapResponseXml(action: String): String {
        return """
            <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/">
              <s:Body>
                <u:${action}Response xmlns:u="urn:schemas-upnp-org:service:AVTransport:1">
                  <Result>OK</Result>
                </u:${action}Response>
              </s:Body>
            </s:Envelope>
        """.trimIndent()
    }
}
