package com.earlylike.numberlist

import android.content.Intent
import android.hardware.biometrics.BiometricPrompt
import android.os.*
import android.provider.Settings
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

class GuardActivity : ComponentActivity() {
    private var starting by mutableStateOf(false)
    private var asking by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFFFFB3F4))) {
                Surface(color = Color(0xFF1E1A23), contentColor = Color.White) { Screen() }
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val volume = keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_MUTE
        return if (volume && GuardService.state != Guard.OFF) true else super.onKeyDown(keyCode, event)
    }

    private fun disarm() { stopService(Intent(this, GuardService::class.java)); asking = false }

    private fun finger() {
        if (Build.VERSION.SDK_INT < 28) return
        BiometricPrompt.Builder(this).setTitle("Stop Charge Guard")
            .setNegativeButton("Use PIN", mainExecutor) { _, _ -> }.build()
            .authenticate(CancellationSignal(), mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) = disarm()
            })
    }

    @Composable
    private fun Screen() {
        val state = GuardService.state
        val prefs = Store.prefs(this)
        var saved by remember { mutableStateOf(prefs.getString("pin", "") ?: "") }
        var pin by remember { mutableStateOf("") }
        var calls by remember { mutableStateOf(prefs.getBoolean("calls", true)) }
        var free by remember { mutableStateOf(prefs.getBoolean("nocharger", false)) }
        var count by remember { mutableIntStateOf(3) }
        val alert = state == Guard.WARNING || state == Guard.SIREN
        LaunchedEffect(alert) { if (alert) { starting = false; finger() } }
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp), Arrangement.Center, Alignment.CenterHorizontally) {
            Text("Charge Guard", fontSize = 30.sp, fontWeight = FontWeight.Black)
            Text(when (state) {
                Guard.OFF -> if (free) "Put the phone down, then tap Start" else "Plug in the charger, then tap Start"
                Guard.SETTLING -> if (GuardService.charging) "Keep the phone still" else "Connect the charger. Guard is NOT on yet."
                Guard.ARMED -> "Guard is on"
                Guard.WARNING -> "Enter PIN or use fingerprint now!"
                Guard.SIREN -> "Alarm! Enter PIN to stop"
                Guard.CALL -> "On a call, guard is paused"
            }, textAlign = TextAlign.Center)
            Spacer(Modifier.height(24.dp))
            if (saved.length < 4 || alert || asking) {
                OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(4) }, singleLine = true,
                    label = { Text(if (saved.length < 4) "Set a 4 digit PIN" else "PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
                Button(enabled = pin.length == 4, onClick = {
                    if (saved.length < 4) { prefs.edit().putString("pin", pin).apply(); saved = pin }
                    else if (pin == saved) disarm()
                    else Toast.makeText(this@GuardActivity, "Wrong PIN", Toast.LENGTH_SHORT).show()
                    pin = ""
                }) { Text(if (saved.length < 4) "Save PIN" else "Stop") }
                if (saved.length == 4) TextButton({ finger() }) { Text("Use fingerprint") }
            } else {
                Button(onClick = {
                    if (state != Guard.OFF) { asking = true; finger() }
                    else if (LockService.instance == null) {
                        Toast.makeText(this@GuardActivity, "Turn on Number Capture in Accessibility", Toast.LENGTH_LONG).show()
                        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    } else { count = 3; starting = true }
                }, modifier = Modifier.size(220.dp), shape = CircleShape, colors = ButtonDefaults.buttonColors(
                    containerColor = if (state == Guard.OFF) Color(0xFF2F7D5F) else Color(0xFFB03052), contentColor = Color.White)) {
                    Text(if (state == Guard.OFF) "Start" else "Stop", fontSize = 40.sp, fontWeight = FontWeight.Bold)
                }
                if (state == Guard.OFF) Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Work without charger  ")
                    Switch(free, { free = it; prefs.edit().putBoolean("nocharger", it).apply() })
                }
                if (state == Guard.OFF) TextButton({
                    startForegroundService(Intent(this@GuardActivity, GuardService::class.java).putExtra("test", true))
                }) { Text("Test siren") }
                if (state == Guard.OFF) Row(Modifier.padding(top = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Allow calls without PIN  ")
                    Switch(calls, { calls = it; prefs.edit().putBoolean("calls", it).apply() })
                }
            }
        }
        if (starting) {
            val fade = remember { Animatable(0f) }
            LaunchedEffect(Unit) {
                while (count > 0) { delay(1000); count-- }
                fade.animateTo(1f, tween(1500))
                startForegroundService(Intent(this@GuardActivity, GuardService::class.java))
                if (Build.VERSION.SDK_INT >= 28) LockService.instance?.performGlobalAction(
                    android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)
                delay(800)
                starting = false
            }
            Box(Modifier.fillMaxSize().background(Color(0xFF2C2833)), Alignment.Center) {
                Text("Don't shake your phone\n\nGuard is starting\n${maxOf(count, 1)}", fontSize = 28.sp, textAlign = TextAlign.Center)
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = fade.value)))
            }
        }
    }
}
