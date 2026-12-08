package com.kisisel.kalkan

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.telephony.TelephonyManager
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.kisisel.kalkan.sim.SimIzleyici
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SimKorumaActivity : AppCompatActivity() {

    private lateinit var simBilgi: TextView
    private lateinit var sonuc: TextView
    private lateinit var gecmis: TextView
    private lateinit var izleyici: SimIzleyici

    private val izinIstek = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        yenile()
        // Koruma açıksa servis yeni izinle SIM izlemeyi başlatsın.
        if (Ayarlar.korumaAcik(this)) KorumaService.baslat(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_sim)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        izleyici = SimIzleyici(this)
        simBilgi = findViewById(R.id.simBilgi)
        sonuc = findViewById(R.id.ussdSonuc)
        gecmis = findViewById(R.id.gecmis)

        findViewById<Button>(R.id.btnIzin).setOnClickListener {
            izinIstek.launch(
                arrayOf(
                    Manifest.permission.READ_PHONE_STATE,
                    Manifest.permission.READ_PHONE_NUMBERS,
                    Manifest.permission.CALL_PHONE,
                )
            )
        }
        findViewById<Button>(R.id.btnKaydet).setOnClickListener {
            val ok = izleyici.mevcutuKaydet()
            Toast.makeText(this, if (ok) "Mevcut SIM güvenilir olarak kaydedildi" else "SIM okunamadı (izin/SIM yok)", Toast.LENGTH_SHORT).show()
            yenile()
        }
        findViewById<Button>(R.id.btn21).setOnClickListener { ussd("*#21#") }
        findViewById<Button>(R.id.btn62).setOnClickListener { ussd("*#62#") }
        findViewById<Button>(R.id.btn67).setOnClickListener { ussd("*#67#") }
        findViewById<Button>(R.id.btnIptal).setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Tüm yönlendirmeler iptal edilsin mi?")
                .setMessage("##002# kodu gönderilecek. Kendi kurduğunuz yönlendirmeler (ör. sesli mesaj) de kapanır.")
                .setPositiveButton("İptal et") { _, _ -> ussd("##002#") }
                .setNegativeButton("Vazgeç", null)
                .show()
        }
        findViewById<Button>(R.id.btnCevirici).setOnClickListener {
            startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode("*#21#"))))
        }
        findViewById<TextView>(R.id.ipuclari).text = IPUCLARI
    }

    override fun onResume() {
        super.onResume()
        yenile()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    private fun izinVar(izin: String) =
        ContextCompat.checkSelfPermission(this, izin) == PackageManager.PERMISSION_GRANTED

    private fun yenile() {
        val telefonIzni = izinVar(Manifest.permission.READ_PHONE_STATE)
        val aramaIzni = izinVar(Manifest.permission.CALL_PHONE)
        val satirlar = mutableListOf<String>()
        satirlar += "Telefon durumu izni: " + (if (telefonIzni) "var" else "YOK")
        satirlar += "Arama (USSD) izni: " + (if (aramaIzni) "var" else "YOK")
        satirlar += "Arka plan izleme: " + (if (Ayarlar.korumaAcik(this)) "açık" else "KAPALI (ana ekrandan açın)")
        satirlar += ""
        if (telefonIzni) satirlar += izleyici.mevcutSimler()
        simBilgi.text = satirlar.joinToString("\n")

        val bicim = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale("tr"))
        val kayitlar = Kayit.liste(this).take(30)
        gecmis.text = if (kayitlar.isEmpty()) "Henüz kayıt yok."
        else kayitlar.joinToString("\n") { (t, m) -> "${bicim.format(Date(t))}  $m" }
    }

    @SuppressLint("MissingPermission")
    private fun ussd(kod: String) {
        if (!izinVar(Manifest.permission.CALL_PHONE)) {
            sonuc.text = "Önce \"İzinleri ver\" ile arama iznini verin."
            return
        }
        val tm = getSystemService(TelephonyManager::class.java)
        if (tm == null) {
            sonuc.text = "Bu cihazda telefon özelliği yok."
            return
        }
        sonuc.text = "$kod gönderiliyor…"
        try {
            tm.sendUssdRequest(kod, object : TelephonyManager.UssdResponseCallback() {
                override fun onReceiveUssdResponse(t: TelephonyManager, istek: String, yanit: CharSequence) {
                    sonuc.text = "$istek yanıtı:\n$yanit"
                }

                override fun onReceiveUssdResponseFailed(t: TelephonyManager, istek: String, hataKodu: Int) {
                    sonuc.text = "$istek yanıtı alınamadı (kod $hataKodu). Operatörünüz uygulama içi USSD'yi desteklemiyor olabilir; " +
                        "\"Telefon uygulamasında aç\" düğmesiyle kodu kendiniz tuşlayın."
                }
            }, Handler(Looper.getMainLooper()))
        } catch (e: Exception) {
            sonuc.text = "Gönderilemedi: ${e.message}"
        }
    }

    companion object {
        private val IPUCLARI = """
            • Bu uygulama SIM klonlamayı ya da numara taşımayı tek başına ENGELLEYEMEZ; bu işlemler operatör tarafında yapılır. Uygulama belirtileri yakalar ve sizi hemen uyarır.
            • Operatörünüzü arayıp SIM değişikliği ve numara taşıma işlemleri için ek doğrulama (şifre) tanımlatın.
            • SIM kartınıza PIN koyun: Ayarlar → Güvenlik → SIM kart kilidi.
            • Banka ve e-posta hesaplarınızda mümkünse SMS yerine uygulama tabanlı doğrulama (authenticator) kullanın.
            • Telefon aniden "Servis yok" derse ve başka bir sebep yoksa vakit kaybetmeden operatörü başka bir telefondan arayın.
            • *#21# sonucunda tanımadığınız bir numara görürseniz ##002# ile yönlendirmeleri iptal edin.
        """.trimIndent()
    }
}
