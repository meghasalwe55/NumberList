package com.earlylike.numberlist

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.DateFormat
import java.util.Date

class MainActivity : ComponentActivity() {
    private var allowed by mutableStateOf(false)
    private var running by mutableStateOf(false)
    private val photo = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES
        else Manifest.permission.READ_EXTERNAL_STORAGE
    private val ask = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { start() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.load(this)
        setContent {
            val colors = if (isSystemInDarkTheme())
                darkColorScheme(primary = Color(0xFF5BE3B5), onPrimary = Color(0xFF00382A),
                    background = Color(0xFF0E1F1B), surface = Color(0xFF17302A))
            else lightColorScheme(primary = Color(0xFF00725A), onPrimary = Color.White,
                    background = Color(0xFFEFF7F4), surface = Color.White)
            MaterialTheme(colorScheme = colors) { Surface(color = colors.background) { Screen() } }
        }
    }

    override fun onResume() { super.onResume(); start() }

    private fun start() {
        allowed = checkSelfPermission(photo) == PackageManager.PERMISSION_GRANTED
        running = Store.prefs(this).getBoolean("on", false)
        if (allowed && running) startForegroundService(Intent(this, WatchService::class.java))
    }

    private fun toggle() {
        val on = !running
        val edit = Store.prefs(this).edit().putBoolean("on", on)
        // Screenshots taken while stopped are not read.
        if (on) edit.putLong("since", System.currentTimeMillis() / 1000)
        edit.apply()
        if (!on) stopService(Intent(this, WatchService::class.java))
        start()
    }

    private fun chat(number: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/91$number"))) }
            .onSuccess { Store.setContacted(this, number, true) }
    }

    @Composable
    private fun Screen() {
        var query by remember { mutableStateOf("") }
        val shown = Store.items.filter { it.number.contains(query.filter(Char::isDigit)) }
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 20.dp)) {
            Text("${Store.items.size}", fontSize = 64.sp, fontWeight = FontWeight.Black,
                color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 24.dp))
            Text("numbers saved, ${Store.items.count { !it.contacted }} new", fontSize = 18.sp)
            Spacer(Modifier.height(16.dp))
            if (!allowed) {
                Text("Allow access to all photos so the app can read new screenshots.")
                Button(onClick = {
                    val list = if (Build.VERSION.SDK_INT >= 33) arrayOf(photo, Manifest.permission.POST_NOTIFICATIONS) else arrayOf(photo)
                    ask.launch(list)
                }) { Text("Allow photos") }
                TextButton(onClick = {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                }) { Text("Open settings") }
            }
            if (allowed) {
                Button(onClick = { toggle() }, modifier = Modifier.fillMaxWidth().height(56.dp),
                    colors = ButtonDefaults.buttonColors(containerColor =
                        if (running) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)) {
                    Text(if (running) "Stop" else "Start", fontSize = 18.sp)
                }
                Text(if (running) "Watching for screenshots" else "Stopped. Tap Start to save numbers.",
                    modifier = Modifier.padding(vertical = 8.dp))
            }
            OutlinedTextField(query, { query = it }, label = { Text("Search number") }, singleLine = true,
                shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
            if (Store.items.isEmpty()) Text("Take a screenshot with a mobile number and it will appear here.",
                modifier = Modifier.padding(top = 32.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 16.dp)) {
                items(shown, key = { it.number }) { Row(it) }
            }
        }
    }

    @Composable
    private fun Row(e: Entry) {
        Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Text("+91 ${e.number.take(5)} ${e.number.drop(5)}", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(e.time)), fontSize = 13.sp)
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    FilterChip(selected = e.contacted, label = { Text(if (e.contacted) "Contacted" else "New") },
                        onClick = { Store.setContacted(this@MainActivity, e.number, !e.contacted) })
                    Button(onClick = { chat(e.number) }) { Text("WhatsApp") }
                }
            }
        }
    }
}
