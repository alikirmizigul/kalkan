package com.kisisel.kalkan

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Telefon açıldığında (ve uygulama güncellendiğinde) korumayı yeniden başlatır. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val uygun = intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == Intent.ACTION_MY_PACKAGE_REPLACED
        if (uygun && Ayarlar.korumaAcik(context)) KorumaService.baslat(context)
    }
}
