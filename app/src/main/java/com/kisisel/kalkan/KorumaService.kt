package com.kisisel.kalkan

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.kisisel.kalkan.sim.SimIzleyici
import com.kisisel.kalkan.tarama.HashVeritabani
import com.kisisel.kalkan.tarama.UygulamaTarayici
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Gerçek zamanlı koruma:
 *  - yeni yüklenen / güncellenen her uygulamayı anında tarar
 *  - SIM / şebeke / arama yönlendirme durumunu izler
 */
class KorumaService : Service() {

    private val kapsam = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var simIzleyici: SimIzleyici
    private var paketAlici: BroadcastReceiver? = null

    companion object {
        fun baslat(c: Context) = ContextCompat.startForegroundService(c, Intent(c, KorumaService::class.java))
        fun durdur(c: Context) { c.stopService(Intent(c, KorumaService::class.java)) }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Bildirim.kanallariOlustur(this)
        ServiceCompat.startForeground(
            this, Bildirim.SERVIS_ID, Bildirim.servisBildirimi(this),
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        )

        simIzleyici = SimIzleyici(this)

        val alici = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                val paket = i.data?.schemeSpecificPart ?: return
                val guncelleme = i.getBooleanExtra(Intent.EXTRA_REPLACING, false)
                kapsam.launch { yeniUygulamayiTara(paket, guncelleme) }
            }
        }
        val filtre = IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply { addDataScheme("package") }
        ContextCompat.registerReceiver(this, alici, filtre, ContextCompat.RECEIVER_EXPORTED)
        paketAlici = alici
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // İzin sonradan verildiyse SIM izleme burada devreye girer (zaten çalışıyorsa bir şey yapmaz).
        simIzleyici.baslat()
        return START_STICKY
    }

    private fun yeniUygulamayiTara(paket: String, guncelleme: Boolean) {
        HashVeritabani.hazirla(applicationContext)
        val s = UygulamaTarayici(applicationContext).tekTara(paket) ?: return
        val olay = if (guncelleme) "güncellendi" else "yüklendi"
        Kayit.ekle(applicationContext, "${s.ad} $olay · ${s.seviye} (puan ${s.riskPuani})")
        if (s.zararli || s.riskPuani >= UygulamaTarayici.YUKSEK_RISK) {
            Bildirim.uygulamaUyarisi(applicationContext, s)
        }
    }

    override fun onDestroy() {
        paketAlici?.let { unregisterReceiver(it) }
        simIzleyici.durdur()
        kapsam.cancel()
        super.onDestroy()
    }
}
