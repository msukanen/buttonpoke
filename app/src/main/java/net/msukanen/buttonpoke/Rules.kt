package net.msukanen.buttonpoke

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.BatteryManager
import java.io.File
import java.util.Properties

/** One saved picture: where it was cut from, and whether to look only there or anywhere. */
data class Rule(val png: File, val x: Int, val y: Int, val anywhere: Boolean) {
    fun bitmap(): Bitmap? = BitmapFactory.decodeFile(png.path)
    private val meta get() = File(png.path.removeSuffix(".png") + ".properties")

    fun save() {
        val p = Properties()
        p["x"] = x.toString()
        p["y"] = y.toString()
        p["anywhere"] = anywhere.toString()
        meta.outputStream().use { p.store(it, null) }
    }

    fun delete() {
        meta.delete()
        png.delete()
    }

    companion object {
        private fun dir(c: Context) = File(c.filesDir, "rules").apply { mkdirs() }

        fun add(c: Context, crop: Bitmap, x: Int, y: Int) {
            val png = File(dir(c), "${System.currentTimeMillis()}.png")
            png.outputStream().use { crop.compress(Bitmap.CompressFormat.PNG, 100, it) }
            Rule(png, x, y, false).save()
        }

        fun all(c: Context): List<Rule> = dir(c).listFiles { f -> f.name.endsWith(".png") }.orEmpty()
            .sortedBy { it.name }
            .map { png ->
                val p = Properties()
                val meta = File(png.path.removeSuffix(".png") + ".properties")
                if (meta.exists()) meta.inputStream().use { p.load(it) }
                Rule(
                    png,
                    p.getProperty("x", "0").toInt(),
                    p.getProperty("y", "0").toInt(),
                    p.getProperty("anywhere", "true").toBoolean(),
                )
            }
    }
}

fun Bitmap.toImg(): Img {
    val px = IntArray(width * height)
    getPixels(px, 0, width, 0, 0, width, height)
    return Img(width, height, px)
}

object PokeSettings {
    private fun prefs(c: Context) = c.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun getScanMs(c: Context): Long = prefs(c).getLong("scan_ms", 700L).coerceIn(200L, 3000L)
    fun setScanMs(c: Context, ms: Long) = prefs(c).edit().putLong("scan_ms", ms.coerceIn(200L, 3000L)).apply()

    fun getSlowUnplugged(c: Context): Boolean = prefs(c).getBoolean("slow_unplugged", false)
    fun setSlowUnplugged(c: Context, on: Boolean) = prefs(c).edit().putBoolean("slow_unplugged", on).apply()

    fun getUnpluggedMs(c: Context): Long = prefs(c).getLong("unplugged_ms", 2000L).coerceIn(200L, 3000L)
    fun setUnpluggedMs(c: Context, ms: Long) = prefs(c).edit().putLong("unplugged_ms", ms.coerceIn(200L, 3000L)).apply()

    /** How long to wait before the next scan: the slower interval applies only while not charging, if enabled. */
    fun scanDelay(c: Context): Long {
        val charging = c.getSystemService(BatteryManager::class.java).isCharging
        return pickScanDelay(getScanMs(c), getSlowUnplugged(c), getUnpluggedMs(c), charging)
    }

    fun getMaxAttempts(c: Context): Int = prefs(c).getInt("max_attempts", 2).coerceIn(1, 10)
    fun setMaxAttempts(c: Context, attempts: Int) = prefs(c).edit().putInt("max_attempts", attempts.coerceIn(1, 10)).apply()
}


fun pickScanDelay(normalMs: Long, slowEnabled: Boolean, slowMs: Long, charging: Boolean) =
    if (slowEnabled && !charging) slowMs else normalMs
