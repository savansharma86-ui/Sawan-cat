package com.sawan.cutiee

import android.Manifest
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

private val Pink = Color(0xFFFF4FA3)
private val Bg = Color(0xFF09070B)
private val Panel = Color(0xFF19131D)

class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var listeningResult by mutableStateOf("“Dalal” wake-word engine abhi connect nahi hai.")
    private var sleeping by mutableStateOf(false)

    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startSpeechInput()
        else listeningResult = "Microphone permission ke bina voice input nahi chalega."
    }

    private val speechLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
        if (spoken.isNotBlank()) {
            val lower = spoken.lowercase(Locale.ROOT)
            if ("so jao" in lower) {
                sleeping = true
                listeningResult = "Theek hai, main so gayi. Mic button se dobara bolo."
            } else {
                sleeping = false
                listeningResult = "Tumne kaha: $spoken"
                speak("Haan, bolo. Cutiee sun rahi hai.")
            }
        } else listeningResult = "Awaaz clear nahi aayi. Dobara try karo."
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Pink, background = Bg, surface = Panel)) {
                Surface(Modifier.fillMaxSize(), color = Bg) {
                    Column(Modifier.fillMaxSize().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Spacer(Modifier.height(22.dp))
                        Text("SAWAN – CUTIEE", color = Pink, fontSize = 25.sp, fontWeight = FontWeight.ExtraBold)
                        Text("Your akdu, naughty & cute assistant", color = Color.LightGray, fontSize = 13.sp)
                        Spacer(Modifier.height(34.dp))
                        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(28.dp)) {
                            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Filled.Pets, contentDescription = "Cat mascot", tint = Pink, modifier = Modifier.size(72.dp))
                                Text("CUTIEE", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                                Text(if (sleeping) "Sleep mode" else "Voice mode ready", color = Pink)
                                Spacer(Modifier.height(14.dp))
                                Text(listeningResult, color = Color.White, fontSize = 14.sp)
                                Spacer(Modifier.height(18.dp))
                                Button(onClick = { if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) startSpeechInput() else micPermission.launch(Manifest.permission.RECORD_AUDIO) }) {
                                    Icon(Icons.Filled.Mic, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(if (sleeping) "Wake Cutiee" else "Speak")
                                }
                            }
                        }
                        Spacer(Modifier.height(22.dp))
                        Text("Wake word: Dalal (offline engine pending)", color = Pink, fontWeight = FontWeight.SemiBold)
                        Text("“So jao” pauses the current voice session.", color = Color.LightGray, fontSize = 12.sp)
                        Spacer(Modifier.weight(1f))
                        Text("Privacy: voice is not continuously monitored by this build.", color = Color.Gray, fontSize = 11.sp)
                    }
                }
            }
        }
    }

    private fun startSpeechInput() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Cutiee ko bolo…")
        }
        try { speechLauncher.launch(intent) }
        catch (_: Exception) { listeningResult = "Is device par speech input available nahi hai." }
    }

    private fun speak(message: String) {
        if (ttsReady) tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "cutiee_reply")
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            ttsReady = true
            tts?.language = Locale("hi", "IN")
        }
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
