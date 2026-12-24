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
import androidx.compose.foundation.Image
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.asImageBitmap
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

    private val camera = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) {
        Store.prefs(this).edit().putBoolean("photo", it).apply(); photoOn = it
    }
    private var photoOn by mutableStateOf(false)

    private fun tile(i: Intent) {
        if (i.getBooleanExtra("start", false) && LockService.instance != null && GuardService.state == Guard.OFF &&
            Store.prefs(this).getString("pin", "")!!.length == 4) starting = true
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); tile(intent) }

    @Suppress("DEPRECATION")
    private fun snap() {
        if (!Store.prefs(this).getBoolean("photo", false)) return
        runCatching {
            val info = android.hardware.Camera.CameraInfo()
            val id = (0 until android.hardware.Camera.getNumberOfCameras()).first {
                android.hardware.Camera.getCameraInfo(it, info); info.facing == android.hardware.Camera.CameraInfo.CAMERA_FACING_FRONT
            }
            val cam = android.hardware.Camera.open(id)
            runCatching {
                cam.parameters = cam.parameters.apply { setRotation(info.orientation) }
                cam.setPreviewTexture(android.graphics.SurfaceTexture(10))
                cam.startPreview()
                Handler(Looper.getMainLooper()).postDelayed({
                    runCatching { cam.takePicture(null, null) { data, c -> java.io.File(filesDir, "intruder.jpg").writeBytes(data); c.release() } }
                        .onFailure { cam.release() }
                }, 700)
            }.onFailure { cam.release() }
        }
    }

    @Composable
    private fun Option(text: String, key: String, default: Boolean) {
        var on by remember { mutableStateOf(Store.prefs(this).getBoolean(key, default)) }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f))
            Switch(on, { on = it; Store.prefs(this@GuardActivity).edit().putBoolean(key, it).apply() })
        }
    }

    @Composable
    private fun Extras(changePin: () -> Unit) {
        val prefs = Store.prefs(this)
        var level by remember { mutableIntStateOf(prefs.getInt("level", 1)) }
        var off by remember { mutableIntStateOf(prefs.getInt("off", -1)) }
        var history by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { photoOn = prefs.getBoolean("photo", false) }
        Column(Modifier.padding(top = 20.dp).fillMaxWidth().background(Color(0x1FFFFFFF), RoundedCornerShape(24.dp)).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Option("Pocket mode", "pocket", false)
            Option("Work without charger", "nocharger", false)
            Option("Allow calls without PIN", "calls", true)
            Option("Battery full chime", "full", true)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Intruder photo", Modifier.weight(1f))
                Switch(photoOn, {
                    if (it) camera.launch(android.Manifest.permission.CAMERA)
                    else { prefs.edit().putBoolean("photo", false).apply(); photoOn = false }
                })
            }
            TextButton({ level = (level + 1) % 3; prefs.edit().putInt("level", level).apply() }) {
                Text("Sensitivity: ${listOf("Low", "Medium", "High")[level]}")
            }
            TextButton({
                android.app.TimePickerDialog(this@GuardActivity, { _, h, m -> off = h * 60 + m; prefs.edit().putInt("off", off).apply() }, 6, 0, false).show()
            }) { Text(if (off < 0) "Set auto off time" else "Auto off at %02d:%02d".format(off / 60, off % 60)) }
            if (off >= 0) TextButton({ off = -1; prefs.edit().remove("off").apply() }) { Text("Remove auto off") }
            TextButton({ history = true }) { Text("Alarm history") }
            TextButton(changePin) { Text("Change PIN") }
        }
        if (history) AlertDialog(onDismissRequest = { history = false }, title = { Text("Alarm history") },
            confirmButton = { TextButton({ history = false }) { Text("Close") } },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    val photo = remember { android.graphics.BitmapFactory.decodeFile(java.io.File(filesDir, "intruder.jpg").path) }
                    if (photo != null) { Text("Last wrong PIN photo"); Image(photo.asImageBitmap(), "Intruder", Modifier.size(200.dp)) }
                    Text(prefs.getString("history", "")!!.ifBlank { "Nothing yet" })
                }
            })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        if (savedInstanceState == null) tile(intent)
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
        var old by remember { mutableStateOf(false) }
        var saved by remember { mutableStateOf(prefs.getString("pin", "") ?: "") }
        var pin by remember { mutableStateOf("") }
        var count by remember { mutableIntStateOf(3) }
        val alert = state == Guard.WARNING || state == Guard.SIREN
        LaunchedEffect(alert) { if (alert) { starting = false; finger() } }
        Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.Center, Alignment.CenterHorizontally) {
            Text("Charge Guard", fontSize = 30.sp, fontWeight = FontWeight.Black)
            Text(when (state) {
                Guard.OFF -> "Tap Start when you are ready"
                Guard.SETTLING -> if (GuardService.charging) "Keep the phone still" else if (prefs.getBoolean("pocket", false)) "Put the phone in your pocket" else "Connect the charger. Guard is NOT on yet."
                Guard.ARMED -> "Guard is on"
                Guard.WARNING -> "Enter PIN or use fingerprint now!"
                Guard.SIREN -> "Alarm! Enter PIN to stop"
                Guard.CALL -> "On a call, guard is paused"
            }, textAlign = TextAlign.Center)
            Spacer(Modifier.height(24.dp))
            if (saved.length < 4 || alert || asking || old) {
                OutlinedTextField(pin, { pin = it.filter(Char::isDigit).take(4) }, singleLine = true,
                    label = { Text(if (saved.length < 4) "Set a 4 digit PIN" else if (old) "Old PIN" else "PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
                Button(enabled = pin.length == 4, onClick = {
                    if (saved.length < 4) { prefs.edit().putString("pin", pin).apply(); saved = pin }
                    else if (pin == saved) { if (old && !alert) { saved = ""; old = false } else disarm() }
                    else if (alert) { snap(); Toast.makeText(this@GuardActivity, "Wrong PIN", Toast.LENGTH_SHORT).show() }
                    else Toast.makeText(this@GuardActivity, "Wrong PIN", Toast.LENGTH_SHORT).show()
                    pin = ""
                }) { Text(if (saved.length < 4) "Save PIN" else "OK") }
                if (saved.length == 4 && !old) TextButton({ finger() }) { Text("Use fingerprint") }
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
                if (state == Guard.OFF) TextButton({
                    startForegroundService(Intent(this@GuardActivity, GuardService::class.java).putExtra("test", true))
                }) { Text("Test siren") }
                if (state == Guard.OFF) Extras { old = true }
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
