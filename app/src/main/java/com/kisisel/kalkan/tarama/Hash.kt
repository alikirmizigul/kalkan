package com.kisisel.kalkan.tarama

import java.io.File
import java.security.MessageDigest

object Hash {
    /** Dosyanın SHA-256 özetini küçük harf hex olarak döndürür; okunamazsa null. */
    fun sha256(dosya: File): String? = try {
        val md = MessageDigest.getInstance("SHA-256")
        dosya.inputStream().use { girdi ->
            val tampon = ByteArray(1 shl 16)
            while (true) {
                val n = girdi.read(tampon)
                if (n < 0) break
                md.update(tampon, 0, n)
            }
        }
        md.digest().joinToString("") { "%02x".format(it) }
    } catch (e: Exception) {
        null
    }
}
