package com.kisisel.kalkan.sim

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.telephony.PhoneStateListener
import android.telephony.ServiceState
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import com.kisisel.kalkan.Bildirim
import com.kisisel.kalkan.Kayit

/**
 * Numara klonlama / SIM swap belirtilerini izler.
 *
 * Bir uygulama klonlamayı operatör tarafında ENGELLEYEMEZ; ama şu belirtileri
 * anında yakalayıp uyarabilir:
 *  1. SIM kartın değişmesi ya da algılanmaması
 *  2. SIM takılıyken uzun süre "servis yok" (numara başka SIM'e geçirilmiş olabilir)
 *  3. Arama yönlendirmenin habersizce açılması (doğrulama aramalarını çalma yöntemi)
 */
class SimIzleyici(context: Context) {

    private val ctx = context.applicationContext
    private val tm = ctx.getSystemService(TelephonyManager::class.java)
    private val sm = ctx.getSystemService(SubscriptionManager::class.java)
    private val prefs = ctx.getSharedPreferences("sim_koruma", Context.MODE_PRIVATE)
    private val handler = Handler(Looper.getMainLooper())

    private var basladi = false
    private var aboneDinleyici: SubscriptionManager.OnSubscriptionsChangedListener? = null
    private var yeniCallback: Any? = null           // TelephonyCallback (API 31+)
    private var eskiDinleyici: PhoneStateListener? = null
    private var sonYonlendirme: Boolean? = null
    private var servisYok = false
    private var servisUyarisiVerildi = false

    companion object {
        private const val ANAHTAR = "sim_parmak_izi"
        private const val SERVIS_YOK_SURE_MS = 10 * 60_000L
        private const val SIM_YOK_SURE_MS = 2 * 60_000L
    }

    fun izinVar(): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_PHONE_STATE) ==
            PackageManager.PERMISSION_GRANTED

    // ---------------------------------------------------------------- başlat / durdur

    @SuppressLint("MissingPermission")
    fun baslat() {
        if (basladi || !izinVar() || tm == null || sm == null) return
        basladi = true

        val dinleyici = object : SubscriptionManager.OnSubscriptionsChangedListener() {
            override fun onSubscriptionsChanged() = simKontrol()
        }
        aboneDinleyici = dinleyici
        @Suppress("DEPRECATION")
        sm.addOnSubscriptionsChangedListener(dinleyici)

        if (Build.VERSION.SDK_INT >= 31) yeniCallbackKaydet() else eskiDinleyiciKaydet()
        simKontrol()
    }

    fun durdur() {
        if (!basladi) return
        basladi = false
        handler.removeCallbacksAndMessages(null)
        aboneDinleyici?.let { sm?.removeOnSubscriptionsChangedListener(it) }
        if (Build.VERSION.SDK_INT >= 31) {
            (yeniCallback as? TelephonyCallback)?.let { tm?.unregisterTelephonyCallback(it) }
        } else {
            @Suppress("DEPRECATION")
            eskiDinleyici?.let { tm?.listen(it, PhoneStateListener.LISTEN_NONE) }
        }
        aboneDinleyici = null
        yeniCallback = null
        eskiDinleyici = null
    }

    @RequiresApi(31)
    @SuppressLint("MissingPermission")
    private fun yeniCallbackKaydet() {
        val cb = object : TelephonyCallback(),
            TelephonyCallback.ServiceStateListener,
            TelephonyCallback.CallForwardingIndicatorListener {
            override fun onServiceStateChanged(serviceState: ServiceState) = servisDurumu(serviceState.state)
            override fun onCallForwardingIndicatorChanged(cfi: Boolean) = yonlendirmeDurumu(cfi)
        }
        tm!!.registerTelephonyCallback(ctx.mainExecutor, cb)
        yeniCallback = cb
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    private fun eskiDinleyiciKaydet() {
        val l = object : PhoneStateListener() {
            override fun onServiceStateChanged(serviceState: ServiceState?) {
                serviceState?.let { servisDurumu(it.state) }
            }
            override fun onCallForwardingIndicatorChanged(cfi: Boolean) = yonlendirmeDurumu(cfi)
        }
        tm!!.listen(l, PhoneStateListener.LISTEN_SERVICE_STATE or PhoneStateListener.LISTEN_CALL_FORWARDING_INDICATOR)
        eskiDinleyici = l
    }

    // ---------------------------------------------------------------- 1) SIM değişikliği

    /** null: izin yok · "": takılı SIM yok · diğer: aktif SIM'lerin parmak izi */
    @SuppressLint("MissingPermission")
    private fun parmakIzi(): String? {
        val liste = try {
            sm?.activeSubscriptionInfoList
        } catch (e: SecurityException) {
            return null
        } ?: return ""
        return liste.sortedBy { it.simSlotIndex }
            .joinToString("|") { "${it.simSlotIndex}:${it.subscriptionId}:${operatorKodu(it)}" }
    }

    private val simYokKontrol = Runnable {
        if (parmakIzi() == "" && prefs.getString(ANAHTAR, null) != null) {
            uyar(
                "SIM kart algılanmıyor",
                "Telefonunuzda 2 dakikadır aktif SIM yok. SIM'i siz çıkarmadıysanız telefonunuz kurcalanmış ya da hattınız devre dışı bırakılmış olabilir."
            )
        }
    }

    fun simKontrol() {
        val simdiki = parmakIzi() ?: return
        if (simdiki.isEmpty()) {
            handler.removeCallbacks(simYokKontrol)
            handler.postDelayed(simYokKontrol, SIM_YOK_SURE_MS)
            return
        }
        handler.removeCallbacks(simYokKontrol)
        val kayitli = prefs.getString(ANAHTAR, null)
        if (kayitli == null) {
            prefs.edit().putString(ANAHTAR, simdiki).apply()
            Kayit.ekle(ctx, "Mevcut SIM güvenilir olarak kaydedildi")
            return
        }
        if (kayitli != simdiki) {
            uyar(
                "SIM kart değişti!",
                "Telefondaki SIM kart(lar) kayıtlı olandan farklı. Bunu siz yapmadıysanız telefonunuz başkasının elinde olabilir; hemen operatörünüzü arayın."
            )
            prefs.edit().putString(ANAHTAR, simdiki).apply()
        }
    }

    /** Takılı SIM'leri yeniden güvenilir olarak kaydeder. */
    fun mevcutuKaydet(): Boolean {
        val simdiki = parmakIzi()
        if (simdiki.isNullOrEmpty()) return false
        prefs.edit().putString(ANAHTAR, simdiki).apply()
        Kayit.ekle(ctx, "SIM elle güvenilir olarak kaydedildi")
        return true
    }

    // ---------------------------------------------------------------- 2) Servis kaybı

    private val servisYokKontrol = Runnable {
        if (servisYok) {
            servisUyarisiVerildi = true
            uyar(
                "Hattınız şebekeye bağlanamıyor",
                "SIM takılı olduğu halde 10 dakikadır servis yok. Kapalı/çekmeyen bir yerde değilseniz bu, numaranızın başka bir SIM'e taşındığının (SIM swap / klonlama) işareti olabilir. Başka bir telefondan operatörünüzü arayın ve banka/e-posta hesaplarınızı kontrol edin."
            )
        }
    }

    private fun servisDurumu(durum: Int) {
        val simTakili = tm?.simState.let {
            it != null && it != TelephonyManager.SIM_STATE_ABSENT && it != TelephonyManager.SIM_STATE_UNKNOWN
        }
        val normal = durum == ServiceState.STATE_IN_SERVICE ||
            durum == ServiceState.STATE_POWER_OFF ||   // uçak modu
            !simTakili
        if (normal) {
            if (servisYok) {
                handler.removeCallbacks(servisYokKontrol)
                servisYok = false
                if (servisUyarisiVerildi) {
                    servisUyarisiVerildi = false
                    Kayit.ekle(ctx, "Şebeke bağlantısı geri geldi")
                }
            }
            return
        }
        if (!servisYok) {
            servisYok = true
            handler.postDelayed(servisYokKontrol, SERVIS_YOK_SURE_MS)
        }
    }

    // ---------------------------------------------------------------- 3) Arama yönlendirme

    private fun yonlendirmeDurumu(acik: Boolean) {
        val onceki = sonYonlendirme
        sonYonlendirme = acik
        if (acik && onceki != true) {
            uyar(
                "Arama yönlendirme AÇIK",
                "Gelen aramalarınız başka bir numaraya yönlendiriliyor. Bunu siz açmadıysanız Kalkan → Numara Koruma ekranından ##002# ile tüm yönlendirmeleri iptal edin. Dolandırıcılar doğrulama aramalarını bu yolla ele geçirebilir."
            )
        } else if (!acik && onceki == true) {
            Kayit.ekle(ctx, "Arama yönlendirme kapandı")
        }
    }

    // ---------------------------------------------------------------- yardımcılar

    @SuppressLint("MissingPermission")
    fun mevcutSimler(): List<String> = try {
        val liste = sm?.activeSubscriptionInfoList ?: emptyList()
        if (liste.isEmpty()) listOf("Takılı aktif SIM yok")
        else liste.map { s ->
            val no = numara(s)
            "SIM ${s.simSlotIndex + 1}: ${s.carrierName} (${operatorKodu(s)})" +
                if (no.isNotBlank()) " · $no" else ""
        }
    } catch (e: SecurityException) {
        listOf("Telefon durumu izni verilmemiş")
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission", "HardwareIds")
    private fun numara(s: SubscriptionInfo): String = try {
        if (Build.VERSION.SDK_INT >= 33) sm?.getPhoneNumber(s.subscriptionId) ?: "" else s.number ?: ""
    } catch (e: Exception) {
        ""
    }

    @Suppress("DEPRECATION")
    private fun operatorKodu(s: SubscriptionInfo): String =
        if (Build.VERSION.SDK_INT >= 29) "${s.mccString}${s.mncString}" else "${s.mcc}${s.mnc}"

    private fun uyar(baslik: String, metin: String) {
        Kayit.ekle(ctx, baslik)
        Bildirim.uyari(ctx, baslik, metin)
    }
}
