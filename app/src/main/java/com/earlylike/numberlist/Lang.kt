package com.earlylike.numberlist

import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit

var lang by mutableIntStateOf(0)

private val words = mapOf(
    "Welcome" to listOf("स्वागत है", "स्वागत आहे"),
    "What do you want to use?" to listOf("आप क्या इस्तेमाल करना चाहते हैं?", "तुम्हाला काय वापरायचे आहे?"),
    "Protect your phone with a siren" to listOf("सायरन से फ़ोन की सुरक्षा", "सायरनने फोनचे संरक्षण"),
    "Save numbers from screenshots" to listOf("स्क्रीनशॉट से नंबर सेव करें", "स्क्रीनशॉटमधून नंबर सेव्ह करा"),
    "Tap Start, press power, put the phone down" to listOf("Start दबाएँ, पावर बटन दबाएँ, फ़ोन रख दें", "Start दाबा, पॉवर बटण दाबा, फोन खाली ठेवा"),
    "Auto start is on: charge, screen off, keep still" to listOf("ऑटो स्टार्ट चालू: चार्ज करें, स्क्रीन बंद, फ़ोन न हिलाएँ", "ऑटो स्टार्ट चालू: चार्ज करा, स्क्रीन बंद, फोन हलवू नका"),
    "Turns on again when flat, still and screen off" to listOf("सीधा, स्थिर और स्क्रीन बंद होने पर फिर चालू होगा", "सपाट, स्थिर आणि स्क्रीन बंद असल्यावर पुन्हा चालू होईल"),
    "Screen off and phone down: then 3 beeps" to listOf("स्क्रीन बंद कर फ़ोन रखें, फिर 3 बीप", "स्क्रीन बंद करून फोन ठेवा, मग 3 बीप"),
    "Connect the charger. Guard is NOT on yet." to listOf("चार्जर लगाएँ। गार्ड अभी चालू नहीं है।", "चार्जर लावा. गार्ड अजून चालू नाही."),
    "Guard is on" to listOf("गार्ड चालू है", "गार्ड चालू आहे"),
    "Enter PIN or use fingerprint now!" to listOf("अभी PIN डालें या फ़िंगरप्रिंट लगाएँ!", "आत्ता PIN टाका किंवा फिंगरप्रिंट वापरा!"),
    "Alarm! Enter PIN to stop" to listOf("अलार्म! बंद करने के लिए PIN डालें", "अलार्म! बंद करण्यासाठी PIN टाका"),
    "On a call, guard is paused" to listOf("कॉल जारी है, गार्ड रुका है", "कॉल सुरू आहे, गार्ड थांबला आहे"),
    "Set your PIN" to listOf("अपना PIN बनाएँ", "तुमचा PIN तयार करा"),
    "Confirm PIN" to listOf("PIN दोबारा डालें", "PIN पुन्हा टाका"),
    "Step 1 of 2: enter 4 digits" to listOf("चरण 1: 4 अंक डालें", "पायरी 1: 4 अंक टाका"),
    "Step 2 of 2: enter it again" to listOf("चरण 2: फिर से डालें", "पायरी 2: पुन्हा टाका"),
    "OK" to listOf("ठीक", "ठीक"),
    "Next" to listOf("आगे", "पुढे"),
    "Save PIN" to listOf("PIN सेव करें", "PIN सेव्ह करा"),
    "Use fingerprint" to listOf("फ़िंगरप्रिंट लगाएँ", "फिंगरप्रिंट वापरा"),
    "Forgot PIN?" to listOf("PIN भूल गए?", "PIN विसरलात?"),
    "Wrong PIN" to listOf("गलत PIN", "चुकीचा PIN"),
    "PINs do not match. Try again." to listOf("PIN मेल नहीं खाते। फिर कोशिश करें।", "PIN जुळत नाहीत. पुन्हा प्रयत्न करा."),
    "First set a screen lock on your phone" to listOf("पहले फ़ोन में स्क्रीन लॉक लगाएँ", "आधी फोनला स्क्रीन लॉक लावा"),
    "Start" to listOf("शुरू", "सुरू"),
    "Stop" to listOf("बंद", "बंद"),
    "How to use" to listOf("कैसे इस्तेमाल करें", "कसे वापरावे"),
    "Settings" to listOf("सेटिंग्स", "सेटिंग्ज"),
    "Done" to listOf("हो गया", "झाले"),
    "Powered by " to listOf("द्वारा संचालित: ", "सौजन्य: "),
    "Del" to listOf("मिटाएँ", "पुसा"),
    "Auto start while charging" to listOf("चार्जिंग पर अपने आप चालू", "चार्जिंग करताना आपोआप चालू"),
    "Still time before auto start" to listOf("ऑटो स्टार्ट से पहले स्थिर समय", "ऑटो स्टार्टपूर्वी स्थिर वेळ"),
    "Work without charger" to listOf("बिना चार्जर के चलाएँ", "चार्जरशिवाय चालवा"),
    "Allow calls without PIN" to listOf("बिना PIN कॉल की अनुमति", "PIN शिवाय कॉलला परवानगी"),
    "Battery full chime" to listOf("बैटरी फुल की आवाज़", "बॅटरी फुल झाल्यावर आवाज"),
    "Turn on again automatically" to listOf("अपने आप फिर चालू करें", "आपोआप पुन्हा चालू करा"),
    "Still time after Start" to listOf("Start के बाद स्थिर समय", "Start नंतर स्थिर वेळ"),
    "Still time to turn on again" to listOf("फिर चालू होने का स्थिर समय", "पुन्हा चालू होण्याची स्थिर वेळ"),
    "Silent time after pickup" to listOf("उठाने के बाद शांत समय", "उचलल्यानंतरची शांत वेळ"),
    "POWER" to listOf("पावर बटन दबाएँ\n\nफिर फ़ोन रख दें", "पॉवर बटण दाबा\n\nमग फोन खाली ठेवा"),
    "New" to listOf("नया", "नवीन"),
    "Contacted" to listOf("संपर्क किया", "संपर्क केला"),
    "Not interested" to listOf("रुचि नहीं", "रस नाही"),
    "Contacted on" to listOf("संपर्क तारीख", "संपर्क तारीख"),
    "Today" to listOf("आज", "आज"),
    "Total" to listOf("कुल", "एकूण"),
    "Allow all photos" to listOf("सभी फ़ोटो की अनुमति दें", "सर्व फोटोंना परवानगी द्या"),
    "Scan image" to listOf("इमेज स्कैन करें", "इमेज स्कॅन करा"),
    "Search number, name or note" to listOf("नंबर, नाम या नोट खोजें", "नंबर, नाव किंवा नोट शोधा"),
    "Details" to listOf("विवरण", "तपशील"),
    "Edit number" to listOf("नंबर बदलें", "नंबर बदला"),
    "Number" to listOf("नंबर", "नंबर"),
    "Name" to listOf("नाम", "नाव"),
    "Note" to listOf("नोट", "नोट"),
    "Status" to listOf("स्थिति", "स्थिती"),
    "Save to contacts" to listOf("कॉन्टैक्ट में सेव करें", "कॉन्टॅक्टमध्ये सेव्ह करा"),
    "Delete" to listOf("हटाएँ", "हटवा"),
    "Tap again to delete" to listOf("हटाने के लिए फिर दबाएँ", "हटवण्यासाठी पुन्हा दाबा"),
    "Save" to listOf("सेव करें", "सेव्ह करा"),
    "Cancel" to listOf("रद्द करें", "रद्द करा"),
    "WhatsApp message" to listOf("WhatsApp संदेश", "WhatsApp संदेश"),
    "Export CSV" to listOf("CSV निकालें", "CSV काढा"),
    "Restore list" to listOf("सूची वापस लाएँ", "यादी परत आणा"),
    "Battery help: open app settings" to listOf("बैटरी मदद: ऐप सेटिंग खोलें", "बॅटरी मदत: ॲप सेटिंग उघडा"),
    "Exported" to listOf("निकाल दिया", "काढले"),
    "Imported" to listOf("वापस आ गया", "परत आणले"),
    "Could not export" to listOf("निकाल नहीं सके", "काढता आले नाही"),
    "Could not import" to listOf("वापस नहीं ला सके", "परत आणता आले नाही"),
    "Could not open image" to listOf("इमेज नहीं खुली", "इमेज उघडली नाही"),
    "Could not read image" to listOf("इमेज नहीं पढ़ी गई", "इमेज वाचता आली नाही"),
    "No app can open this" to listOf("इसे खोलने वाला ऐप नहीं है", "हे उघडणारे ॲप नाही"),
    "HELP" to listOf("यह आपके फ़ोन की सुरक्षा करने वाला अलार्म है।\n\n1. 4 अंकों का PIN बनाएँ।\n2. Start दबाएँ, पावर बटन दबाएँ और फ़ोन रख दें।\n3. 3 बीप के बाद गार्ड चालू है।\n4. फ़ोन उठाने पर PIN या फ़िंगरप्रिंट लगाएँ, वरना सायरन बजेगा।\n\nफ़ोन बंद करने से अलार्म बंद हो जाता है।", "हा तुमच्या फोनचे संरक्षण करणारा अलार्म आहे.\n\n1. 4 अंकी PIN तयार करा.\n2. Start दाबा, पॉवर बटण दाबा आणि फोन खाली ठेवा.\n3. 3 बीपनंतर गार्ड चालू होतो.\n4. फोन उचलल्यास PIN किंवा फिंगरप्रिंट वापरा, नाहीतर सायरन वाजेल.\n\nफोन बंद केल्यास अलार्म थांबतो."))

fun tr(s: String): String = if (lang == 0) when (s) {
    "Battery full chime" -> "Battery full voice"
    "HELP" -> "An alarm that protects your phone.\n\n1. Set a 4 digit PIN.\n2. Tap Start, press power and put the phone down.\n3. After 3 beeps the guard is on.\n4. If picked up, use PIN or fingerprint, or the siren starts.\n\nSwitching the phone off stops the alarm."
    "POWER" -> "Press the power button\n\nThen put the phone down"
    else -> s
} else words[s]?.get(lang - 1) ?: s

fun loadLang(c: Context) { lang = Store.prefs(c).getInt("lang", 0) }

/** Used in place of Material's Text in this package, so every label is translated. */
@Composable
fun Text(text: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified, fontWeight: FontWeight? = null, textAlign: TextAlign? = null) {
    androidx.compose.material3.Text(tr(text), modifier, color = color, fontSize = fontSize,
        fontWeight = fontWeight, textAlign = textAlign)
}
