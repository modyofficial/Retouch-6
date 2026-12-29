package com.mix.retouch.core

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.*

// The current edit lives on disk, so it survives Android killing the app
object Session {
    private fun file(c: Context, n: String) = File(c.filesDir, n)
    fun current(c: Context): Uri? = file(c, "session.img").takeIf { it.exists() }?.let { Uri.fromFile(it) }

    fun start(c: Context, src: Uri): Uri? = runCatching {
        listOf("session.img", "session.json", "session.bin", "session.mask").forEach { file(c, it).delete() }
        c.contentResolver.openInputStream(src)!!.use { i -> file(c, "session.img").outputStream().use { i.copyTo(it) } }
        current(c)
    }.getOrNull()

    fun save(c: Context, s: List<Any?>) {
        fun enc(v: Any?): Any = when (v) {
            null -> JSONObject.NULL
            is Float -> v.toDouble()
            is FloatArray -> JSONArray(v.map { it.toDouble() })
            is Spot -> enc(floatArrayOf(v.x, v.y, v.r, v.v))
            is Dot -> enc(floatArrayOf(v.x, v.y, v.r, v.mode.toFloat()))
            is List<*> -> JSONArray(v.map { enc(it) })
            else -> v!!
        }
        runCatching {
            val tmp = file(c, "session.tmp")
            tmp.writeText(enc(s).toString())
            tmp.renameTo(file(c, "session.json"))
        }
    }

    fun load(c: Context): List<Any?>? = runCatching {
        val a = JSONArray(file(c, "session.json").readText())
        fun f(i: Int) = a.getDouble(i).toFloat()
        fun floats(x: JSONArray) = FloatArray(x.length()) { x.getDouble(it).toFloat() }
        fun spots(i: Int) = a.getJSONArray(i).let { l ->
            List(l.length()) { val q = floats(l.getJSONArray(it)); Spot(q[0], q[1], q[2], q[3]) }
        }
        listOf<Any?>(f(0), f(1), f(2), f(3), f(4), f(5), f(6), f(7), f(8), f(9), floats(a.getJSONArray(10)),
            if (a.isNull(11)) null else a.getString(11), f(12), floats(a.getJSONArray(13)),
            spots(14).map { Dot(it.x, it.y, it.r, it.v.toInt()) }, spots(15), spots(16), f(17), f(18))
    }.getOrNull()

    fun saveMask(c: Context, m: ByteArray?) {
        if (m == null) file(c, "session.mask").delete() else file(c, "session.mask").writeBytes(m)
    }
    fun loadMask(c: Context): ByteArray? = file(c, "session.mask").takeIf { it.exists() }?.readBytes()

    // Cached AI results: coming back does not re-run the models
    fun saveAnalysis(c: Context, parts: List<ByteArray>) {
        runCatching {
            DataOutputStream(file(c, "session.bin").outputStream().buffered()).use { o ->
                parts.forEach { o.writeInt(it.size); o.write(it) }
            }
        }
    }
    fun loadAnalysis(c: Context): List<ByteArray>? = runCatching {
        DataInputStream(file(c, "session.bin").inputStream().buffered()).use { i ->
            List(8) { ByteArray(i.readInt()).also { b -> i.readFully(b) } }
        }
    }.getOrNull()
}
