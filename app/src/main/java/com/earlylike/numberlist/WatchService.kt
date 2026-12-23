package com.earlylike.numberlist

import android.app.*
import android.content.ContentUris
import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.*
import android.provider.MediaStore
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

class WatchService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val reader by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    private val done = mutableSetOf<Long>()
    private val scan = Runnable { scanNew() }
    private val observer = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) = scanSoon()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("watch", "Watching", NotificationManager.IMPORTANCE_LOW))
        manager.createNotificationChannel(NotificationChannel("found", "New numbers", NotificationManager.IMPORTANCE_DEFAULT))
        startForeground(1, note("watch", "Watching for screenshots"))
        val p = Store.prefs(this)
        if (!p.contains("since")) p.edit().putLong("since", System.currentTimeMillis() / 1000).apply()
        contentResolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, observer)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        scanSoon()
        return START_STICKY
    }

    override fun onDestroy() {
        contentResolver.unregisterContentObserver(observer)
        handler.removeCallbacks(scan)
        super.onDestroy()
    }

    private fun scanSoon() {
        handler.removeCallbacks(scan)
        handler.postDelayed(scan, 1500)
    }

    private fun note(channel: String, title: String): Notification =
        Notification.Builder(this, channel)
            .setSmallIcon(android.R.drawable.ic_menu_call)
            .setContentTitle(title)
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .setAutoCancel(true)
            .build()

    private fun scanNew() {
        val p = Store.prefs(this)
        val since = p.getLong("since", 0)
        val columns = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DATE_ADDED, MediaStore.Images.Media.DATA)
        runCatching {
            contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, columns,
                "${MediaStore.Images.Media.DATE_ADDED} >= ?", arrayOf("$since"),
                "${MediaStore.Images.Media.DATE_ADDED} ASC")?.use {
                while (it.moveToNext()) {
                    val id = it.getLong(0)
                    if (it.getString(2)?.contains("screenshot", true) == true && done.add(id))
                        read(id, it.getLong(1), ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id))
                }
            }
        }
    }

    private fun read(id: Long, added: Long, uri: Uri) {
        runCatching { InputImage.fromFilePath(this, uri) }.onFailure { done.remove(id) }.onSuccess { image ->
            reader.process(image).addOnSuccessListener { result ->
                val n = Store.addFrom(this, result.text)
                val p = Store.prefs(this)
                p.edit().putLong("since", maxOf(added, p.getLong("since", 0))).apply()
                if (n > 0) getSystemService(NotificationManager::class.java)
                    .notify(2, note("found", if (n == 1) "1 new number saved" else "$n new numbers saved"))
            }.addOnFailureListener { done.remove(id) }
        }
    }
}
