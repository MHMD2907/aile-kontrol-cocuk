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
        if (m["erisim"] == false) l.add("Gelişmiş koruma kapalı: engellenen video uygulaması küçük pencerede açık kalabilir. Çocuk uygulamasından açın.")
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

    fun ssFormat(sn: Long): String {
        val x = if (sn < 0) 0 else sn
        val sa = x / 3600
        val dk = (x % 3600) / 60
        val s = x % 60
        return if (sa > 0) String.format("%d:%02d:%02d", sa, dk, s) else String.format("%02d:%02d", dk, s)
    }

    // Tek hesap: kart ve detay ekrani ayni degeri gosterir. Cocuk telefonunun son bildirdigi
    // kullanim (saniye) + o andan beri gecen sure (sadece sure sayiliyorsa) kullanilir.
    fun halkaDegerleri(d: DocumentSnapshot): HalkaDeger {
        val simdi = System.currentTimeMillis()
        val ekranAcik = d.getBoolean("ekranAcik") ?: true
        val sayiyor = d.getBoolean("sayiyor") ?: ekranAcik
        val cevrim = cevrimici(d)
        val canli = cevrim && ekranAcik && sayiyor
        val bugunSn0 = d.getLong("bugunSn") ?: bugunDk(d) * 60L
        val gecen = if (canli) ((simdi - (d.getLong("sonGorulme") ?: simdi)) / 1000L).coerceIn(0L, 150L) else 0L
        val bugunSn = bugunSn0 + gecen
        val durdu = if (!cevrim) "çevrimdışı" else if (!ekranAcik) "ekran kapalı · durdu" else if (!sayiyor) "beklemede · durdu" else ""
        fun renkSec(kalanSn: Long, oran: Float) = when {
            kalanSn <= 0 -> T.KIRMIZI
            kalanSn <= 300 || oran >= 0.75f -> T.TURUNCU
            else -> T.YESIL
        }
        if (kilitli(d)) {
            val a = ayarlar(d)
            val dk = kilitIzinDk(d)
            val gun = (a["kilitIzinGun"] as? Number)?.toInt() ?: 0
            val baz = (a["kilitIzinBaz"] as? Number)?.toLong() ?: 0L
            if (dk > 0 && gun == bugun()) {
                val toplam = dk * 60L
                val kalan = (toplam - (bugunSn - baz * 60L).coerceAtLeast(0L)).coerceAtLeast(0L)
                if (kalan > 0) {
                    val oran = 1f - kalan.toFloat() / toplam.toFloat()
                    return HalkaDeger(oran, renkSec(kalan, oran), ssFormat(kalan), if (durdu.isNotEmpty()) durdu else "izin kalan")
                }
                return HalkaDeger(1f, T.KIRMIZI, "🔒", "süre bitti · kilitli")
            }
            return HalkaDeger(1f, T.KIRMIZI, "🔒", "kilitli")
        }
        val limit = limitBugun(d)
        if (limit <= 0) return HalkaDeger(0f, T.ANA, saat(bugunSn / 60L), "bugün kullanım")
        val toplam = (limit + ekDk(d)) * 60L
        val kalan = (toplam - bugunSn).coerceAtLeast(0L)
        if (kalan <= 0) return HalkaDeger(1f, T.KIRMIZI, "00:00", "süre doldu")
        val oran = 1f - kalan.toFloat() / toplam.toFloat()
        return HalkaDeger(oran, renkSec(kalan, oran), ssFormat(kalan), if (durdu.isNotEmpty()) durdu else "kalan süre")
    }
}

class HalkaDeger(val oran: Float, val renk: Int, val ust: String, val alt: String)
