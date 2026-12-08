package com.kisisel.kalkan.tarama

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import androidx.core.content.ContextCompat
import java.io.File

object DosyaTarayici {

    data class Sonuc(
        val dosya: File,
        val zararli: Boolean,
        val testVirusu: Boolean,
        val apk: Boolean,
    )

    /** Bundan büyük dosyaların imzası hesaplanmaz (süre/pil). */
    private const val MAKS_BOYUT = 200L * 1024 * 1024

    fun izinVarMi(ctx: Context): Boolean =
        if (Build.VERSION.SDK_INT >= 30) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }

    @Suppress("DEPRECATION")
    fun varsayilanKlasorler(): List<File> = listOf(
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
        File(Environment.getExternalStorageDirectory(), "Bluetooth"),
    ).filter { it.exists() }

    /** @return (taranan dosya sayısı, dikkat gerektiren dosyalar) */
    fun tara(klasorler: List<File>, ilerleme: (Int, String) -> Unit): Pair<Int, List<Sonuc>> {
        var sayac = 0
        val bulunan = mutableListOf<Sonuc>()
        for (klasor in klasorler) {
            klasor.walkTopDown()
                .maxDepth(8)
                .onFail { _, _ -> }
                .filter { it.isFile }
                .forEach { f ->
                    sayac++
                    if (sayac % 20 == 1) ilerleme(sayac, f.name)
                    val boyut = f.length()
                    val apk = f.extension.equals("apk", ignoreCase = true)
                    val test = boyut in 1L..1024L && eicarMi(f)
                    val zararli = boyut <= MAKS_BOYUT &&
                        (Hash.sha256(f)?.let { HashVeritabani.iceriyor(it) } ?: false)
                    if (zararli || test || apk) bulunan.add(Sonuc(f, zararli, test, apk))
                }
        }
        return sayac to bulunan.sortedByDescending { it.zararli }
    }

    /** EICAR standart antivirüs test dosyası (zararsız) – tespitin çalıştığını denemek için. */
    private fun eicarMi(f: File): Boolean = try {
        f.readText(Charsets.ISO_8859_1).contains("EICAR-STANDARD-ANTIVIRUS-TEST-FILE")
    } catch (e: Exception) {
        false
    }
}
