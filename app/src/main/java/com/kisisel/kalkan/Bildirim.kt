package com.kisisel.kalkan

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.kisisel.kalkan.tarama.UygulamaSonucu
import java.util.concurrent.atomic.AtomicInteger

object Bildirim {
    private const val KANAL_SERVIS = "servis"
    private const val KANAL_UYARI = "uyari"
    const val SERVIS_ID = 1
    private val sayac = AtomicInteger(100)

    fun kanallariOlustur(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(KANAL_SERVIS, "Koruma servisi", NotificationManager.IMPORTANCE_LOW)
        )
        nm.createNotificationChannel(
            NotificationChannel(KANAL_UYARI, "Güvenlik uyarıları", NotificationManager.IMPORTANCE_HIGH)
        )
    }

    private fun acmaIntent(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx, 0, Intent(ctx, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    fun servisBildirimi(ctx: Context): Notification =
        NotificationCompat.Builder(ctx, KANAL_SERVIS)
            .setSmallIcon(R.drawable.ic_kalkan)
            .setContentTitle("Kalkan koruması açık")
            .setContentText("Yeni uygulamalar ve SIM durumu izleniyor")
            .setOngoing(true)
            .setContentIntent(acmaIntent(ctx))
            .build()

    @SuppressLint("MissingPermission")
    fun uyari(ctx: Context, baslik: String, metin: String, aksiyon: NotificationCompat.Action? = null) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        val b = NotificationCompat.Builder(ctx, KANAL_UYARI)
            .setSmallIcon(R.drawable.ic_kalkan)
            .setContentTitle(baslik)
            .setContentText(metin)
            .setStyle(NotificationCompat.BigTextStyle().bigText(metin))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(acmaIntent(ctx))
        aksiyon?.let { b.addAction(it) }
        NotificationManagerCompat.from(ctx).notify(sayac.incrementAndGet(), b.build())
    }

    fun uygulamaUyarisi(ctx: Context, s: UygulamaSonucu) {
        val kaldir = PendingIntent.getActivity(
            ctx, s.paket.hashCode(),
            Intent(Intent.ACTION_DELETE, Uri.parse("package:${s.paket}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val baslik = if (s.zararli) "ZARARLI uygulama: ${s.ad}" else "Yüksek riskli uygulama: ${s.ad}"
        uyari(ctx, baslik, s.nedenler.joinToString("\n") { "• $it" }, NotificationCompat.Action(0, "Kaldır", kaldir))
    }
}
