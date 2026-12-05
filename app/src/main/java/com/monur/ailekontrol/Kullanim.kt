// surum: 1.0.0 - M-ONUR Aile Cocuk Kontrol - bugunku kullanimin tek ve kesin hesabi (saniye hassasiyetinde)
package com.monur.ailekontrol

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import java.util.Calendar

// Tum ekranlar (cocuk halkasi, bildirim, kurallar, ebeveyne giden durum) bu hesabi kullanir.
// Gece yarisindan beri on plandaki uygulama olaylari tek tek toplanir; ekran kapaliyken,
// ana ekranda ve bu uygulamanin kendisindeyken sure sayilmaz.
object Kullanim {

    class Sonuc(val toplamMs: Long, val uygMs: Map<String, Long>)

    @Volatile private var onbellek: Sonuc? = null
    @Volatile private var onbellekZaman = 0L

    fun anaEkran(c: Context): String? = try {
        c.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName
    } catch (e: Exception) {
        null
    }

    // tazeSn: bu kadar saniyeden yeni hesap varsa tekrar hesaplanmaz
    fun bugun(c: Context, tazeSn: Int = 10): Sonuc {
        val simdi = System.currentTimeMillis()
        val o = onbellek
        if (o != null && simdi - onbellekZaman < tazeSn * 1000L) return o
        val s = hesapla(c, simdi)
        onbellek = s
        onbellekZaman = simdi
        return s
    }

    fun sifirla() {
        onbellekZaman = 0L
    }

    fun bugunSn(c: Context): Long = bugun(c).toplamMs / 1000L
    fun bugunDk(c: Context): Long = bugun(c).toplamMs / 60000L

    private fun hesapla(c: Context, simdi: Long): Sonuc {
        val uyg = HashMap<String, Long>()
        try {
            val cal = Calendar.getInstance()
            cal.set(Calendar.HOUR_OF_DAY, 0)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            val usm = c.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            val olaylar = usm.queryEvents(cal.timeInMillis, simdi)
            val e = UsageEvents.Event()
            var mevcut: String? = null
            var bas = 0L
            val acikSiniflar = HashSet<String>()
            fun kapat(t: Long) {
                val m = mevcut
                if (m != null && t > bas) uyg[m] = (uyg[m] ?: 0L) + (t - bas)
                mevcut = null
                acikSiniflar.clear()
            }
            while (olaylar.hasNextEvent()) {
                olaylar.getNextEvent(e)
                val t = e.timeStamp
                when (e.eventType) {
                    1 -> { // ACTIVITY_RESUMED
                        val p = e.packageName
                        if (p != mevcut) {
                            kapat(t)
                            mevcut = p
                            bas = t
                        }
                        acikSiniflar.add(e.className ?: "")
                    }
                    2 -> { // ACTIVITY_PAUSED
                        if (e.packageName == mevcut) {
                            acikSiniflar.remove(e.className ?: "")
                            if (acikSiniflar.isEmpty()) kapat(t)
                        }
                    }
                    16, 26 -> kapat(t) // ekran kapandi / cihaz kapandi
                }
            }
            val ekranAcik = (c.getSystemService(Context.POWER_SERVICE) as PowerManager).isInteractive
            if (ekranAcik) kapat(simdi) else kapat(bas)
        } catch (e: Exception) {
        }
        val ana = anaEkran(c)
        uyg.remove(c.packageName)
        if (ana != null) uyg.remove(ana)
        uyg.remove("com.android.systemui")
        var toplam = 0L
        for (v in uyg.values) toplam += v
        return Sonuc(toplam, uyg)
    }
}
