package com.earlylike.numberlist

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import org.json.JSONArray
import org.json.JSONObject

data class Entry(val number: String, val time: Long, val contacted: Boolean = false)

object Store {
    val items = mutableStateListOf<Entry>()
    private var loaded = false
    private val pattern = Regex("""(?<!\d)(?:(?:\+|00)?91[ \-]?|0)?([6-9](?:[ \-]?\d){9})(?!\d)""")

    fun prefs(c: Context) = c.getSharedPreferences("numbers", Context.MODE_PRIVATE)

    fun load(c: Context) {
        if (loaded) return
        val a = JSONArray(prefs(c).getString("list", "[]"))
        for (i in 0 until a.length()) a.getJSONObject(i).let {
            items.add(Entry(it.getString("n"), it.getLong("t"), it.getBoolean("c")))
        }
        loaded = true
    }

    private fun save(c: Context) {
        val a = JSONArray()
        items.forEach { a.put(JSONObject().put("n", it.number).put("t", it.time).put("c", it.contacted)) }
        prefs(c).edit().putString("list", a.toString()).apply()
    }

    /** Adds every new mobile number found in the text and returns how many were added. */
    fun addFrom(c: Context, text: String): Int {
        load(c)
        val found = text.lines()
            .flatMap { line -> pattern.findAll(line).map { it.groupValues[1].filter(Char::isDigit) }.toList() }
            .distinct()
            .filter { n -> items.none { it.number == n } }
        if (found.isNotEmpty()) {
            items.addAll(0, found.map { Entry(it, System.currentTimeMillis()) })
            save(c)
        }
        return found.size
    }

    fun setContacted(c: Context, number: String, value: Boolean) {
        val i = items.indexOfFirst { it.number == number }
        if (i >= 0) { items[i] = items[i].copy(contacted = value); save(c) }
    }
}
