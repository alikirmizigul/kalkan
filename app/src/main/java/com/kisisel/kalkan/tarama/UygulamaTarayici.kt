package com.kisisel.kalkan.tarama

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.provider.Telephony
import androidx.core.app.NotificationManagerCompat
import java.io.File

data class UygulamaSonucu(
    val paket: String,
    val ad: String,
    val sistem: Boolean,
    val zararli: Boolean,
    val riskPuani: Int,
    val nedenler: List<String>,
) {
    val seviye: String
        get() = when {
            zararli -> "ZARARLI"
            riskPuani >= UygulamaTarayici.YUKSEK_RISK -> "Yüksek risk"
            riskPuani >= UygulamaTarayici.ORTA_RISK -> "Orta risk"
            else -> "Düşük risk"
        }
}

class UygulamaTarayici(context: Context) {

    private val ctx = context.applicationContext
    private val pm = ctx.packageManager

    companion object {
        const val YUKSEK_RISK = 50
        const val ORTA_RISK = 25

        private val GUVENILIR_MAGAZALAR = setOf(
            "com.android.vending",            // Google Play
            "com.sec.android.app.samsungapps", // Galaxy Store
            "com.huawei.appmarket",           // AppGallery
            "com.xiaomi.mipicks", "com.xiaomi.market",
            "com.oppo.market", "com.heytap.market",
            "com.amazon.venezia",
        )
        private val SMS_IZINLERI = setOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS)
        private val ARAMA_IZINLERI = setOf(
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.ANSWER_PHONE_CALLS,
            "android.permission.PROCESS_OUTGOING_CALLS",
        )
    }

    /** Taramanın başında bir kez toplanan cihaz durumu. */
    private class Ortam(
        val erisilebilirlik: Set<String>,
        val yoneticiler: Set<String>,
        val bildirimDinleyiciler: Set<String>,
        val varsayilanSms: String?,
    )

    fun tumunuTara(sistemDahil: Boolean, ilerleme: (Int, Int) -> Unit): List<UygulamaSonucu> {
        val ortam = ortamiTopla()
        @Suppress("DEPRECATION")
        val liste = pm.getInstalledApplications(0)
            .filter { it.packageName != ctx.packageName }
            .filter { sistemDahil || !sistemMi(it) }
        return liste.mapIndexed { i, ai ->
            ilerleme(i + 1, liste.size)
            analizEt(ai, ortam)
        }
    }

    fun tekTara(paket: String): UygulamaSonucu? = try {
        @Suppress("DEPRECATION")
        val ai = pm.getApplicationInfo(paket, 0)
        analizEt(ai, ortamiTopla())
    } catch (e: PackageManager.NameNotFoundException) {
        null
    }

    private fun ortamiTopla(): Ortam {
        val erisim = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            ?.split(':')
            ?.mapNotNull { it.substringBefore('/').takeIf { p -> p.isNotBlank() } }
            ?.toSet() ?: emptySet()
        val dpm = ctx.getSystemService(DevicePolicyManager::class.java)
        val yoneticiler = dpm?.activeAdmins?.map { it.packageName }?.toSet() ?: emptySet()
        val dinleyiciler = NotificationManagerCompat.getEnabledListenerPackages(ctx)
        val sms = try { Telephony.Sms.getDefaultSmsPackage(ctx) } catch (e: Exception) { null }
        return Ortam(erisim, yoneticiler, dinleyiciler, sms)
    }

    private fun sistemMi(ai: ApplicationInfo) =
        (ai.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0

    private fun analizEt(ai: ApplicationInfo, ortam: Ortam): UygulamaSonucu {
        val paket = ai.packageName
        val sistem = sistemMi(ai)
        val nedenler = mutableListOf<String>()
        var puan = 0

        // 1) İmza kontrolü: APK dosyalarının SHA-256'sı bilinen zararlı listesinde mi?
        var zararli = false
        val apkler = buildList {
            ai.sourceDir?.let { add(it) }
            ai.splitSourceDirs?.let { addAll(it) }
        }
        for (yol in apkler) {
            val h = Hash.sha256(File(yol)) ?: continue
            if (HashVeritabani.iceriyor(h)) {
                zararli = true
                nedenler.add("Bilinen zararlı yazılım imzası eşleşti (SHA-256: ${h.take(16)}…)")
            }
        }

        // 2) Davranış / izin analizi
        val izinler = izinler(paket)
        val internet = Manifest.permission.INTERNET in izinler

        if (izinler.any { it in SMS_IZINLERI } && internet && paket != ortam.varsayilanSms) {
            puan += 25
            nedenler.add("SMS okuyabiliyor ve internete erişebiliyor (doğrulama kodu hırsızlığı riski)")
        }
        if (izinler.any { it in ARAMA_IZINLERI } && internet) {
            puan += 10
            nedenler.add("Arama kayıtlarına / aramalara erişebiliyor")
        }
        if (paket in ortam.erisilebilirlik) {
            puan += 30
            nedenler.add("Erişilebilirlik servisi AÇIK: ekranı okuyup sizin yerinize dokunabilir")
        }
        if (paket in ortam.yoneticiler) {
            puan += 25
            nedenler.add("Cihaz yöneticisi yetkisi var: kaldırılması zorlaştırılabilir")
        }
        if (paket in ortam.bildirimDinleyiciler) {
            puan += 15
            nedenler.add("Tüm bildirimleri okuyabiliyor (SMS kodları dahil)")
        }
        if (Manifest.permission.SYSTEM_ALERT_WINDOW in izinler) {
            puan += 10
            nedenler.add("Diğer uygulamaların üstünde pencere açabilir (sahte giriş ekranı riski)")
        }
        if (Manifest.permission.REQUEST_INSTALL_PACKAGES in izinler) {
            puan += 10
            nedenler.add("Başka uygulama yükleyebilir")
        }
        if (!sistem) {
            val kaynak = yukleyici(paket)
            if (kaynak == null || kaynak !in GUVENILIR_MAGAZALAR) {
                puan += 15
                nedenler.add("Uygulama mağazası dışından yüklenmiş (kaynak: ${kaynak ?: "bilinmiyor"})")
            }
            if (pm.getLaunchIntentForPackage(paket) == null) {
                puan += 10
                nedenler.add("Ana ekranda simgesi yok (gizlenmiş olabilir)")
            }
        }
        if (zararli) puan = maxOf(puan, 100)

        return UygulamaSonucu(paket, pm.getApplicationLabel(ai).toString(), sistem, zararli, puan, nedenler)
    }

    private fun izinler(paket: String): Set<String> = try {
        @Suppress("DEPRECATION")
        val bilgi = pm.getPackageInfo(paket, PackageManager.GET_PERMISSIONS)
        bilgi.requestedPermissions?.toSet() ?: emptySet()
    } catch (e: Exception) {
        emptySet()
    }

    private fun yukleyici(paket: String): String? = try {
        if (Build.VERSION.SDK_INT >= 30) {
            pm.getInstallSourceInfo(paket).installingPackageName
        } else {
            @Suppress("DEPRECATION")
            pm.getInstallerPackageName(paket)
        }
    } catch (e: Exception) {
        null
    }
}
