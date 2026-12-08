package com.kisisel.kalkan

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Kalıcı ayarlar. */
object Ayarlar {
    private fun p(c: Context) = c.getSharedPreferences("ayarlar", Context.MODE_PRIVATE)
    fun korumaAcik(c: Context) = p(c).getBoolean("koruma_acik", false)
    fun korumaAyarla(c: Context, acik: Boolean) = p(c).edit().putBoolean("koruma_acik", acik).apply()
}

/** Uyarı geçmişi (son 100 kayıt). */
object Kayit {
    private const val MAKS = 100

    @Synchronized
    fun ekle(c: Context, mesaj: String) {
        val p = c.getSharedPreferences("kayit", Context.MODE_PRIVATE)
        val eski = JSONArray(p.getString("liste", "[]"))
        eski.put(JSONObject().put("t", System.currentTimeMillis()).put("m", mesaj))
        val yeni = JSONArray()
        for (i in maxOf(0, eski.length() - MAKS) until eski.length()) yeni.put(eski.get(i))
        p.edit().putString("liste", yeni.toString()).apply()
    }

    /** En yeniden eskiye (zaman, mesaj). */
    @Synchronized
    fun liste(c: Context): List<Pair<Long, String>> {
        val a = JSONArray(c.getSharedPreferences("kayit", Context.MODE_PRIVATE).getString("liste", "[]"))
        return (0 until a.length()).map { a.getJSONObject(it) }
            .map { it.getLong("t") to it.getString("m") }
            .reversed()
    }
}
