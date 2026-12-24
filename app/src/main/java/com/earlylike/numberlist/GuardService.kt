package com.earlylike.numberlist

import android.accessibilityservice.AccessibilityService
import android.app.*
import android.content.*
import android.hardware.*
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.*
import android.os.*
import android.view.accessibility.AccessibilityEvent
import androidx.compose.runtime.*
import kotlin.math.*

enum class Guard { OFF, SETTLING, ARMED, WARNING, SIREN, CALL }

class LockService : AccessibilityService() {
    companion object { var instance: LockService? = null }
    override fun onServiceConnected() { instance = this }
    override fun onUnbind(intent: Intent?): Boolean { instance = null; return super.onUnbind(intent) }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
}

class GuardService : Service(), SensorEventListener {
    companion object { var state by mutableStateOf(Guard.OFF); var charging by mutableStateOf(true) }

    private val handler = Handler(Looper.getMainLooper())
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private var wake: PowerManager.WakeLock? = null
    private var ref: FloatArray? = null
    private var stillSince = 0L
    private var warnedAt = 0L
    private var siren: AudioTrack? = null
    private var beep: ToneGenerator? = null
    private var ticks = 0
    private var near = false
    private var full = false
    private var offAt = 0L
    private val chime by lazy { ToneGenerator(AudioManager.STREAM_NOTIFICATION, 100) }
    private fun pocket() = Store.prefs(this).getBoolean("pocket", false)

    private val unlocked = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (state in listOf(Guard.ARMED, Guard.WARNING, Guard.SIREN) && getSystemService(KeyguardManager::class.java).isDeviceSecure) stopSelf()
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            check()
            handler.postDelayed(this, 300)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("guard", "Charge Guard", NotificationManager.IMPORTANCE_LOW))
        startForeground(3, Notification.Builder(this, "guard").setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("Charge Guard is on")
            .setContentIntent(PendingIntent.getActivity(this, 1, Intent(this, GuardActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .build())
        wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "numbercapture:guard")
        wake?.acquire()
        val sensors = getSystemService(SensorManager::class.java)
        sensors.registerListener(this, sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER), SensorManager.SENSOR_DELAY_UI)
        registerReceiver(unlocked, IntentFilter(Intent.ACTION_USER_PRESENT))
        sensors.getDefaultSensor(Sensor.TYPE_PROXIMITY)?.let { sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_UI) }
        val at = Store.prefs(this).getInt("off", -1)
        if (at >= 0) offAt = java.util.Calendar.getInstance().run {
            set(java.util.Calendar.HOUR_OF_DAY, at / 60); set(java.util.Calendar.MINUTE, at % 60); set(java.util.Calendar.SECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(java.util.Calendar.DATE, 1)
            timeInMillis
        }
        state = Guard.SETTLING
        stillSince = SystemClock.elapsedRealtime()
        handler.post(tick)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.getBooleanExtra("test", false) == true && state != Guard.SIREN) alarm()
        return START_STICKY
    }

    private fun plugged() = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        ?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0

    private fun settle() { state = Guard.SETTLING; ref = null; stillSince = SystemClock.elapsedRealtime() }

    private fun check() {
        val now = SystemClock.elapsedRealtime()
        val call = audio.mode != AudioManager.MODE_NORMAL && Store.prefs(this).getBoolean("calls", true)
        charging = if (pocket()) near else plugged() || Store.prefs(this).getBoolean("nocharger", false)
        battery()
        if (offAt > 0 && System.currentTimeMillis() >= offAt && state != Guard.WARNING && state != Guard.SIREN) stopSelf()
        when (state) {
            Guard.SETTLING -> if (call) state = Guard.CALL
                else if (!charging) stillSince = now
                else if (now - stillSince > 5000) {
                    state = Guard.ARMED
                    chime.startTone(ToneGenerator.TONE_PROP_ACK, 300)
                }
            Guard.ARMED -> if (call) state = Guard.CALL else if (!charging) warn(if (pocket()) "Taken from pocket" else "Charger removed")
            Guard.CALL -> if (!call) settle()
            Guard.WARNING -> if (now - warnedAt >= 4000) alarm()
                else beep?.startTone(ToneGenerator.TONE_PROP_BEEP, 150)
            Guard.SIREN -> {
                audio.setStreamVolume(AudioManager.STREAM_ALARM, audio.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)
                ticks++
                torch(ticks % 2 == 0)
            }
            Guard.OFF -> {}
        }
    }

    override fun onSensorChanged(e: SensorEvent) {
        if (e.sensor.type == Sensor.TYPE_PROXIMITY) { near = e.values[0] < minOf(e.sensor.maximumRange, 5f); return }
        if (pocket()) return
        val base = ref ?: e.values.clone().also { ref = it }
        val moved = sqrt((0..2).sumOf { (e.values[it] - base[it]).toDouble().pow(2) })
        if (state == Guard.SETTLING && moved > 0.6) { ref = e.values.clone(); stillSince = SystemClock.elapsedRealtime() }
        if (state == Guard.ARMED && moved > floatArrayOf(2.5f, 1.3f, 0.7f)[Store.prefs(this).getInt("level", 1)] && audio.mode == AudioManager.MODE_NORMAL) warn("Phone moved")
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun show() = runCatching {
        startActivity(Intent(this, GuardActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun battery() {
        if (!plugged()) { full = false; return }
        val status = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_STATUS, 0)
        if (full || status != BatteryManager.BATTERY_STATUS_FULL || !Store.prefs(this).getBoolean("full", true)) return
        full = true
        repeat(3) { handler.postDelayed({ chime.startTone(ToneGenerator.TONE_PROP_ACK, 500) }, it * 1200L) }
        getSystemService(NotificationManager::class.java).notify(4, Notification.Builder(this, "guard")
            .setSmallIcon(android.R.drawable.ic_lock_idle_charging).setContentTitle("Battery full, remove the charger").build())
    }

    private fun warn(reason: String) {
        val p = Store.prefs(this)
        val line = java.text.DateFormat.getDateTimeInstance().format(java.util.Date()) + "  " + reason
        p.edit().putString("history", (listOf(line) + p.getString("history", "")!!.lines()).take(30).joinToString("\n")).apply()
        state = Guard.WARNING
        warnedAt = SystemClock.elapsedRealtime()
        beep = ToneGenerator(AudioManager.STREAM_ALARM, 100)
        show()
    }

    private fun alarm() {
        state = Guard.SIREN
        val rate = 22050
        var phase = 0.0
        val wave = ShortArray(rate) { i ->
            phase += 2 * PI * (700 + 1100 * (1 - abs(2.0 * i / rate - 1))) / rate
            if (sin(phase) > 0) 32000 else -32000
        }
        siren = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(rate * 2).build().apply {
                write(wave, 0, wave.size); setLoopPoints(0, wave.size, -1); play()
            }
        getSystemService(Vibrator::class.java).vibrate(VibrationEffect.createWaveform(longArrayOf(0, 500, 200), 0))
        show()
    }

    private fun torch(on: Boolean) {
        runCatching {
            val cameras = getSystemService(CameraManager::class.java)
            val id = cameras.cameraIdList.first {
                cameras.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
            cameras.setTorchMode(id, on)
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        chime.release()
        getSystemService(SensorManager::class.java).unregisterListener(this)
        unregisterReceiver(unlocked)
        siren?.release(); beep?.release(); torch(false)
        getSystemService(Vibrator::class.java).cancel()
        wake?.release()
        state = Guard.OFF
        super.onDestroy()
    }
}
