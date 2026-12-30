package com.sawan.cutiee

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

private val Pink = Color(0xFFFF4FA3)
private val PinkSoft = Color(0xFFFF8BC2)
private val Panel = Color(0xFF15101B)
private val PanelElevated = Color(0xFF201928)

@Composable
fun VoiceSettingsPanel(
    profile: VoiceProfile,
    availableVoices: List<AvailableVoiceInfo>,
    statusNotice: String,
    onProfileChanged: (VoiceProfile) -> Unit,
    onPreviewProfile: (VoiceProfile, String) -> Unit,
    onResetDefaults: () -> Unit,
    onRefreshVoices: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Honest status card
        Card(
            colors = CardDefaults.cardColors(containerColor = Panel),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.VolumeUp, contentDescription = null, tint = Pink, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Voice Customization", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                    TextButton(onClick = onRefreshVoices) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Refresh voices", tint = PinkSoft, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Refresh", color = PinkSoft, fontSize = 12.sp)
                    }
                }
                Text(
                    text = statusNotice,
                    color = if (statusNotice.contains("unavailable", ignoreCase = true) || statusNotice.contains("nahi hai", ignoreCase = true)) {
                        Color(0xFFFFB4C4)
                    } else {
                        Color(0xFFC0B6C9)
                    },
                    fontSize = 12.sp
                )
            }
        }

        // Voice Style Presets (Cute, Natural, Soft, Sweet, Mature)
        Card(
            colors = CardDefaults.cardColors(containerColor = Panel),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Voice Styles", color = PinkSoft, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                VoiceStyle.entries.forEach { style ->
                    val selected = profile.style == style
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (selected) Pink.copy(alpha = 0.20f) else PanelElevated, RoundedCornerShape(14.dp))
                            .clickable {
                                val updated = profile.copy(
                                    style = style,
                                    pitch = style.defaultPitch,
                                    speechRate = style.defaultSpeed
                                )
                                onProfileChanged(updated)
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(style.displayName, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text(style.description, color = Color(0xFFB7AAC4), fontSize = 11.sp)
                        }
                        IconButton(
                            onClick = {
                                val preview = profile.copy(
                                    style = style,
                                    pitch = style.defaultPitch,
                                    speechRate = style.defaultSpeed
                                )
                                onPreviewProfile(preview, style.sampleLineHi)
                            }
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = "Preview ${style.displayName}", tint = Pink)
                        }
                    }
                }
            }
        }

        // Installed Android Hindi Voices
        Card(
            colors = CardDefaults.cardColors(containerColor = Panel),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Installed Hindi TTS Voices", color = PinkSoft, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                if (availableVoices.isEmpty()) {
                    Text(
                        text = "No Hindi (hi-IN) voice pack detected on this Android device. Install Hindi voice data inside Android Settings > Text-to-speech output.",
                        color = Color(0xFFFFB4C4),
                        fontSize = 12.sp
                    )
                } else {
                    availableVoices.forEach { voice ->
                        val isSelected = profile.selectedVoiceId == voice.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (isSelected) Pink.copy(alpha = 0.20f) else PanelElevated, RoundedCornerShape(14.dp))
                                .clickable {
                                    onProfileChanged(profile.copy(selectedVoiceId = voice.id))
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(voice.label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                Text(
                                    text = "${voice.localeTag} · ${if (voice.isHighQuality) "High quality" else "Standard"}",
                                    color = Color(0xFFA99BB8),
                                    fontSize = 11.sp
                                )
                            }
                            IconButton(
                                onClick = {
                                    onPreviewProfile(
                                        profile.copy(selectedVoiceId = voice.id),
                                        profile.style.sampleLineHi
                                    )
                                }
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = "Preview voice", tint = Pink)
                            }
                        }
                    }
                }
            }
        }

        // Pitch & Speech Speed Controls
        Card(
            colors = CardDefaults.cardColors(containerColor = Panel),
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Pitch: ${String.format(Locale.US, "%.2f", profile.pitch)}x",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Slider(
                    value = profile.pitch,
                    onValueChange = { onProfileChanged(profile.copy(pitch = it)) },
                    valueRange = 0.70f..1.45f
                )

                Text(
                    text = "Speech Speed: ${String.format(Locale.US, "%.2f", profile.speechRate)}x",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Slider(
                    value = profile.speechRate,
                    onValueChange = { onProfileChanged(profile.copy(speechRate = it)) },
                    valueRange = 0.70f..1.40f
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { onPreviewProfile(profile, profile.style.sampleLineHi) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Preview Voice")
                    }
                    OutlinedButton(
                        onClick = onResetDefaults,
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("Reset")
                    }
                }
            }
        }
    }
}
