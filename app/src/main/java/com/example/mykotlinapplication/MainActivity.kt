package com.example.mykotlinapplication

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AudioAppUI()
        }
    }
}

@Composable
fun AudioAppUI() {
    val context = LocalContext.current

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val allGranted = permissions.values.all { it }
        if (allGranted) {
            val intent = Intent(context, AudioStreamingService::class.java)
            ContextCompat.startForegroundService(context, intent)
        } else {
            Log.e("Permission", "Some permissions denied")
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {

        // ── Enable Accessibility Service ──
        Text(
            text = "Step 1: Enable Accessibility Service",
            style = MaterialTheme.typography.titleSmall
        )
        Spacer(modifier = Modifier.height(8.dp))
        Button(onClick = {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            context.startActivity(intent)
        }) {
            Text("Open Accessibility Settings")
        }

        Spacer(modifier = Modifier.height(24.dp))

        // ── Manual mic streaming (for testing) ──
        Text(
            text = "Step 2: Manual Mic Test",
            style = MaterialTheme.typography.titleSmall
        )
        Spacer(modifier = Modifier.height(8.dp))
        Button(onClick = {
            val permissions = arrayOf(
                Manifest.permission.RECORD_AUDIO,
                Manifest.permission.READ_PHONE_STATE
            )
            val allGranted = permissions.all {
                ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
            }
            if (allGranted) {
                val intent = Intent(context, AudioStreamingService::class.java)
                ContextCompat.startForegroundService(context, intent)
                Log.d("MainActivity", "Service started manually")
            } else {
                permissionLauncher.launch(permissions)
            }
        }) {
            Text("Start Manual Streaming")
        }

        Spacer(modifier = Modifier.height(16.dp))

        Button(onClick = {
            val intent = Intent(context, AudioStreamingService::class.java)
            context.stopService(intent)
            Log.d("MainActivity", "Service stopped")
        }) {
            Text("Stop Streaming")
        }
    }
}