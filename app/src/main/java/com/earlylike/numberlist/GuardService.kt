package com.earlylike.numberlist

import android.app.*
import android.content.*
import android.hardware.*
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.*
import android.os.*
import androidx.compose.runtime.*
import kotlin.math.*

enum class Guard { OFF, WAITING, SETTLING, ARMED, WARNING, SIREN, CALL }

class GuardService : Service(), SensorEventListener {
    companion object { var state by mutableStateOf(Guard.OFF); var charging by mutableStateOf(true); var prompt by mutableStateOf(false); var again by mutableStateOf(false) }

    private val handler = Handler(Looper.getMainLooper())
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private var wake: PowerManager.WakeLock? = null
    private var ref: FloatArray? = null
    private var stillSince = 0L
    private var warnedAt = 0L
    private var siren: MediaPlayer? = null
    private var wasPlugged = false
    private var byMotion = false
    private var testing = false
    private var z = 0f
    private var beeped = false
    private var calmRef = floatArrayOf(0f, 0f, 0f)
    private var calmSince = 0L
    private var bluetooth: MediaPlayer? = null
    private var musicVolume = -1
    private var beep: ToneGenerator? = null
    private var ticks = 0
    private var full = false
    private var voice: MediaPlayer? = null
    private val chime by lazy { ToneGenerator(AudioManager.STREAM_NOTIFICATION, 100) }

    private val unlocked = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (state in listOf(Guard.ARMED, Guard.WARNING, Guard.SIREN) && getSystemService(KeyguardManager::class.java).isDeviceSecure) verified()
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
            .createNotificationChannel(NotificationChannel("guard", "Mobile Guard", NotificationManager.IMPORTANCE_LOW))
        startForeground(3, Notification.Builder(this, "guard").setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("Mobile Guard is on")
            .setContentIntent(PendingIntent.getActivity(this, 1, Intent(this, GuardActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .build())
        wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "numbercapture:guard")
        wake?.acquire()
        val sensors = getSystemService(SensorManager::class.java)
        sensors.registerListener(this, sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER), SensorManager.SENSOR_DELAY_UI)
        registerReceiver(unlocked, IntentFilter(Intent.ACTION_USER_PRESENT))
        again = false
        wake?.setReferenceCounted(false)
        state = if (auto()) Guard.WAITING else Guard.SETTLING
        stillSince = SystemClock.elapsedRealtime()
        handler.post(tick)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.getBooleanExtra("start", false) == true) { again = false; settle() }
        if (intent?.getBooleanExtra("verified", false) == true) verified()
        if (intent?.getBooleanExtra("test", false) == true && state != Guard.SIREN) { testing = true; alarm() }
        return START_STICKY
    }

    private fun plugged() = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        ?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0

    private fun secs(key: String, default: Int) = Store.prefs(this).getInt(key, default)

    private fun auto() = Store.prefs(this).getBoolean("auto", false)

    private fun arm() {
        state = Guard.ARMED
        wasPlugged = plugged()
        val beeper = ToneGenerator(AudioManager.STREAM_ALARM, 100)
        repeat(3) { handler.postDelayed({ beeper.startTone(ToneGenerator.TONE_PROP_BEEP, 200) }, it * 500L) }
        handler.postDelayed({ beeper.release() }, 2000)
    }

    private fun settle() { state = Guard.SETTLING; ref = null; stillSince = SystemClock.elapsedRealtime() }

    private fun check() {
        val now = SystemClock.elapsedRealtime()
        val call = audio.mode != AudioManager.MODE_NORMAL && Store.prefs(this).getBoolean("calls", true)
        charging = plugged() || Store.prefs(this).getBoolean("nocharger", true)
        battery()
        // While only waiting for a charger, let the phone sleep.
        if (state == Guard.WAITING && !plugged()) { if (wake?.isHeld == true) wake?.release() }
        else if (wake?.isHeld == false) wake?.acquire()
        when (state) {
            Guard.WAITING -> if (!plugged() || audio.mode != AudioManager.MODE_NORMAL ||
                    getSystemService(PowerManager::class.java).isInteractive) stillSince = now
                else if (now - stillSince > 1000L * secs("tAuto", 10)) arm()
            Guard.SETTLING -> if (call) state = Guard.CALL
                else if (!charging || getSystemService(PowerManager::class.java).isInteractive) stillSince = now
                else if (again && abs(z) < 9f) stillSince = now
                else if (now - stillSince > 1000L * (if (again) secs("tAgain", 10) else secs("tStart", 3))) {
                    arm()
                }
            Guard.ARMED -> if (call) state = Guard.CALL else if (!charging || (wasPlugged && !plugged())) { byMotion = false; warn() }
            Guard.CALL -> if (!call) settle()
            Guard.WARNING -> if (!beeped && now - warnedAt >= 1000L * secs("tSilent", 4)) {
                    // Put back: moved only, now lying flat and still. Cancel without a sound.
                    val unplugged = wasPlugged && !plugged()
                    if (byMotion && !unplugged && now - calmSince >= 1000 && abs(calmRef[2]) > 9f) {
                        getSystemService(NotificationManager::class.java).cancel(5)
                        ref = null
                        state = Guard.ARMED
                    } else {
                        beeped = true
                        prompt = true
                        show()
                        repeat(3) { handler.postDelayed({ if (state == Guard.WARNING) beep?.startTone(ToneGenerator.TONE_PROP_BEEP, 200) }, it * 500L) }
                    }
                } else if (beeped && now - warnedAt >= 1000L * secs("tSilent", 4) + 1500) alarm()
            Guard.SIREN -> {
                audio.setStreamVolume(AudioManager.STREAM_ALARM, audio.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)
                if (bluetooth != null) audio.setStreamVolume(AudioManager.STREAM_MUSIC, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC), 0)
                ticks++
                torch(ticks % 2 == 0)
            }
            Guard.OFF -> {}
        }
    }

    override fun onSensorChanged(e: SensorEvent) {
        z = e.values[2]
        if (state == Guard.WARNING && sqrt((0..2).sumOf { (e.values[it] - calmRef[it]).toDouble().pow(2) }) > 0.4) {
            calmRef = e.values.clone()
            calmSince = SystemClock.elapsedRealtime()
        }
        val base = ref ?: e.values.clone().also { ref = it }
        val moved = sqrt((0..2).sumOf { (e.values[it] - base[it]).toDouble().pow(2) })
        if ((state == Guard.SETTLING || state == Guard.WAITING) && moved > 0.4) { ref = e.values.clone(); stillSince = SystemClock.elapsedRealtime() }
        if (state == Guard.ARMED && moved > 1.3 && audio.mode == AudioManager.MODE_NORMAL) { byMotion = true; calmRef = e.values.clone(); calmSince = SystemClock.elapsedRealtime(); warn() }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun battery() {
        if (!plugged()) { full = false; return }
        val status = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_STATUS, 0)
        if (full || status != BatteryManager.BATTERY_STATUS_FULL || !Store.prefs(this).getBoolean("full", true)) return
        full = true
        // The voice matches the app language. Notification usage keeps it quiet on silent mode.
        val clip = intArrayOf(R.raw.full_english, R.raw.full_hindi, R.raw.full_marathi)[Store.prefs(this).getInt("lang", 0)]
        voice?.release()
        voice = MediaPlayer.create(this, clip, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build(),
            audio.generateAudioSessionId())?.apply { start() }
        getSystemService(NotificationManager::class.java).notify(4, Notification.Builder(this, "guard")
            .setSmallIcon(android.R.drawable.ic_lock_idle_charging).setContentTitle(listOf("Battery full, remove the charger", "बैटरी फुल है, चार्जर निकालें", "बॅटरी फुल झाली, चार्जर काढा")[Store.prefs(this).getInt("lang", 0)]).build())
    }

    private fun show() {
        val open = Intent(this, GuardActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("alarm", true)
        val pending = PendingIntent.getActivity(this, 5, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("alarm", "Alarm screen", NotificationManager.IMPORTANCE_HIGH))
        manager.cancel(5)
        manager.notify(5, Notification.Builder(this, "alarm").setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("Mobile Guard: tap to stop").setCategory(Notification.CATEGORY_ALARM)
            .setContentIntent(pending).setFullScreenIntent(pending, true).build())
        runCatching { startActivity(open) }
        handler.postDelayed({ wakeScreen() }, 500)
    }

    /** Switches the screen on for a few seconds, so the PIN or fingerprint can be used. */
    @Suppress("DEPRECATION")
    private fun wakeScreen() {
        getSystemService(PowerManager::class.java).newWakeLock(
            PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "numbercapture:screen").acquire(1000L * secs("tSilent", 4) + 4000)
    }

    /** The owner unlocked: stop the noise, then wait to turn on again unless that is switched off. */
    private fun verified() {
        if (testing || (!auto() && !Store.prefs(this).getBoolean("again", false))) { stopSelf(); return }
        handler.removeCallbacksAndMessages(null)
        siren?.release(); siren = null
        bluetooth?.release(); bluetooth = null
        if (musicVolume >= 0) audio.setStreamVolume(AudioManager.STREAM_MUSIC, musicVolume, 0)
        musicVolume = -1
        torch(false)
        getSystemService(Vibrator::class.java).cancel()
        getSystemService(NotificationManager::class.java).cancel(5)
        prompt = false
        again = true
        settle()
        if (auto()) { again = false; state = Guard.WAITING }
        handler.post(tick)
    }

    private fun warn() {
        state = Guard.WARNING
        warnedAt = SystemClock.elapsedRealtime()
        beeped = false
        prompt = false
        beep?.release()
        beep = ToneGenerator(AudioManager.STREAM_ALARM, 100)
        wakeScreen()
    }

    private fun alarm() {
        state = Guard.SIREN
        audio.setStreamVolume(AudioManager.STREAM_ALARM, audio.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)
        siren = player(AudioAttributes.USAGE_ALARM, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)
        if (audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }) {
            musicVolume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC), 0)
            bluetooth = player(AudioAttributes.USAGE_MEDIA, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
        }
        getSystemService(Vibrator::class.java).vibrate(VibrationEffect.createWaveform(longArrayOf(0, 500, 200), 0))
        show()
    }

    /** A looping copy of the siren, sent to one kind of output. */
    private fun player(usage: Int, device: Int) = MediaPlayer.create(this, R.raw.siren,
        AudioAttributes.Builder().setUsage(usage).build(), audio.generateAudioSessionId())?.apply {
        if (Build.VERSION.SDK_INT >= 28)
            setPreferredDevice(audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.type == device })
        isLooping = true
        start()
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
        voice?.release()
        getSystemService(SensorManager::class.java).unregisterListener(this)
        unregisterReceiver(unlocked)
        siren?.release(); bluetooth?.release(); beep?.release(); torch(false)
        getSystemService(Vibrator::class.java).cancel()
        if (wake?.isHeld == true) wake?.release()
        if (musicVolume >= 0) audio.setStreamVolume(AudioManager.STREAM_MUSIC, musicVolume, 0)
        getSystemService(NotificationManager::class.java).cancel(5)
        state = Guard.OFF
        super.onDestroy()
    }
}
