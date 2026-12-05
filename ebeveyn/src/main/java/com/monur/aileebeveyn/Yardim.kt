// surum: 0.5.0 - M-ONUR Aile Kontrol Ebeveyn - ortak yardimcilar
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

    fun pinOzet(pin: String): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        return md.digest(("monur-aile:" + pin).toByteArray()).joinToString("") { "%02x".format(it) }
    }

    // Uyelik kaydi yapilan aile (guvenlik kurallari icin)
    fun uyeKayitli(c: Context): String = sp(c).getString("uye_kayitli", "") ?: ""
    fun uyeKayitliKaydet(c: Context, s: String) = sp(c).edit().putString("uye_kayitli", s).apply()

    // Bu telefonu kullanan ebeveynin adi (islemlerde "kim yapti" icin)
    fun ebeveynAdi(c: Context): String = sp(c).getString("ebeveyn_adi", "") ?: ""
    fun ebeveynAdiKaydet(c: Context, ad: String) = sp(c).edit().putString("ebeveyn_adi", ad.trim().take(20)).apply()

    // Ebeveyn islem gunlugu: cihaz belgesindeki "ebeveynOlaylar" (son 30). Cocugun olaylarindan ayri tutulur.
    fun ebeveynOlayListe(c: Context, d: DocumentSnapshot?, metin: String): List<Map<String, Any>> {
        val kim = ebeveynAdi(c).ifEmpty { "Bir ebeveyn" }
        val yeni = ArrayList<Map<String, Any>>()
        yeni.add(mapOf("t" to System.currentTimeMillis(), "m" to kim + ": " + metin, "e" to true))
        val eski = (d?.get("ebeveynOlaylar") as? List<*>)?.mapNotNull { it as? Map<*, *> } ?: emptyList()
        for (m in eski.take(29)) {
            yeni.add(mapOf("t" to ((m["t"] as? Number)?.toLong() ?: 0L), "m" to ((m["m"] as? String) ?: ""), "e" to true))
        }
        return yeni
    }

    fun ebeveynOlayYaz(c: Context, ref: com.google.firebase.firestore.DocumentReference, d: DocumentSnapshot?, metin: String) {
        ref.update("ebeveynOlaylar", ebeveynOlayListe(c, d, metin))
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
        if (m["kullanim"] == false) l.add("Kullanım erişimi kapalı (süre takibi çalışmaz)")
        if (m["ustte"] == false) l.add("Üstte gösterme kapalı (engelleme çalışmaz)")
        if (m["koruma"] == false) l.add("Silme koruması kapalı (uygulama silinebilir)")
        if (m["pil"] == false) l.add("Pil kısıtlaması açık: çocuk telefonu uygulamayı arka planda kapatıyor, kilit/konum/bildirim gecikir. Çocuk uygulamasındaki kurulum adımından 'Pil kısıtlamasını kaldır'ı yapın.")
        if (m["konum"] == false) l.add("Konum izni yok veya sadece uygulama açıkken (çocuk telefonunda 'Her zaman izin ver' seçilmeli)")
        if (d.getBoolean("konumAcik") == false) l.add("Çocuğun telefonunda konum kapalı; konum gelmez")
        return l
    }

    fun saatYaz(t: Long): String =
        java.text.SimpleDateFormat("dd.MM HH:mm", Locale("tr")).format(Date(t))

    // Ebeveynin "Ek Sure Ver" ile verdigi gecici izin (kilit/uyku/ders/sure sinirlarini askiya alir)
    fun kilitIzinDk(d: DocumentSnapshot): Int = (ayarlar(d)["kilitIzinDk"] as? Number)?.toInt() ?: 0

    fun izinBugun(d: DocumentSnapshot): Boolean {
        val a = ayarlar(d)
        return kilitIzinDk(d) > 0 && ((a["kilitIzinGun"] as? Number)?.toInt() ?: 0) == bugun()
    }

    // Izin telefona ulasti mi (telefon kendi baslangic noktasini bildirdi mi)
    fun izinIletildi(d: DocumentSnapshot): Boolean {
        val z = (ayarlar(d)["kilitIzinZaman"] as? Number)?.toLong() ?: 0L
        return z > 0 && d.getLong("izinZaman") == z
    }

    // Su anki kullanim (saniye): telefonun son bildirdigi + o andan beri gecen (sadece sure sayiliyorsa)
    fun simdikiSn(d: DocumentSnapshot): Long {
        val simdi = System.currentTimeMillis()
        val ekranAcik = d.getBoolean("ekranAcik") ?: true
        val sayiyor = d.getBoolean("sayiyor") ?: ekranAcik
        val canli = cevrimici(d) && ekranAcik && sayiyor
        val taban = d.getLong("bugunSn") ?: bugunDk(d) * 60L
        val gecen = if (canli) ((simdi - (d.getLong("sonGorulme") ?: simdi)) / 1000L).coerceIn(0L, 150L) else 0L
        return taban + gecen
    }

    // Kalan izin (saniye). Telefona henuz ulasmadiysa tam sure doner (sayim telefonda baslar)
    fun izinKalanSn(d: DocumentSnapshot): Long {
        if (!izinBugun(d)) return 0L
        val toplam = kilitIzinDk(d) * 60L
        if (!izinIletildi(d)) return toplam
        val baz = d.getLong("izinBazSn") ?: 0L
        return (toplam - (simdikiSn(d) - baz).coerceAtLeast(0L)).coerceAtLeast(0L)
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
    // Tek hesap: ana listedeki kart ve cihaz ekrani ayni degeri gosterir (cocuk telefonuyla ayni kurallar)
    fun halkaDegerleri(d: DocumentSnapshot): HalkaDeger {
        val ekranAcik = d.getBoolean("ekranAcik") ?: true
        val sayiyor = d.getBoolean("sayiyor") ?: ekranAcik
        val cevrim = cevrimici(d)
        val durdu = if (!cevrim) "çevrimdışı" else if (!ekranAcik) "ekran kapalı · durdu" else if (!sayiyor) "beklemede · durdu" else ""
        fun renkSec(kalanSn: Long, oran: Float) = when {
            kalanSn <= 0 -> T.KIRMIZI
            kalanSn <= 300 || oran >= 0.75f -> T.TURUNCU
            else -> T.YESIL
        }
        val izin = izinKalanSn(d)
        if (izin > 0) {
            val toplam = kilitIzinDk(d) * 60L
            val oran = 1f - izin.toFloat() / toplam.toFloat()
            val etiket = if (!izinIletildi(d)) "telefona iletiliyor" else if (durdu.isNotEmpty()) durdu else "izin kalan"
            return HalkaDeger(oran, renkSec(izin, oran), ssFormat(izin), etiket)
        }
        if (kilitli(d)) return HalkaDeger(1f, T.KIRMIZI, "🔒", if (izinBugun(d)) "süre bitti · kilitli" else "kilitli")
        val sn = simdikiSn(d)
        val limit = limitBugun(d)
        if (limit <= 0) return HalkaDeger(0f, T.ANA, sure(sn / 60L), "bugün kullanım")
        val toplam = (limit + ekDk(d)) * 60L
        val kalan = (toplam - sn).coerceAtLeast(0L)
        if (kalan <= 0) return HalkaDeger(1f, T.KIRMIZI, "00:00", "süre doldu")
        val oran = 1f - kalan.toFloat() / toplam.toFloat()
        return HalkaDeger(oran, renkSec(kalan, oran), ssFormat(kalan), if (durdu.isNotEmpty()) durdu else "kalan süre")
    }
}

class HalkaDeger(val oran: Float, val renk: Int, val ust: String, val alt: String)
