package com.earlylike.numberlist

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class HomeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadLang(this)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(color = Color(0xFF1E1A23), contentColor = Color.White) {
                    Column(Modifier.fillMaxSize().crystalBackground().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
                        Arrangement.spacedBy(20.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                        Text("Welcome", fontSize = 32.sp, fontWeight = FontWeight.Black)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("English", "हिन्दी", "मराठी").forEachIndexed { i, name ->
                                FilterChip(selected = lang == i, label = { Text(name) }, onClick = {
                                    lang = i
                                    Store.prefs(this@HomeActivity).edit().putInt("lang", i).apply()
                                })
                            }
                        }
                        Text("What do you want to use?")
                        Choice("Mobile Guard", "Protect your phone with a siren", GuardActivity::class.java) {
                            Text("🛡️", fontSize = 40.sp)
                        }
                        Choice("Number Capture", "Save numbers from screenshots", MainActivity::class.java) {
                            Image(painterResource(R.drawable.icon), null, Modifier.size(52.dp))
                        }
                        Text("Created by Guruling Gaidhankar\n9822268544", textAlign = TextAlign.Center, fontSize = 13.sp)
                        Text("Powered by BillKarta", color = Color(0xFF8FEFFF))
                    }
                }
            }
        }
    }

    @Composable
    private fun Choice(title: String, subtitle: String, target: Class<*>, icon: @Composable () -> Unit) {
        Column(Modifier.fillMaxWidth(0.75f).heightIn(min = 160.dp).crystal(28.dp)
            .clickable { startActivity(Intent(this, target)) }.padding(16.dp),
            Arrangement.Center, Alignment.CenterHorizontally) {
                icon()
                Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(subtitle, fontSize = 13.sp, textAlign = TextAlign.Center)
        }
    }
}
