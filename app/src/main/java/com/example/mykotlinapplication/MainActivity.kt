package com.example.mykotlinapplication

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat

// Design System Colors
val DeepDarkBlue = Color(0xFF0B0F19)
val CardBg = Color(0xFF1E293B)
val BorderColor = Color(0xFF334155)
val AccentIndigo = Color(0xFF6366F1)
val AccentPurple = Color(0xFFA855F7)
val AccentGreen = Color(0xFF10B981)
val AccentRed = Color(0xFFEF4444)
val TextPrimary = Color(0xFFF8FAFC)
val TextSecondary = Color(0xFF94A3B8)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = DeepDarkBlue,
                    surface = CardBg,
                    primary = AccentIndigo,
                    secondary = AccentPurple
                )
            ) {
                AudioAppUI()
            }
        }
    }
}

@Composable
fun AudioAppUI() {
    val context = LocalContext.current
    val scrollState = rememberScrollState()

    // Observe global state flows
    val originalText by TranscriptionState.originalText.collectAsState()
    val translatedText by TranscriptionState.translatedText.collectAsState()
    val isConnected by TranscriptionState.isConnected.collectAsState()
    val isRecording by TranscriptionState.isRecording.collectAsState()
    val ttsEnabled by TranscriptionState.ttsEnabled.collectAsState()

    val sharedPrefs = remember { context.getSharedPreferences("lingostream_prefs", android.content.Context.MODE_PRIVATE) }
    var serverUrl by remember { 
        mutableStateOf(sharedPrefs.getString("server_url", "ws://10.0.2.2:8765") ?: "ws://10.0.2.2:8765") 
    }

    // Permission launcher
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val allGranted = permissions.values.all { it }
        if (allGranted) {
            val intent = Intent(context, AudioStreamingService::class.java).apply {
                putExtra("serverUrl", serverUrl)
            }
            ContextCompat.startForegroundService(context, intent)
        } else {
            Log.e("Permission", "Audio recording permission denied")
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DeepDarkBlue)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(20.dp)
                .verticalScroll(scrollState),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Header Title
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(vertical = 12.dp)
            ) {
                Text(
                    text = "LingoStream",
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.SansSerif,
                    color = AccentIndigo
                )
                Text(
                    text = "Real-time Voice Translation",
                    fontSize = 14.sp,
                    color = TextSecondary,
                    fontWeight = FontWeight.Medium
                )
            }

            // Connection Status Badge Card
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(CardBg)
                    .border(1.dp, BorderColor, RoundedCornerShape(16.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Pulsating or solid dot
                    val infiniteTransition = rememberInfiniteTransition(label = "dot_pulse")
                    val alpha by infiniteTransition.animateFloat(
                        initialValue = 0.4f,
                        targetValue = 1f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(1000, easing = LinearEasing),
                            repeatMode = RepeatMode.Reverse
                        ),
                        label = "dot_alpha"
                    )

                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(
                                color = (if (isConnected) AccentGreen else AccentRed).copy(
                                    alpha = if (isConnected && isRecording) alpha else 1f
                                )
                            )
                    )

                    Text(
                        text = if (isConnected) "Connected to Translation Server" else "Disconnected from Server",
                        fontSize = 13.sp,
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                // Small server link text
                Text(
                    text = serverUrl,
                    fontSize = 11.sp,
                    color = TextSecondary,
                    fontFamily = FontFamily.Monospace
                )
            }

            // Server Configuration Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(CardBg)
                    .border(1.dp, BorderColor, RoundedCornerShape(16.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Server Configuration",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = AccentIndigo
                )
                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = { 
                        if (!isRecording) {
                            serverUrl = it 
                        }
                    },
                    label = { Text("Server WebSocket URL") },
                    placeholder = { Text("ws://192.168.1.100:8765") },
                    singleLine = true,
                    enabled = !isRecording,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AccentIndigo,
                        unfocusedBorderColor = BorderColor,
                        disabledBorderColor = BorderColor.copy(alpha = 0.5f),
                        focusedLabelColor = AccentIndigo,
                        unfocusedLabelColor = TextSecondary,
                        cursorColor = AccentIndigo
                    )
                )
                Text(
                    text = "Enter ws://<your-pc-ip>:8765 to connect from a real phone, or use an ngrok URL.",
                    fontSize = 11.sp,
                    color = TextSecondary
                )
            }

            // Accessibility Helper Setup Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = CardBg)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, BorderColor, RoundedCornerShape(20.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Phone Call Auto-Translate",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Text(
                        text = "To automatically translate speech during incoming and outgoing phone calls, please enable our Accessibility Service.",
                        fontSize = 12.sp,
                        color = TextSecondary,
                        lineHeight = 16.sp
                    )
                    Button(
                        onClick = {
                            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                            context.startActivity(intent)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = AccentPurple.copy(alpha = 0.15f), contentColor = AccentPurple)
                    ) {
                        Text("Setup Accessibility Service", fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Translation text view areas
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Spoken original text
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(CardBg.copy(alpha = 0.5f))
                        .border(1.dp, BorderColor.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
                        .padding(16.dp)
                ) {
                    Text(
                        text = "Spoken Speech (Original)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = AccentIndigo,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                    val originalScrollState = rememberScrollState()
                    LaunchedEffect(originalText) {
                        originalScrollState.animateScrollTo(originalScrollState.maxValue)
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .verticalScroll(originalScrollState)
                    ) {
                        Text(
                            text = originalText.ifEmpty { "Start speaking to see transcription..." },
                            fontSize = 15.sp,
                            color = if (originalText.isEmpty()) TextSecondary else TextPrimary,
                            lineHeight = 22.sp
                        )
                    }
                }

                // Translated text (Highlighted)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(240.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(CardBg)
                        .border(1.5.dp, AccentIndigo.copy(alpha = 0.8f), RoundedCornerShape(20.dp))
                        .shadow(elevation = 8.dp, shape = RoundedCornerShape(20.dp), spotColor = AccentIndigo)
                        .padding(18.dp)
                ) {
                    Text(
                        text = "English Translation",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = AccentPurple,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    val translatedScrollState = rememberScrollState()
                    LaunchedEffect(translatedText) {
                        translatedScrollState.animateScrollTo(translatedScrollState.maxValue)
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .verticalScroll(translatedScrollState)
                    ) {
                        Text(
                            text = translatedText.ifEmpty { "Translation will appear here in real-time..." },
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (translatedText.isEmpty()) TextSecondary else TextPrimary,
                            lineHeight = 26.sp
                        )
                    }
                }
            }

            // TTS (Text to Speech) Controller Card
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(CardBg)
                    .border(1.dp, BorderColor, RoundedCornerShape(16.dp))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "Voice Output (TTS)",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Text(
                        text = "Speak translated text out loud",
                        fontSize = 11.sp,
                        color = TextSecondary
                    )
                }
                Switch(
                    checked = ttsEnabled,
                    onCheckedChange = { TranscriptionState.ttsEnabled.value = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = AccentIndigo,
                        checkedTrackColor = AccentIndigo.copy(alpha = 0.3f)
                    )
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Start/Stop Streaming Action Buttons
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (!isRecording) {
                    Button(
                        onClick = {
                            sharedPrefs.edit().putString("server_url", serverUrl).apply()
                            val permissions = arrayOf(
                                Manifest.permission.RECORD_AUDIO,
                                Manifest.permission.READ_PHONE_STATE
                            )
                            val allGranted = permissions.all {
                                ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
                            }
                            if (allGranted) {
                                val intent = Intent(context, AudioStreamingService::class.java).apply {
                                    putExtra("serverUrl", serverUrl)
                                }
                                ContextCompat.startForegroundService(context, intent)
                                Log.d("MainActivity", "Service started manually")
                            } else {
                                permissionLauncher.launch(permissions)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .shadow(elevation = 12.dp, shape = RoundedCornerShape(28.dp), spotColor = AccentPurple),
                        shape = RoundedCornerShape(28.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.Transparent
                        ),
                        contentPadding = PaddingValues()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(AccentIndigo, AccentPurple)
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Start Voice Translation",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                } else {
                    Button(
                        onClick = {
                            val intent = Intent(context, AudioStreamingService::class.java)
                            context.stopService(intent)
                            Log.d("MainActivity", "Service stopped manually")
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .border(2.dp, AccentRed, RoundedCornerShape(28.dp)),
                        shape = RoundedCornerShape(28.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AccentRed.copy(alpha = 0.1f),
                            contentColor = AccentRed
                        )
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // Pulsating Recording indicator
                            val pulseTransition = rememberInfiniteTransition(label = "pulse")
                            val pulseScale by pulseTransition.animateFloat(
                                initialValue = 0.8f,
                                targetValue = 1.3f,
                                animationSpec = infiniteRepeatable(
                                    animation = tween(700, easing = FastOutSlowInEasing),
                                    repeatMode = RepeatMode.Reverse
                                ),
                                label = "pulse_scale"
                            )

                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .background(AccentRed, CircleShape)
                                    .shadow(pulseScale.dp * 2, CircleShape)
                            )
                            Text(
                                text = "Stop Recording & Stream",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}