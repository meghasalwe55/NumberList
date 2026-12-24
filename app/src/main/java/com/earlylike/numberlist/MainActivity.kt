package com.earlylike.numberlist

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.ContactsContract
import android.provider.Settings
import android.widget.Toast
import java.text.DateFormat
import java.util.Date
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

private val labels = listOf("New", "Contacted", "Not interested")
private val green = Color(0xFF2F7D5F)
private val red = Color(0xFFB03052)
private val glass = Color(0x1FFFFFFF)

class MainActivity : ComponentActivity() {
    private var allowed by mutableStateOf(false)
    private var running by mutableStateOf(false)
    private var editing by mutableStateOf<Entry?>(null)
    private var settings by mutableStateOf(false)
    private val photo = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES
        else Manifest.permission.READ_EXTERNAL_STORAGE
    private val ask = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { start() }
    private val pick = registerForActivityResult(ActivityResultContracts.GetMultipleContents()) { it.forEach(::scan) }
    private val export = registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) runCatching { contentResolver.openOutputStream(uri, "wt")!!.use { it.write(Store.csv().toByteArray()) } }
            .onSuccess { toast("Exported") }.onFailure { toast("Could not export") }
    }
    private val import = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching { Store.importCsv(this, contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }) }
            .onSuccess { toast("Imported") }.onFailure { toast("Could not import") }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.load(this)
        if (Store.items.isNotEmpty()) Store.backup(this)
        if (savedInstanceState == null) shared(intent)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFFFFB3F4), surface = Color(0xFF2C2833))) {
                Surface(color = Color(0xFF1E1A23), contentColor = Color.White) { Home() }
            }
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); shared(intent) }
    override fun onResume() { super.onResume(); start() }
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    @Suppress("DEPRECATION")
    private fun shared(i: Intent) {
        if (i.action != Intent.ACTION_SEND) return
        i.getStringExtra(Intent.EXTRA_TEXT)?.let { toast("${Store.addFrom(this, it)} new saved") }
        i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)?.let(::scan)
    }

    private fun scan(uri: Uri) {
        runCatching { InputImage.fromFilePath(this, uri) }.onFailure { toast("Could not open image") }.onSuccess { image ->
            TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).process(image)
                .addOnSuccessListener { toast("${Store.addFrom(this, it.text)} new saved") }
                .addOnFailureListener { toast("Could not read image") }
        }
    }

    private fun start() {
        allowed = checkSelfPermission(photo) == PackageManager.PERMISSION_GRANTED
        running = Store.prefs(this).getBoolean("on", false)
        if (allowed && running) startForegroundService(Intent(this, WatchService::class.java))
    }

    private fun toggle() {
        val edit = Store.prefs(this).edit().putBoolean("on", !running)
        if (!running) edit.putLong("since", System.currentTimeMillis() / 1000)
        edit.apply()
        if (running) stopService(Intent(this, WatchService::class.java))
        start()
    }

    private fun open(i: Intent) { runCatching { startActivity(i) }.onFailure { toast("No app can open this") } }

    private fun chat(e: Entry) {
        val text = Uri.encode(Store.prefs(this).getString("msg", ""))
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/91${e.number}?text=$text"))) }
            .onSuccess { Store.put(this, e.copy(status = 1, at = System.currentTimeMillis())) }
    }

    @Composable
    private fun Pill(text: String, modifier: Modifier = Modifier, color: Color = glass, onClick: () -> Unit) {
        Button(onClick, modifier.heightIn(min = 48.dp), border = BorderStroke(1.dp, Color(0x55FFFFFF)),
            contentPadding = PaddingValues(horizontal = 8.dp),
            colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.White)) {
            Text(text, textAlign = TextAlign.Center)
        }
    }

    @Composable
    private fun Glass(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
        Column(modifier.background(glass, RoundedCornerShape(24.dp))
            .border(1.dp, Color(0x44FFFFFF), RoundedCornerShape(24.dp)).padding(14.dp), content = content)
    }

    @Composable
    private fun Home() {
        var query by remember { mutableStateOf("") }
        var filter by remember { mutableIntStateOf(-1) }
        val shown = Store.items.filter {
            (filter < 0 || it.status == filter) && "${it.number} ${it.name} ${it.note}".contains(query.trim(), true)
        }
        val today = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0)
        }.timeInMillis
        val glow = Modifier.drawBehind {
            listOf(Offset(size.width, 0f) to Color(0xFFFF2BF5), Offset(0f, size.height) to Color(0xFF19A0FF)).forEach { (at, c) ->
                drawCircle(Brush.radialGradient(listOf(c, Color.Transparent), at, size.width * 0.9f), size.width * 0.9f, at)
            }
        }
        LazyColumn(Modifier.fillMaxSize().then(glow).safeDrawingPadding().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 16.dp)) {
            item { Text("Number Capture", fontSize = 30.sp, fontWeight = FontWeight.Black) }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Today" to Store.items.count { it.time >= today }, "Total" to Store.items.size,
                        "Contacted" to Store.items.count { it.status == 1 }).forEach { (t, n) ->
                        Glass(Modifier.weight(1f)) { Text("$n", fontSize = 24.sp, fontWeight = FontWeight.Bold); Text(t, fontSize = 12.sp) }
                    }
                }
            }
            item {
                if (!allowed) Pill("Allow all photos", Modifier.fillMaxWidth(), green) {
                    ask.launch(if (Build.VERSION.SDK_INT >= 33) arrayOf(photo, Manifest.permission.POST_NOTIFICATIONS) else arrayOf(photo))
                } else Pill(if (running) "Stop" else "Start", Modifier.fillMaxWidth(), if (running) red else green) { toggle() }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("Scan image", Modifier.weight(1f)) { pick.launch("image/*") }
                    Pill("Settings", Modifier.weight(1f)) { settings = true }
                    Pill("Charge Guard", Modifier.weight(1f)) { startActivity(Intent(this@MainActivity, GuardActivity::class.java)) }
                }
            }
            item {
                OutlinedTextField(query, { query = it }, label = { Text("Search number, name or note") }, singleLine = true,
                    shape = RoundedCornerShape(30.dp), modifier = Modifier.fillMaxWidth())
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    labels.forEachIndexed { i, t ->
                        Pill(t, Modifier.weight(1f), if (filter == i) green else glass) { filter = if (filter == i) -1 else i }
                    }
                }
            }
            items(shown, key = { it.number }) { e ->
                Glass(Modifier.fillMaxWidth()) {
                    Text("+91 ${e.number.take(5)} ${e.number.drop(5)}", fontSize = 21.sp, fontWeight = FontWeight.Bold)
                    Text(listOf(e.name, e.note, if (e.status == 1 && e.at > 0) "Contacted on " + DateFormat.getDateInstance().format(Date(e.at)) else labels.getOrElse(e.status) { "New" }).filter { it.isNotBlank() }.joinToString(", "), fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill("WhatsApp", Modifier.weight(1f), green) { chat(e) }
                        Pill("Details", Modifier.weight(1f)) { editing = e }
                    }
                }
            }
            item { Text("Created by Guruling Gaidhankar\n9822268544", Modifier.fillMaxWidth(), textAlign = TextAlign.Center, fontSize = 13.sp) }
        }
        editing?.let { Details(it) }
        if (settings) Options()
    }

    @Composable
    private fun Details(e: Entry) {
        var number by remember { mutableStateOf(e.number) }
        var name by remember { mutableStateOf(e.name) }
        var note by remember { mutableStateOf(e.note) }
        var status by remember { mutableIntStateOf(e.status) }
        var sure by remember { mutableStateOf(false) }
        AlertDialog(onDismissRequest = { editing = null }, title = { Text("Edit number") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(number, { number = it.filter(Char::isDigit).take(10) }, label = { Text("Number") })
                    OutlinedTextField(name, { name = it }, label = { Text("Name") })
                    OutlinedTextField(note, { note = it }, label = { Text("Note") })
                    Pill("Status: ${labels.getOrElse(status) { "New" }}", Modifier.fillMaxWidth()) { status = (status + 1) % 3 }
                    Pill("Save to contacts", Modifier.fillMaxWidth()) {
                        open(Intent(ContactsContract.Intents.Insert.ACTION).setType(ContactsContract.RawContacts.CONTENT_TYPE)
                            .putExtra(ContactsContract.Intents.Insert.PHONE, "+91$number")
                            .putExtra(ContactsContract.Intents.Insert.NAME, name))
                    }
                    Pill(if (sure) "Tap again to delete" else "Delete", Modifier.fillMaxWidth(), red) {
                        if (sure) { Store.remove(this@MainActivity, e.number); editing = null } else sure = true
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = number.length == 10, onClick = {
                    Store.put(this, e.copy(number = number, name = name, note = note, status = status), e.number)
                    editing = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton({ editing = null }) { Text("Cancel") } })
    }

    @Composable
    private fun Options() {
        var msg by remember { mutableStateOf(Store.prefs(this).getString("msg", "") ?: "") }
        val close = { Store.prefs(this).edit().putString("msg", msg).apply(); settings = false }
        AlertDialog(onDismissRequest = close, title = { Text("Settings") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(msg, { msg = it }, label = { Text("WhatsApp message") })
                    Pill("Export CSV", Modifier.fillMaxWidth()) { export.launch("numbers.csv") }
                    Pill("Restore list", Modifier.fillMaxWidth()) { import.launch(arrayOf("*/*")) }
                    Pill("Battery help: open app settings", Modifier.fillMaxWidth()) {
                        open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                    }
                    Text("Created by Guruling Gaidhankar\n9822268544", fontSize = 13.sp)
                }
            },
            confirmButton = { TextButton(close) { Text("Done") } })
    }
}
