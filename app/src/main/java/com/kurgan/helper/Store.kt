package com.kurgan.helper

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

val CATEGORIES = listOf(
    "Транспорт", "Управление фракцией", "RP-команды", "Документы", "Телефон",
    "Работа", "Общие команды", "Администрация и помощь", "Прочее"
)

class Cmd(var id: Long, var name: String, var insert: String, var desc: String, var cat: String)

/** Команды (файл commands.json), избранное и настройки. Всё хранится локально. */
object Store {
    private lateinit var app: Context
    private var ready = false
    var cmds = mutableListOf<Cmd>()
    var favs = mutableSetOf<Long>()

    val prefs: SharedPreferences get() = app.getSharedPreferences("kh", Context.MODE_PRIVATE)

    var opacity: Int
        get() = prefs.getInt("opacity", 95)
        set(v) { prefs.edit().putInt("opacity", v).apply() }
    var size: Int
        get() = prefs.getInt("size", 100)
        set(v) { prefs.edit().putInt("size", v).apply() }
    var corner: Int
        get() = prefs.getInt("corner", 1)
        set(v) { prefs.edit().putInt("corner", v).apply() }
    var autostart: Boolean
        get() = prefs.getBoolean("autostart", false)
        set(v) { prefs.edit().putBoolean("autostart", v).apply() }
    var collapse: Boolean
        get() = prefs.getBoolean("collapse", true)
        set(v) { prefs.edit().putBoolean("collapse", v).apply() }
    var fx: Float
        get() = prefs.getFloat("fx", -1f)
        set(v) { prefs.edit().putFloat("fx", v).apply() }
    var fy: Float
        get() = prefs.getFloat("fy", -1f)
        set(v) { prefs.edit().putFloat("fy", v).apply() }

    @Synchronized
    fun init(c: Context) {
        if (ready) return
        app = c.applicationContext
        val f = File(app.filesDir, "commands.json")
        cmds = try {
            if (f.exists()) parse(f.readText()) else seed()
        } catch (e: Exception) {
            seed()
        }
        if (!f.exists()) save()
        favs = (prefs.getStringSet("favs", null) ?: emptySet())
            .mapNotNull { it.toLongOrNull() }.toMutableSet()
        ready = true
    }

    fun save() {
        val a = JSONArray()
        cmds.forEach {
            a.put(JSONObject().put("i", it.id).put("n", it.name).put("s", it.insert).put("d", it.desc).put("c", it.cat))
        }
        File(app.filesDir, "commands.json").writeText(a.toString())
    }

    private fun parse(t: String): MutableList<Cmd> {
        val a = JSONArray(t)
        val l = mutableListOf<Cmd>()
        for (k in 0 until a.length()) {
            val o = a.getJSONObject(k)
            l.add(Cmd(o.getLong("i"), o.getString("n"), o.getString("s"), o.getString("d"), o.getString("c")))
        }
        return l
    }

    /** Читает assets/commands.txt: «## Категория», затем строки «/команда | /алиас - описание». */
    private fun seed(): MutableList<Cmd> {
        val out = mutableListOf<Cmd>()
        var cat = CATEGORIES.last()
        var id = 1L
        app.assets.open("commands.txt").bufferedReader(Charsets.UTF_8).useLines { lines ->
            for (raw in lines) {
                val line = raw.trim()
                if (line.isEmpty()) continue
                if (line.startsWith("## ")) { cat = line.substring(3).trim(); continue }
                val i = line.indexOf(" - ")
                val left = if (i >= 0) line.substring(0, i) else line
                val desc = if (i >= 0) line.substring(i + 3).trim() else ""
                for (n in left.split(" | ")) {
                    val nm = n.trim()
                    out.add(Cmd(id++, nm, deriveInsert(nm), desc, cat))
                }
            }
        }
        return out
    }

    /** «/lock [1/2/3]» -> «/lock», «/findhouse (2 500 ₽)» -> «/findhouse» */
    fun deriveInsert(name: String): String =
        name.trim().split(" ").first()
            .replace(Regex("\\(.*?\\)"), "")
            .replace(Regex("\\[.*?]"), "")

    fun isFav(c: Cmd) = c.id in favs

    fun toggleFav(c: Cmd) {
        if (!favs.add(c.id)) favs.remove(c.id)
        saveFavs()
    }

    private fun saveFavs() {
        prefs.edit().putStringSet("favs", favs.map { it.toString() }.toSet()).apply()
    }

    fun upsert(c: Cmd) {
        if (c.id == 0L) {
            c.id = (cmds.maxOfOrNull { it.id } ?: 0L) + 1
            cmds.add(c)
        }
        save()
    }

    fun remove(c: Cmd) {
        cmds.remove(c)
        favs.remove(c.id)
        saveFavs()
        save()
    }

    fun reset() {
        cmds = seed()
        favs.clear()
        saveFavs()
        save()
    }
}
