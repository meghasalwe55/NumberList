package com.earlylike.numberlist

import android.content.Intent
import android.hardware.biometrics.BiometricPrompt
import android.os.*
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.graphics.Brush
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private val gold = Color(0xFF17E6FF)

class GuardActivity : ComponentActivity() {
    private var starting by mutableStateOf(false)
    private var asking by mutableStateOf(false)

    private var saved by mutableStateOf("")
    private val unlock = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == RESULT_OK) {
            Store.prefs(this).edit().remove("pin").apply()
            saved = ""
            disarm()
        }
    }

    /** Asks for the phone's own screen lock before the guard PIN can be changed. */
    @Suppress("DEPRECATION")
    private fun forgot() {
        val i = getSystemService(android.app.KeyguardManager::class.java)
            .createConfirmDeviceCredentialIntent("Reset Mobile Guard PIN", "Use your phone's screen lock")
        if (i != null) unlock.launch(i)
        else Toast.makeText(this, "First set a screen lock on your phone", Toast.LENGTH_LONG).show()
    }

    private fun tile(i: Intent) {
        if (i.getBooleanExtra("start", false) && (GuardService.state == Guard.OFF || GuardService.state == Guard.WAITING) &&
            Store.prefs(this).getString("pin", "")!!.length == 4) starting = true
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); overLock(intent.getBooleanExtra("alarm", false)); tile(intent) }

    /** Only the alarm may cover the lock screen. */
    private fun overLock(on: Boolean) {
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(on); setTurnScreenOn(on) }
    }

    @Composable
    private fun Option(icon: String, text: String, key: String, default: Boolean, changed: (Boolean) -> Unit = {}) {
        var on by remember { mutableStateOf(Store.prefs(this).getBoolean(key, default)) }
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(icon, fontSize = 22.sp, modifier = Modifier.padding(end = 14.dp))
            Text(text, Modifier.weight(1f))
            Switch(on, { on = it; Store.prefs(this@GuardActivity).edit().putBoolean(key, it).apply(); changed(it) },
                colors = SwitchDefaults.colors(checkedTrackColor = gold, checkedThumbColor = Color.White))
        }
    }

    @Composable
    private fun Seconds(text: String, key: String, default: Int, range: IntRange) {
        var value by remember { mutableIntStateOf(Store.prefs(this).getInt(key, default)) }
        fun set(v: Int) { value = v.coerceIn(range); Store.prefs(this).edit().putInt(key, value).apply() }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f), fontSize = 14.sp)
            TextButton({ set(value - 1) }) { Text("−", fontSize = 26.sp) }
            Text("$value s", fontWeight = FontWeight.Bold)
            TextButton({ set(value + 1) }) { Text("+", fontSize = 24.sp) }
        }
    }

    @Composable
    private fun Extras() {
        Column(Modifier.padding(top = 8.dp).fillMaxWidth().crystal(24.dp).padding(horizontal = 16.dp, vertical = 8.dp)) {
            Option("⚡", "Auto start while charging", "auto", false) { autoStart(it) }
            Seconds("Still time before auto start", "tAuto", 10, 3..120)
            HorizontalDivider(color = Color(0x33FFFFFF))
            Option("🔌", "Work without charger", "nocharger", true)
            HorizontalDivider(color = Color(0x33FFFFFF))
            Option("📞", "Allow calls without PIN", "calls", true)
            HorizontalDivider(color = Color(0x33FFFFFF))
            Option("🔋", "Battery full chime", "full", true)
            HorizontalDivider(color = Color(0x33FFFFFF))
            Option("🔁", "Turn on again automatically", "again", false)
            HorizontalDivider(color = Color(0x33FFFFFF))
            Seconds("Still time after Start", "tStart", 3, 1..60)
            Seconds("Still time to turn on again", "tAgain", 10, 3..120)
            Seconds("Silent time after pickup", "tSilent", 4, 0..30)
        }
    }

    @Composable
    private fun BigButton(on: Boolean, click: () -> Unit) {
        val colors = if (on) listOf(Color(0xFFFF5B6E), Color(0xFF8E0F25)) else crystalColors
        Box(Modifier.size(230.dp).border(5.dp, Brush.linearGradient(crystalColors), CircleShape).padding(12.dp).clip(CircleShape)
            .background(Brush.verticalGradient(colors)).border(3.dp, Color(0xAAFFFFFF), CircleShape).clickable(onClick = click),
            Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (on) "■" else "▶", fontSize = 52.sp)
                Text(if (on) "Stop" else "Start", fontSize = 44.sp, fontWeight = FontWeight.Bold)
            }
        }
    }

    @Composable
    private fun PinPad(pin: String, change: (String) -> Unit) {
        Row(Modifier.padding(vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            repeat(4) { i ->
                val pink = MaterialTheme.colorScheme.primary
                Box(Modifier.size(18.dp).background(if (i < pin.length) pink else Color.Transparent, CircleShape)
                    .border(2.dp, pink, CircleShape))
            }
        }
        listOf("123", "456", "789", " 0<").forEach { row ->
            Row(Modifier.padding(vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                row.forEach { key ->
                    if (key == ' ') Spacer(Modifier.size(68.dp))
                    else Box(Modifier.size(68.dp).clip(CircleShape).background(Color(0xFF322D3D)).clickable {
                        if (key == '<') change(pin.dropLast(1)) else if (pin.length < 4) change(pin + key)
                    }, Alignment.Center) {
                        Text(if (key == '<') "Del" else "$key", fontSize = if (key == '<') 16.sp else 26.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    /** Runs the waiting service while auto start is on. Needs a PIN first. */
    private fun autoStart(on: Boolean) {
        val service = Intent(this, GuardService::class.java)
        if (on && saved.length == 4 && GuardService.state == Guard.OFF) startForegroundService(service)
        else if (!on && GuardService.state == Guard.WAITING) stopService(service)
    }

    override fun onResume() {
        super.onResume()
        if (Store.prefs(this).getBoolean("auto", false)) autoStart(true)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        overLock(intent.getBooleanExtra("alarm", false))
        saved = Store.prefs(this).getString("pin", "") ?: ""
        if (savedInstanceState == null) tile(intent)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = gold, onPrimary = Color(0xFF04102A))) {
                Surface(color = Color(0xFF04102A), contentColor = Color.White) { Screen() }
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val volume = keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_MUTE
        return if (volume && GuardService.state != Guard.OFF && GuardService.state != Guard.WAITING) true else super.onKeyDown(keyCode, event)
    }

    private fun disarm() {
        overLock(false)
        asking = false
        val service = Intent(this, GuardService::class.java)
        val alert = GuardService.state == Guard.WARNING || GuardService.state == Guard.SIREN
        if (alert || Store.prefs(this).getBoolean("auto", false)) startService(service.putExtra("verified", true)) else stopService(service)
    }

    private fun finger() {
        if (Build.VERSION.SDK_INT < 28) return
        BiometricPrompt.Builder(this).setTitle("Stop Mobile Guard")
            .setNegativeButton("Use PIN", mainExecutor) { _, _ -> }.build()
            .authenticate(CancellationSignal(), mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) = disarm()
            })
    }

    @Composable
    private fun Screen() {
        val state = GuardService.state
        val prefs = Store.prefs(this)
        var first by remember { mutableStateOf("") }
        var pin by remember { mutableStateOf("") }
        var help by remember { mutableStateOf(false) }
        var count by remember { mutableIntStateOf(3) }
        val idle = state == Guard.OFF || state == Guard.WAITING
        var settings by remember { mutableStateOf(false) }
        val alert = state == Guard.SIREN || (state == Guard.WARNING && GuardService.prompt)
        LaunchedEffect(alert) { if (alert) { starting = false; finger() } }
        Column(Modifier.fillMaxSize().crystalBackground().safeDrawingPadding().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.padding(top = 24.dp, bottom = 12.dp).size(96.dp)
                .background(Brush.linearGradient(crystalColors), RoundedCornerShape(26.dp)), Alignment.Center) {
                Text("🛡️", fontSize = 48.sp)
            }
            Text("BillKarta", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = gold)
            Row {
                Text("Mobile ", fontSize = 40.sp, fontWeight = FontWeight.Black)
                Text("Guard", fontSize = 40.sp, fontWeight = FontWeight.Black, color = gold)
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(when (state) {
                Guard.OFF -> "Tap Start, press power, put the phone down"
                Guard.WAITING -> "Auto start is on: charge, screen off, keep still"
                Guard.SETTLING -> if (GuardService.again) "Turns on again when flat, still and screen off" else if (GuardService.charging) "Screen off and phone down: then 3 beeps" else "Connect the charger. Guard is NOT on yet."
                Guard.ARMED -> "Guard is on"
                Guard.WARNING -> "Enter PIN or use fingerprint now!"
                Guard.SIREN -> "Alarm! Enter PIN to stop"
                Guard.CALL -> "On a call, guard is paused"
            }, textAlign = TextAlign.Center)
            Spacer(Modifier.height(24.dp))
            if (saved.length < 4 || alert || asking) {
                if (saved.length < 4) {
                    Text(if (first.isEmpty()) "Set your PIN" else "Confirm PIN", fontSize = 24.sp,
                        fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    Text(if (first.isEmpty()) "Step 1 of 2: enter 4 digits" else "Step 2 of 2: enter it again", fontSize = 13.sp)
                }
                PinPad(pin) { pin = it }
                Button(enabled = pin.length == 4, modifier = Modifier.padding(top = 16.dp).fillMaxWidth().height(56.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2F7D5F), contentColor = Color.White), onClick = {
                    if (saved.length < 4) {
                        if (first.isEmpty()) first = pin
                        else {
                            if (pin == first) { prefs.edit().putString("pin", pin).apply(); saved = pin }
                            else Toast.makeText(this@GuardActivity, "PINs do not match. Try again.", Toast.LENGTH_SHORT).show()
                            first = ""
                        }
                    }
                    else if (pin == saved) { disarm() }
                    else Toast.makeText(this@GuardActivity, "Wrong PIN", Toast.LENGTH_SHORT).show()
                    pin = ""
                }) { Text(if (saved.length >= 4) "OK" else if (first.isEmpty()) "Next" else "Save PIN") }
                if (saved.length == 4) TextButton({ finger() }) { Text("Use fingerprint") }
                if (saved.length == 4) TextButton({ forgot() }) { Text("Forgot PIN?") }
            } else {
                BigButton(!idle) {
                    if (!idle) { asking = true; finger() }
                    else { count = 3; starting = true }
                }
                if (idle) Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton({ forgot() }) { Text("💡  Forgot PIN?", color = Color.White, fontSize = 17.sp) }
                }
                if (idle) OutlinedButton({ help = true }, Modifier.padding(top = 16.dp).height(52.dp),
                    border = BorderStroke(2.dp, gold)) { Text("ⓘ  How to use  ›", fontSize = 18.sp, fontWeight = FontWeight.Bold) }
            }
            }
            Row(Modifier.padding(top = 16.dp)) {
                Text("Powered by ")
                Text("BillKarta", color = gold, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(24.dp))
        }
        if (idle) Box(Modifier.fillMaxSize().safeDrawingPadding().padding(8.dp), Alignment.TopEnd) {
            IconButton({ settings = true }, Modifier.size(56.dp)) {
                androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.settings_icon),
                    "Settings", Modifier.size(38.dp))
            }
        }
        if (settings && idle) AlertDialog(onDismissRequest = { settings = false }, title = { Text("Settings") },
            containerColor = Color(0xFF12123A),
            confirmButton = { TextButton({ settings = false }) { Text("Done") } },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) { Extras() } })
        if (help) AlertDialog(onDismissRequest = { help = false }, title = { Text("How to use") },
            confirmButton = { TextButton({ help = false }) { Text("OK") } },
            text = {
                Text("WHAT IS IT?\nAn alarm that protects your phone when someone moves it or removes the charger.\n\n" +
                    "HOW TO USE\n1. Set a 4 digit PIN.\n2. Plug in the charger, or turn on Work without charger.\n" +
                    "3. Tap Start and press the power button.\n4. Put the phone down. You hear 3 beeps when the guard is on.\n\n" +
                    "ABOUT THE SIREN\nWhen the phone is picked up, it stays silent for the time you choose (4 seconds at first), then gives 3 beeps. Use your PIN or fingerprint, or a very loud siren starts. Put it back flat and still within that time to cancel. " +
                    "\n\n" +
                    "PLEASE NOTE\nSwitching the phone off stops the alarm. Do not leave your phone out of sight.",
                    Modifier.verticalScroll(rememberScrollState()))
            })
        if (starting) {
            LaunchedEffect(Unit) {
                startForegroundService(Intent(this@GuardActivity, GuardService::class.java).putExtra("start", true))
                while (count > 0) { delay(1000); count-- }
                starting = false
            }
            Box(Modifier.fillMaxSize().background(Color(0xFF2C2833)), Alignment.Center) {
                Text("Press the power button\n\nThen put the phone down\n${maxOf(count, 1)}", fontSize = 28.sp, textAlign = TextAlign.Center)
            }
        }
    }
}
