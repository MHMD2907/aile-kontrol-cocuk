// surum: 0.4.0 - M-ONUR Aile Kontrol Ebeveyn - ortak yardimcilar
package com.monur.aileebeveyn

import android.content.Context
import com.google.firebase.firestore.DocumentSnapshot
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Yardim {

    private fun sp(c: Context) = c.getSharedPreferences("ebeveyn", Context.MODE_PRIVATE)

    fun aileId(c: Context): String = sp(c).getString("aile_id", "") ?: ""
    fun aileIdKaydet(c: Context, id: String) = sp(c).edit().putString("aile_id", id).apply()

    // Yeni uygulama acilir onay penceresi (varsayilan acik)
    fun yeniPopup(c: Context): Boolean = sp(c).getBoolean("yeni_popup", true)
    fun yeniPopupKaydet(c: Context, b: Boolean) = sp(c).edit().putBoolean("yeni_popup", b).apply()

    fun bugun(): Int = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date()).toInt()

    fun sureOnce(zaman: Long): String {
        if (zaman <= 0L) return "hic"
        val fark = (System.currentTimeMillis() - zaman) / 60000
        return when {
            fark < 2 -> "az once"
            fark < 60 -> fark.toString() + " dk once"
            fark < 1440 -> (fark / 60).toString() + " sa once"
            else -> (fark / 1440).toString() + " gun once"
        }
    }

    fun dkYaz(m: Int): String {
        if (m < 0) return ""
        val s = m / 60
        val d = m % 60
        return (if (s < 10) "0" else "") + s + ":" + (if (d < 10) "0" else "") + d
    }

    fun dkOku(metin: String): Int {
        val p = metin.trim().split(":")
        if (p.size != 2) return -1
        val s = p[0].trim().toIntOrNull() ?: return -1
        val d = p[1].trim().toIntOrNull() ?: return -1
        if (s !in 0..23 || d !in 0..59) return -1
        return s * 60 + d
    }

    fun sure(dk: Long): String =
        if (dk >= 60) (dk / 60).toString() + " sa " + (dk % 60).toString() + " dk" else dk.toString() + " dk"

    // 188 -> "3:08"
    fun saat(dk: Long): String {
        val d = if (dk < 0) 0 else dk
        val m = d % 60
        return (d / 60).toString() + ":" + (if (m < 10) "0" else "") + m
    }

    fun limitYaz(dk: Int): String = if (dk <= 0) "Limitsiz" else sure(dk.toLong())

    // ---- Cihaz belgesinden ortak okumalar ----

    fun ayarlar(d: DocumentSnapshot): Map<*, *> = d.get("ayarlar") as? Map<*, *> ?: emptyMap<String, Any>()

    fun limit(d: DocumentSnapshot): Int = (ayarlar(d)["limitDk"] as? Number)?.toInt() ?: 0

    fun limitHs(d: DocumentSnapshot): Int = (ayarlar(d)["limitHs"] as? Number)?.toInt() ?: -1

    fun haftaSonu(): Boolean {
        val g = java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_WEEK)
        return g == java.util.Calendar.SATURDAY || g == java.util.Calendar.SUNDAY
    }

    // Bugun gecerli temel limit (hafta sonu ayri olabilir)
    fun limitBugun(d: DocumentSnapshot): Int {
        val hs = limitHs(d)
        return if (haftaSonu() && hs >= 0) hs else limit(d)
    }

    fun ekDk(d: DocumentSnapshot): Int {
        val a = ayarlar(d)
        val gun = (a["ekGun"] as? Number)?.toInt() ?: 0
        return if (gun == bugun()) (a["ekDk"] as? Number)?.toInt() ?: 0 else 0
    }

    fun kilitli(d: DocumentSnapshot): Boolean = ayarlar(d)["kilitli"] as? Boolean ?: false

    fun bugunDk(d: DocumentSnapshot): Long = d.getLong("bugunDk") ?: 0L

    fun cevrimici(d: DocumentSnapshot): Boolean =
        System.currentTimeMillis() - (d.getLong("sonGorulme") ?: 0L) < 3 * 60000L

    fun eksikIzinler(d: DocumentSnapshot): List<String> {
        val m = d.get("izinler") as? Map<*, *> ?: return emptyList()
        val l = mutableListOf<String>()
        if (m["kullanim"] == false) l.add("Kullanim erisimi kapali (sure takibi calismaz)")
        if (m["ustte"] == false) l.add("Ustte gosterme kapali (engelleme calismaz)")
        if (m["koruma"] == false) l.add("Silme korumasi kapali (uygulama silinebilir)")
        if (m["pil"] == false) l.add("Pil kısıtlaması açık: çocuk telefonu uygulamayı arka planda kapatıyor, kilit/konum/bildirim gecikir. Çocuk uygulamasındaki kurulum adımından 'Pil kısıtlamasını kaldır'ı yapın.")
        if (m["konum"] == false) l.add("Konum izni yok veya sadece acikken")
        return l
    }

    fun saatYaz(t: Long): String =
        java.text.SimpleDateFormat("dd.MM HH:mm", Locale("tr")).format(Date(t))

    // Halka icin oran, renk, ust yazi, alt yazi
    // Kilitliyken verilen gecici izin
    fun kilitIzinDk(d: DocumentSnapshot): Int = (ayarlar(d)["kilitIzinDk"] as? Number)?.toInt() ?: 0
    fun kilitIzinKalan(d: DocumentSnapshot): Long {
        val a = ayarlar(d)
        val dk = (a["kilitIzinDk"] as? Number)?.toInt() ?: 0
        val gun = (a["kilitIzinGun"] as? Number)?.toInt() ?: 0
        val baz = (a["kilitIzinBaz"] as? Number)?.toLong() ?: 0L
        if (dk <= 0 || gun != bugun()) return 0L
        return dk - (bugunDk(d) - baz).coerceAtLeast(0L)
    }

    fun halkaDegerleri(d: DocumentSnapshot): HalkaDeger {
        if (kilitli(d)) {
            val k = kilitIzinKalan(d)
            val dk = kilitIzinDk(d)
            return if (k > 0 && dk > 0) HalkaDeger(1f - k.toFloat() / dk.toFloat(), if (k <= 5) T.TURUNCU else T.YESIL, saat(k), "izin kalan")
            else HalkaDeger(1f, T.KIRMIZI, "🔒", "kilitli")
        }
        val bugun = bugunDk(d)
        val limit = limitBugun(d)
        if (limit <= 0) return HalkaDeger(0f, T.ANA, saat(bugun), "bugün kullanım")
        val toplam = limit + ekDk(d)
        val oran = bugun.toFloat() / toplam.toFloat()
        val renk = when {
            oran >= 1f -> T.KIRMIZI
            oran >= 0.75f -> T.TURUNCU
            else -> T.YESIL
        }
        val kalan = toplam - bugun
        return if (kalan > 0) HalkaDeger(oran, renk, saat(kalan), "kalan süre") else HalkaDeger(1f, T.KIRMIZI, "0:00", "süre doldu")
    }
}

class HalkaDeger(val oran: Float, val renk: Int, val ust: String, val alt: String)
