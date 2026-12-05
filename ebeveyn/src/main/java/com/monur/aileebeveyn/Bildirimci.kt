// surum: 0.3.0 - M-ONUR Aile Kontrol Ebeveyn - arka planda bildirim (15 dk'da bir kontrol)
package com.monur.aileebeveyn

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import java.util.concurrent.TimeUnit

class Bildirimci(c: Context, p: WorkerParameters) : Worker(c, p) {

    override fun doWork(): Result {
        val ctx = applicationContext
        val aile = Yardim.aileId(ctx)
        if (aile.isEmpty()) return Result.success()
        if (!Bulut.baslat(ctx)) return Result.success()
        return try {
            val auth = FirebaseAuth.getInstance()
            if (auth.currentUser == null) Tasks.await(auth.signInAnonymously(), 30, TimeUnit.SECONDS)
            val qs = Tasks.await(
                Bulut.db().collection("aileler").document(aile).collection("cihazlar").get(),
                30, TimeUnit.SECONDS
            )
            for (d in qs.documents) cihazKontrol(ctx, d)
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }

    companion object {
        private const val KANAL = "aile_uyari"

        fun planla(c: Context) {
            val kosul = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            val is_ = PeriodicWorkRequestBuilder<Bildirimci>(15, TimeUnit.MINUTES).setConstraints(kosul).build()
            WorkManager.getInstance(c).enqueueUniquePeriodicWork("aile_bildirim", ExistingPeriodicWorkPolicy.KEEP, is_)
        }

        // Ekran acikken de cagrilir; yeni olan her seyi bildirir
        fun cihazKontrol(c: Context, d: DocumentSnapshot) {
            val sp = c.getSharedPreferences("bildirim", Context.MODE_PRIVATE)
            val id = d.id
            val ad = d.getString("ad") ?: "Cihaz"
            val ilk = !sp.contains("ilk_$id")
            val e = sp.edit()
            e.putBoolean("ilk_$id", true)

            // Ek sure istegi
            val istek = d.get("istek") as? Map<*, *>
            val istekT = (istek?.get("zaman") as? Number)?.toLong() ?: 0L
            if (istekT > sp.getLong("istek_$id", 0L)) {
                e.putLong("istek_$id", istekT)
                // Bekleyen (son 1 saat) istek icin ilk acilista da bildir
                if (System.currentTimeMillis() - istekT < 60 * 60000L) {
                    val dk = (istek?.get("dk") as? Number)?.toInt() ?: 15
                    goster(c, id, 1, ad + " ek süre istiyor", dk.toString() + " dakika istedi. Onaylamak için dokunun.")
                }
            }

            // Olaylar (bolge giris/cikis, yeni uygulama, izin kapandi)
            val olaylar = (d.get("olaylar") as? List<*>)?.mapNotNull { it as? Map<*, *> } ?: emptyList()
            val sonOlay = sp.getLong("olay_$id", 0L)
            var enYeni = sonOlay
            val yeniler = mutableListOf<String>()
            for (o in olaylar) {
                val t = (o["t"] as? Number)?.toLong() ?: continue
                if (t > sonOlay) {
                    val m = o["m"] as? String ?: continue
                    if (!m.contains("ek sure istedi")) yeniler.add(m)
                    if (t > enYeni) enYeni = t
                }
            }
            e.putLong("olay_$id", enYeni)
            if (!ilk && yeniler.isNotEmpty()) {
                goster(c, id, 2, ad, yeniler.take(3).joinToString("\n"))
            }

            // Uzun suredir gorunmuyor
            val sonGorulme = d.getLong("sonGorulme") ?: 0L
            val kayip = System.currentTimeMillis() - sonGorulme > 60 * 60000L
            if (kayip && !sp.getBoolean("kayip_$id", false) && !ilk) {
                goster(c, id, 3, ad + " 1 saattir gorunmuyor", "Cihaz kapali, internetsiz veya uygulama durdurulmus olabilir.")
            }
            e.putBoolean("kayip_$id", kayip)
            e.apply()
        }

        private fun goster(c: Context, cihazId: String, tur: Int, baslik: String, metin: String) {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) return
            val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(NotificationChannel(KANAL, "Aile uyarilari", NotificationManager.IMPORTANCE_HIGH))
            }
            val i = Intent(c, CihazActivity::class.java)
            i.putExtra("cihazId", cihazId)
            i.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            val pi = PendingIntent.getActivity(
                c, (cihazId.hashCode() and 0xffff) * 10 + tur, i,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val b = NotificationCompat.Builder(c, KANAL)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(baslik)
                .setContentText(metin)
                .setStyle(NotificationCompat.BigTextStyle().bigText(metin))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build()
            try {
                NotificationManagerCompat.from(c).notify((cihazId.hashCode() and 0xffff) * 10 + tur, b)
            } catch (e: SecurityException) {
            }
        }
    }
}
