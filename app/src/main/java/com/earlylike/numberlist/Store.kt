package com.earlylike.numberlist

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import org.json.JSONArray
import org.json.JSONObject

data class Entry(val number: String, val time: Long, val status: Int = 0,
    val name: String = "", val note: String = "")

object Store {
    val items = mutableStateListOf<Entry>()
    private var loaded = false
    private val pattern = Regex("""(?<!\d)(?:(?:\+|00)?91[ \-]?|0)?([6-9](?:[ \-]?\d){9})(?!\d)""")

    fun prefs(c: Context) = c.getSharedPreferences("numbers", Context.MODE_PRIVATE)

    fun load(c: Context) {
        if (loaded) return
        val a = JSONArray(prefs(c).getString("list", "[]"))
        for (i in 0 until a.length()) a.getJSONObject(i).let {
            items.add(Entry(it.getString("n"), it.getLong("t"), it.optInt("s"), it.optString("name"), it.optString("note")))
        }
        loaded = true
    }

    private fun save(c: Context) {
        val a = JSONArray()
        items.forEach { a.put(JSONObject().put("n", it.number).put("t", it.time).put("s", it.status).put("name", it.name).put("note", it.note)) }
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

    fun put(c: Context, e: Entry, old: String = e.number) {
        items.removeAll { it.number == e.number && it.number != old }
        val i = items.indexOfFirst { it.number == old }
        if (i >= 0) items[i] = e else items.add(e)
        save(c)
    }

    fun remove(c: Context, number: String) { items.removeAll { it.number == number }; save(c) }

    private fun q(s: String) = "\"" + s.replace("\"", "\"\"").replace("\n", " ") + "\""

    fun csv() = "number,name,note,status,time\n" +
        items.joinToString("\n") { "${it.number},${q(it.name)},${q(it.note)},${it.status},${it.time}" }

    fun importCsv(c: Context, text: String) {
        val cell = Regex("(?:^|,)(?:\"((?:[^\"]|\"\")*)\"|([^,]*))")
        text.lines().drop(1).forEach { line ->
            val v = cell.findAll(line).map { m -> m.groups[1]?.value?.replace("\"\"", "\"") ?: m.groupValues[2] }.toList()
            if (v.size >= 5 && v[0].length == 10 && items.none { it.number == v[0] })
                items.add(Entry(v[0], v[4].trim().toLongOrNull() ?: 0, v[3].toIntOrNull() ?: 0, v[1], v[2]))
        }
        save(c)
    }
}
