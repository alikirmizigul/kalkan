package com.kisisel.kalkan

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.kisisel.kalkan.tarama.DosyaTarayici
import com.kisisel.kalkan.tarama.HashVeritabani
import com.kisisel.kalkan.tarama.UygulamaSonucu
import com.kisisel.kalkan.tarama.UygulamaTarayici
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : AppCompatActivity() {

    private lateinit var durumText: TextView
    private lateinit var ilerlemeText: TextView
    private lateinit var ilerlemeBar: ProgressBar
    private lateinit var sonuclar: LinearLayout
    private lateinit var sistemDahil: CheckBox
    private lateinit var korumaSwitch: SwitchCompat
    private var mesgul = false

    companion object {
        private val KIRMIZI = Color.parseColor("#C62828")
        private val TURUNCU = Color.parseColor("#EF6C00")
        private val YESIL = Color.parseColor("#2E7D32")
    }

    private val izinIstek =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { durumGuncelle() }

    private val imzaDosyasiSec =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { imzaDosyasiEkle(it) } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        durumText = findViewById(R.id.durum)
        ilerlemeText = findViewById(R.id.ilerlemeYazi)
        ilerlemeBar = findViewById(R.id.ilerlemeBar)
        sonuclar = findViewById(R.id.sonuclar)
        sistemDahil = findViewById(R.id.sistemDahil)
        korumaSwitch = findViewById(R.id.korumaSwitch)

        findViewById<Button>(R.id.btnUygulamaTara).setOnClickListener { uygulamalariTara() }
        findViewById<Button>(R.id.btnDosyaTara).setOnClickListener { dosyalariTara() }
        findViewById<Button>(R.id.btnGuncelle).setOnClickListener { veritabaniniGuncelle() }
        findViewById<Button>(R.id.btnImzaEkle).setOnClickListener { imzaDosyasiSec.launch(arrayOf("*/*")) }
        findViewById<Button>(R.id.btnNumaraKoruma).setOnClickListener {
            startActivity(Intent(this, SimKorumaActivity::class.java))
        }
        findViewById<Button>(R.id.btnPil).setOnClickListener { pilOptimizasyonu() }

        korumaSwitch.isChecked = Ayarlar.korumaAcik(this)
        korumaSwitch.setOnCheckedChangeListener { _, acik ->
            Ayarlar.korumaAyarla(this, acik)
            if (acik) KorumaService.baslat(this) else KorumaService.durdur(this)
            durumGuncelle()
        }

        Bildirim.kanallariOlustur(this)
        if (Build.VERSION.SDK_INT >= 33 && !izinVar(Manifest.permission.POST_NOTIFICATIONS)) {
            izinIstek.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
        }
        if (Ayarlar.korumaAcik(this)) KorumaService.baslat(this)

        lifecycleScope.launch {
            withContext(Dispatchers.IO) { HashVeritabani.hazirla(applicationContext) }
            durumGuncelle()
        }
    }

    override fun onResume() {
        super.onResume()
        durumGuncelle()
    }

    private fun izinVar(izin: String) =
        ContextCompat.checkSelfPermission(this, izin) == PackageManager.PERMISSION_GRANTED

    private fun durumGuncelle() {
        val pm = getSystemService(PowerManager::class.java)
        val pilMuaf = pm?.isIgnoringBatteryOptimizations(packageName) == true
        durumText.text = listOf(
            "İmza veritabanı: ${HashVeritabani.boyut} kayıt",
            "Gerçek zamanlı koruma: " + (if (Ayarlar.korumaAcik(this)) "AÇIK" else "kapalı"),
            "Dosya erişim izni: " + (if (DosyaTarayici.izinVarMi(this)) "var" else "yok"),
            "Pil optimizasyonu: " + (if (pilMuaf) "muaf ✓" else "açık (servis kapatılabilir)"),
        ).joinToString("\n")
    }

    // ------------------------------------------------------------ ortak arayüz

    private fun basla(mesaj: String): Boolean {
        if (mesgul) {
            Toast.makeText(this, "Önceki işlem sürüyor", Toast.LENGTH_SHORT).show()
            return false
        }
        mesgul = true
        sonuclar.removeAllViews()
        ilerlemeBar.visibility = View.VISIBLE
        ilerlemeText.visibility = View.VISIBLE
        ilerlemeText.text = mesaj
        return true
    }

    private fun bitir() {
        mesgul = false
        ilerlemeBar.visibility = View.GONE
        ilerlemeText.visibility = View.GONE
        durumGuncelle()
    }

    private fun sonucEkle(
        baslik: String,
        detay: String,
        renk: Int? = null,
        butonYazi: String? = null,
        tikla: (() -> Unit)? = null,
    ) {
        val v = layoutInflater.inflate(R.layout.item_sonuc, sonuclar, false)
        val b = v.findViewById<TextView>(R.id.baslik)
        b.text = baslik
        renk?.let { b.setTextColor(it) }
        v.findViewById<TextView>(R.id.detay).text = detay
        val btn = v.findViewById<Button>(R.id.buton)
        if (butonYazi != null && tikla != null) {
            btn.text = butonYazi
            btn.visibility = View.VISIBLE
            btn.setOnClickListener { tikla() }
        }
        sonuclar.addView(v)
    }

    // ------------------------------------------------------------ uygulama taraması

    private fun uygulamalariTara() {
        if (!basla("Uygulamalar taranıyor…")) return
        val dahil = sistemDahil.isChecked
        lifecycleScope.launch {
            val liste = withContext(Dispatchers.IO) {
                HashVeritabani.hazirla(applicationContext)
                UygulamaTarayici(applicationContext).tumunuTara(dahil) { i, n ->
                    runOnUiThread { ilerlemeText.text = "Uygulama taranıyor: $i / $n" }
                }
            }
            bitir()

            val zararliSayi = liste.count { it.zararli }
            val yuksek = liste.count { !it.zararli && it.riskPuani >= UygulamaTarayici.YUKSEK_RISK }
            val orta = liste.count {
                !it.zararli && it.riskPuani >= UygulamaTarayici.ORTA_RISK && it.riskPuani < UygulamaTarayici.YUKSEK_RISK
            }
            sonucEkle(
                "Tarama tamamlandı",
                "${liste.size} uygulama tarandı.\nZararlı: $zararliSayi · Yüksek risk: $yuksek · Orta risk: $orta\n\n" +
                    "Risk puanı kesin hüküm değildir: tanıdığınız ve kendiniz yüklediğiniz bir uygulama yüksek puan alabilir. " +
                    "\"ZARARLI\" etiketi ise bilinen bir zararlı yazılım imzasıyla birebir eşleşme demektir.",
                if (zararliSayi > 0) KIRMIZI else YESIL
            )

            val supheli = liste
                .filter { it.zararli || it.riskPuani >= UygulamaTarayici.ORTA_RISK }
                .sortedWith(compareByDescending<UygulamaSonucu> { it.zararli }.thenByDescending { it.riskPuani })
            if (supheli.isEmpty()) sonucEkle("Şüpheli uygulama yok", "Risk puanı ${UygulamaTarayici.ORTA_RISK} ve üzeri uygulama bulunamadı.")

            supheli.forEach { s ->
                val renk = if (s.zararli || s.riskPuani >= UygulamaTarayici.YUKSEK_RISK) KIRMIZI else TURUNCU
                val detay = "${s.paket}\n${s.seviye} · puan ${s.riskPuani}\n" + s.nedenler.joinToString("\n") { "• $it" }
                if (s.sistem) sonucEkle(s.ad, detay, renk, "Uygulama bilgisi") { uygulamaBilgisi(s.paket) }
                else sonucEkle(s.ad, detay, renk, "Kaldır") { kaldir(s.paket) }
            }
        }
    }

    private fun kaldir(paket: String) {
        startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:$paket")))
    }

    private fun uygulamaBilgisi(paket: String) {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$paket")))
    }

    // ------------------------------------------------------------ dosya taraması

    private fun dosyalariTara() {
        if (!DosyaTarayici.izinVarMi(this)) {
            dosyaIzniIste()
            return
        }
        if (!basla("Dosyalar taranıyor…")) return
        lifecycleScope.launch {
            val (sayi, bulunan) = withContext(Dispatchers.IO) {
                HashVeritabani.hazirla(applicationContext)
                DosyaTarayici.tara(DosyaTarayici.varsayilanKlasorler()) { n, ad ->
                    runOnUiThread { ilerlemeText.text = "$n dosya · $ad" }
                }
            }
            bitir()

            val tehlikeli = bulunan.count { it.zararli }
            sonucEkle(
                "Dosya taraması tamamlandı",
                "$sayi dosya tarandı (İndirilenler, Belgeler, Bluetooth).\n" +
                    "Zararlı: $tehlikeli · Test dosyası: ${bulunan.count { it.testVirusu }} · APK: ${bulunan.count { it.apk }}",
                if (tehlikeli > 0) KIRMIZI else YESIL
            )
            bulunan.forEach { s ->
                val (baslik, renk) = when {
                    s.zararli -> "ZARARLI: ${s.dosya.name}" to KIRMIZI
                    s.testVirusu -> "EICAR test dosyası: ${s.dosya.name}" to TURUNCU
                    else -> "APK kurulum dosyası: ${s.dosya.name}" to TURUNCU
                }
                val aciklama = when {
                    s.zararli -> "Bilinen zararlı yazılım imzasıyla eşleşti. Silmeniz önerilir."
                    s.testVirusu -> "Zararsız antivirüs test dosyası. Tespit çalışıyor ✓"
                    else -> "Kaynağını bilmiyorsanız kurmayın ve silin."
                }
                sonucEkle(baslik, "${s.dosya.absolutePath}\n$aciklama", renk, "Sil") { dosyaSil(s.dosya) }
            }
        }
    }

    private fun dosyaSil(f: File) {
        AlertDialog.Builder(this)
            .setTitle("Dosya silinsin mi?")
            .setMessage(f.absolutePath)
            .setPositiveButton("Sil") { _, _ ->
                val ok = f.delete()
                Toast.makeText(this, if (ok) "Silindi" else "Silinemedi", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    private fun dosyaIzniIste() {
        if (Build.VERSION.SDK_INT >= 30) {
            AlertDialog.Builder(this)
                .setTitle("Dosya erişim izni")
                .setMessage(
                    "İndirilenler klasöründeki tüm dosyaları tarayabilmek için \"Tüm dosyalara erişim\" izni gerekiyor. " +
                        "Açılan ekranda Kalkan için izni açın, sonra geri dönüp taramayı tekrar başlatın."
                )
                .setPositiveButton("Ayarlara git") { _, _ ->
                    try {
                        startActivity(
                            Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName"))
                        )
                    } catch (e: ActivityNotFoundException) {
                        startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                    }
                }
                .setNegativeButton("Vazgeç", null)
                .show()
        } else {
            izinIstek.launch(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE))
        }
    }

    // ------------------------------------------------------------ imza veritabanı

    private fun veritabaniniGuncelle() {
        if (!basla("İmzalar indiriliyor (MalwareBazaar)…")) return
        lifecycleScope.launch {
            val mesaj = withContext(Dispatchers.IO) {
                try {
                    "${HashVeritabani.internettenGuncelle(applicationContext)} yeni imza eklendi."
                } catch (e: Exception) {
                    "Güncelleme başarısız: ${e.message}"
                }
            }
            bitir()
            sonucEkle("İmza güncellemesi", "$mesaj\nToplam: ${HashVeritabani.boyut} imza")
        }
    }

    private fun imzaDosyasiEkle(uri: Uri) {
        if (!basla("İmza dosyası okunuyor…")) return
        lifecycleScope.launch {
            val mesaj = withContext(Dispatchers.IO) {
                try {
                    val n = contentResolver.openInputStream(uri)?.use {
                        HashVeritabani.disaridanEkle(applicationContext, it)
                    } ?: 0
                    "$n yeni imza eklendi."
                } catch (e: Exception) {
                    "Dosya okunamadı: ${e.message}"
                }
            }
            bitir()
            sonucEkle("İmza dosyası", "$mesaj\nToplam: ${HashVeritabani.boyut} imza")
        }
    }

    // ------------------------------------------------------------ pil

    @SuppressLint("BatteryLife")
    private fun pilOptimizasyonu() {
        try {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        } catch (e: ActivityNotFoundException) {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }
}
