package com.kisisel.kalkan.tarama

import android.content.Context
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/**
 * Bilinen zararlı yazılımların SHA-256 imzaları.
 * - assets/zararli_hashler.txt : uygulamayla gelen başlangıç listesi
 * - filesDir/imzalar.txt       : internetten / dosyadan eklenenler
 */
object HashVeritabani {

    /** MalwareBazaar'ın son 48 saatte eklenen örneklerinin SHA-256 listesi (düz metin). */
    private const val GUNCELLEME_ADRESI = "https://bazaar.abuse.ch/export/txt/sha256/recent/"

    private val hashler = HashSet<String>()

    @Volatile
    private var hazir = false

    val boyut: Int
        get() = synchronized(this) { hashler.size }

    private fun dosya(ctx: Context) = File(ctx.filesDir, "imzalar.txt")

    fun hazirla(ctx: Context) {
        if (hazir) return
        synchronized(this) {
            if (hazir) return
            ctx.assets.open("zararli_hashler.txt").use { satirlariOku(it) { h -> hashler.add(h) } }
            val f = dosya(ctx)
            if (f.exists()) f.inputStream().use { satirlariOku(it) { h -> hashler.add(h) } }
            hazir = true
        }
    }

    fun iceriyor(hash: String): Boolean = synchronized(this) { hashler.contains(hash.lowercase()) }

    /** Düz metin ya da ZIP içindeki hash listesini ekler. Eklenen yeni imza sayısını döndürür. */
    fun disaridanEkle(ctx: Context, girdi: InputStream): Int {
        hazirla(ctx)
        val okunan = ArrayList<String>()
        acilmis(girdi).use { s -> satirlariOku(s) { okunan.add(it) } }

        val yeni = ArrayList<String>()
        synchronized(this) {
            okunan.forEach { if (hashler.add(it)) yeni.add(it) }
        }
        if (yeni.isNotEmpty()) {
            FileOutputStream(dosya(ctx), true).bufferedWriter().use { w ->
                yeni.forEach { w.write(it); w.newLine() }
            }
        }
        return yeni.size
    }

    fun internettenGuncelle(ctx: Context): Int {
        val baglanti = URL(GUNCELLEME_ADRESI).openConnection() as HttpURLConnection
        baglanti.connectTimeout = 15_000
        baglanti.readTimeout = 60_000
        baglanti.setRequestProperty("User-Agent", "Kalkan/1.0")
        try {
            if (baglanti.responseCode != 200) throw IOException("Sunucu yanıtı: HTTP ${baglanti.responseCode}")
            return baglanti.inputStream.use { disaridanEkle(ctx, it) }
        } finally {
            baglanti.disconnect()
        }
    }

    /** ZIP ise içindeki ilk dosyayı, değilse akışın kendisini döndürür. */
    private fun acilmis(girdi: InputStream): InputStream {
        val b = BufferedInputStream(girdi)
        b.mark(4)
        val ilk = b.read()
        val ikinci = b.read()
        b.reset()
        if (ilk == 'P'.code && ikinci == 'K'.code) {
            val zip = ZipInputStream(b)
            zip.nextEntry ?: throw IOException("ZIP dosyası boş")
            return zip
        }
        return b
    }

    private fun satirlariOku(girdi: InputStream, ekle: (String) -> Unit) {
        girdi.bufferedReader().forEachLine { satir -> temizle(satir)?.let(ekle) }
    }

    private fun temizle(satir: String): String? {
        val t = satir.trim().trim('"').lowercase()
        if (t.length != 64) return null
        return if (t.all { it in '0'..'9' || it in 'a'..'f' }) t else null
    }
}
