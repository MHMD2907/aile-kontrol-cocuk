// surum: 1.1.0 - M-ONUR Aile Cocuk Kontrol - ayarlar (ek sure, istek siniri, okul, bolgeler, uygulama limiti)
package com.monur.ailekontrol

import android.content.Context
import android.text.InputType
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

object Ayarlar {

    private fun sp(c: Context) = c.getSharedPreferences("aile_ayarlar", Context.MODE_PRIVATE)

    // PIN sadece ozet (SHA-256) olarak tutulur; duz PIN ne telefonda ne bulutta saklanir
    fun pinOzet(pin: String): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        return md.digest(("monur-aile:" + pin).toByteArray()).joinToString("") { "%02x".format(it) }
    }
    fun pinHash(c: Context): String {
        val eski = sp(c).getString("pin", "") ?: ""
        if (eski.isNotEmpty()) { // eski surumden kalan duz PIN'i ozete cevir
            sp(c).edit().putString("pin_hash", pinOzet(eski)).remove("pin").apply()
        }
        return sp(c).getString("pin_hash", "") ?: ""
    }
    fun pinVar(c: Context): Boolean = pinHash(c).isNotEmpty()
    fun pinDogru(c: Context, pin: String): Boolean = pinVar(c) && pinOzet(pin) == pinHash(c)
    fun pinKaydet(c: Context, p: String) = sp(c).edit().putString("pin_hash", pinOzet(p)).remove("pin").apply()
    fun pinHashKaydet(c: Context, h: String) = sp(c).edit().putString("pin_hash", h).remove("pin").apply()

    // 0 = limitsiz
    fun gunlukLimitDk(c: Context): Int = sp(c).getInt("limit_dk", 0)
    fun limitKaydet(c: Context, dk: Int) = sp(c).edit().putInt("limit_dk", dk).apply()

    // gunun dakikasi, -1 = kapali
    fun yatisBas(c: Context): Int = sp(c).getInt("yatis_bas", -1)
    fun yatisBit(c: Context): Int = sp(c).getInt("yatis_bit", -1)
    fun yatisKaydet(c: Context, bas: Int, bit: Int) =
        sp(c).edit().putInt("yatis_bas", bas).putInt("yatis_bit", bit).apply()

    fun engelliler(c: Context): Set<String> = sp(c).getStringSet("engelli", emptySet()) ?: emptySet()
    fun engelliKaydet(c: Context, set: Set<String>) = sp(c).edit().putStringSet("engelli", HashSet(set)).apply()

    fun geciciIzinBitis(c: Context): Long = sp(c).getLong("gecici_izin", 0L)
    fun geciciIzinVer(c: Context, dk: Int) =
        sp(c).edit().putLong("gecici_izin", System.currentTimeMillis() + dk * 60000L).apply()

    // Uzaktan kilit (ebeveyn uygulamasindan)
    fun kilitli(c: Context): Boolean = sp(c).getBoolean("kilitli", false)
    fun kilitliKaydet(c: Context, k: Boolean) = sp(c).edit().putBoolean("kilitli", k).apply()

    // Ebeveynin "Ek Sure Ver" ile verdigi gecici izin: kilit, uyku, ders ve sure sinirlarini
    // verilen dakika kadar (gercek kullanim) askiya alir, bitince kurallar kaldigi yerden devam eder.
    // Baslangic noktasi (bazSn) izin TELEFONA ULASTIGI anda telefonun kendi kullanimindan alinir.
    fun kilitIzinDk(c: Context): Int = sp(c).getInt("kilit_izin_dk", 0)
    fun kilitIzinBazSn(c: Context): Long = sp(c).getLong("kilit_izin_baz_sn", 0L)
    fun kilitIzinGun(c: Context): Int = sp(c).getInt("kilit_izin_gun", 0)
    fun kilitIzinZaman(c: Context): Long = sp(c).getLong("kilit_izin_zaman", 0L)
    fun kilitIzinKaydet(c: Context, dk: Int, gun: Int, zaman: Long) {
        val e = sp(c).edit().putInt("kilit_izin_dk", dk).putInt("kilit_izin_gun", gun)
        if (zaman != kilitIzinZaman(c)) {
            e.putLong("kilit_izin_zaman", zaman)
            e.putLong("kilit_izin_baz_sn", if (dk > 0) { Kullanim.sifirla(); Kullanim.bugunSn(c) } else 0L)
        }
        e.apply()
    }
    // Kalan izin (saniye), 0 = izin yok/bitti
    fun izinKalanSn(c: Context, bugunSn: Long = Kullanim.bugunSn(c)): Long {
        val dk = kilitIzinDk(c)
        if (dk <= 0 || kilitIzinGun(c) != bugunKod()) return 0L
        return (dk * 60L - (bugunSn - kilitIzinBazSn(c)).coerceAtLeast(0L)).coerceAtLeast(0L)
    }
    fun izinBugunVerildi(c: Context): Boolean = kilitIzinDk(c) > 0 && kilitIzinGun(c) == bugunKod()
    fun uyariIzinZaman(c: Context): Long = sp(c).getLong("uyari_izin_zaman", 0L)
    fun uyariIzinZamanKaydet(c: Context, t: Long) = sp(c).edit().putLong("uyari_izin_zaman", t).apply()

    // Aile baglantisi
    fun aileId(c: Context): String = sp(c).getString("aile_id", "") ?: ""
    fun cihazAdi(c: Context): String = sp(c).getString("cihaz_adi", "") ?: ""
    fun bagli(c: Context): Boolean = aileId(c).isNotEmpty()
    fun eslesmeKaydet(c: Context, aileId: String, ad: String) =
        sp(c).edit().putString("aile_id", aileId).putString("cihaz_adi", ad).apply()

    fun cihazId(c: Context): String {
        var id = sp(c).getString("cihaz_id", "") ?: ""
        if (id.isEmpty()) {
            id = java.util.UUID.randomUUID().toString().replace("-", "").take(20)
            sp(c).edit().putString("cihaz_id", id).apply()
        }
        return id
    }

    fun sonKonumIstegi(c: Context): Long = sp(c).getLong("son_konum_istegi", 0L)
    fun sonKonumIstegiKaydet(c: Context, t: Long) = sp(c).edit().putLong("son_konum_istegi", t).apply()

    // Ebeveynin verdigi bugune ozel ek sure
    fun bugunKod(): Int = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date()).toInt()
    fun ekKaydet(c: Context, dk: Int, gun: Int) = sp(c).edit().putInt("ek_dk", dk).putInt("ek_gun", gun).apply()
    fun ekDk(c: Context): Int = if (sp(c).getInt("ek_gun", 0) == bugunKod()) sp(c).getInt("ek_dk", 0) else 0

    // Hafta sonu limiti (-1 = hafta ici ile ayni)
    fun limitHs(c: Context): Int = sp(c).getInt("limit_hs", -1)
    fun limitHsKaydet(c: Context, dk: Int) = sp(c).edit().putInt("limit_hs", dk).apply()

    fun haftaSonu(): Boolean {
        val g = java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_WEEK)
        return g == java.util.Calendar.SATURDAY || g == java.util.Calendar.SUNDAY
    }

    // Bugun gecerli temel limit (0 = limitsiz)
    fun bugunkuLimitDk(c: Context): Int {
        val hs = limitHs(c)
        return if (haftaSonu() && hs >= 0) hs else gunlukLimitDk(c)
    }

    // Limit + bugunku ek sure (0 = limitsiz)
    fun etkinLimitDk(c: Context): Int {
        val l = bugunkuLimitDk(c)
        return if (l > 0) l + ekDk(c) else 0
    }

    // Ek sure istegi sinirlari
    fun istekMaks(c: Context): Int = sp(c).getInt("istek_maks", 3)
    fun istekAra(c: Context): Int = sp(c).getInt("istek_ara", 30)
    fun istekSinirKaydet(c: Context, maks: Int, ara: Int) =
        sp(c).edit().putInt("istek_maks", maks).putInt("istek_ara", ara).apply()
    fun istekSayisiBugun(c: Context): Int =
        if (sp(c).getInt("istek_gun", 0) == bugunKod()) sp(c).getInt("istek_sayi", 0) else 0
    fun istekSay(c: Context) =
        sp(c).edit().putInt("istek_gun", bugunKod()).putInt("istek_sayi", istekSayisiBugun(c) + 1)
            .putLong("son_istek", System.currentTimeMillis()).apply()
    fun sonIstek(c: Context): Long = sp(c).getLong("son_istek", 0L)

    // Okul saati (hafta ici), gunun dakikasi, -1 = kapali
    fun okulBas(c: Context): Int = sp(c).getInt("okul_bas", -1)
    fun okulBit(c: Context): Int = sp(c).getInt("okul_bit", -1)
    fun okulKaydet(c: Context, bas: Int, bit: Int) = sp(c).edit().putInt("okul_bas", bas).putInt("okul_bit", bit).apply()
    // Ders programi: "bas-bit,bas-bit" (dakika). Bos ise okulBas-okulBit tek blok sayilir.
    fun okulDers(c: Context): List<Pair<Int, Int>> = (sp(c).getString("okul_ders", "") ?: "")
        .split(",").mapNotNull { p -> val x = p.split("-"); if (x.size == 2) (x[0].toIntOrNull() ?: -1) to (x[1].toIntOrNull() ?: -1) else null }
        .filter { it.first >= 0 && it.second > it.first }
    fun okulDersKaydet(c: Context, s: String) = sp(c).edit().putString("okul_ders", s).apply()
    fun okulIzinli(c: Context): Set<String> = sp(c).getStringSet("okul_izinli", emptySet()) ?: emptySet()
    fun okulIzinliKaydet(c: Context, s: Set<String>) = sp(c).edit().putStringSet("okul_izinli", HashSet(s)).apply()

    // Uygulama bazinda gunluk limit: paket -> dakika (JSON)
    fun uygLimit(c: Context): Map<String, Int> {
        val m = HashMap<String, Int>()
        try {
            val j = org.json.JSONObject(sp(c).getString("uyg_limit", "{}") ?: "{}")
            for (k in j.keys()) m[k] = j.getInt(k)
        } catch (e: Exception) {
        }
        return m
    }
    fun uygLimitKaydet(c: Context, m: Map<String, Int>) {
        val j = org.json.JSONObject()
        for ((k, v) in m) j.put(k, v)
        sp(c).edit().putString("uyg_limit", j.toString()).apply()
    }

    // Yeni uygulama onayi
    // Ebeveyn korumayi bilerek kaldirdiysa bu kurcalama sayilmaz
    fun korumaSerbest(c: Context): Boolean = sp(c).getBoolean("koruma_serbest", false)
    fun korumaSerbestKaydet(c: Context, b: Boolean) = sp(c).edit().putBoolean("koruma_serbest", b).apply()
    // Gelismis koruma uyarisini cocuk ekraninda gizle
    fun erisimUyariGizli(c: Context): Boolean = sp(c).getBoolean("erisim_uyari_gizli", false)
    fun erisimUyariGizliKaydet(c: Context) = sp(c).edit().putBoolean("erisim_uyari_gizli", true).apply()
    // Aileye uye kaydi yapildi mi (guvenlik kurallari icin)
    fun uyeKayitli(c: Context): String = sp(c).getString("uye_kayitli", "") ?: ""
    fun uyeKayitliKaydet(c: Context, s: String) = sp(c).edit().putString("uye_kayitli", s).apply()
    // Son bilinen izin durumu (servis yeniden baslasa da kurcalama yakalansin)
    fun sonIzinOzet(c: Context): String = sp(c).getString("son_izin_ozet", "") ?: ""
    fun sonIzinOzetKaydet(c: Context, s: String) = sp(c).edit().putString("son_izin_ozet", s).apply()
    fun kurcalama(c: Context): Boolean = sp(c).getBoolean("kurcalama", false)
    fun kurcalamaKaydet(c: Context, b: Boolean) = sp(c).edit().putBoolean("kurcalama", b).apply()
    fun sonIstekCevap(c: Context): Long = sp(c).getLong("son_istek_cevap", 0L)
    fun sonIstekCevapKaydet(c: Context, t: Long) = sp(c).edit().putLong("son_istek_cevap", t).apply()
    fun istekSonucMetin(c: Context): String = sp(c).getString("istek_sonuc", "") ?: ""
    fun istekSonucKaydet(c: Context, m: String, t: Long) = sp(c).edit().putString("istek_sonuc", m).putLong("istek_sonuc_t", t).putBoolean("istek_sonuc_ok", false).apply()
    fun istekSonucZaman(c: Context): Long = sp(c).getLong("istek_sonuc_t", 0L)
    fun istekSonucOkundu(c: Context): Boolean = sp(c).getBoolean("istek_sonuc_ok", true)
    fun istekSonucOkunduKaydet(c: Context, b: Boolean) = sp(c).edit().putBoolean("istek_sonuc_ok", b).apply()
    fun yeniOnay(c: Context): Boolean = sp(c).getBoolean("yeni_onay", false)
    fun yeniOnayKaydet(c: Context, b: Boolean) = sp(c).edit().putBoolean("yeni_onay", b).apply()
    // Ebeveyn karari gelene kadar telefonda kilitli tutulan yeni uygulamalar (internet olmasa da gecerli)
    fun onayBekleyen(c: Context): Set<String> = sp(c).getStringSet("onay_bek", emptySet()) ?: emptySet()
    fun onayBekleyenKaydet(c: Context, s: Set<String>) = sp(c).edit().putStringSet("onay_bek", HashSet(s)).apply()
    // Buluta ulastirilmis bekleyenler (karar ancak bunlar icin okunur)
    fun onayIletilen(c: Context): Set<String> = sp(c).getStringSet("onay_ilet", emptySet()) ?: emptySet()
    fun onayIletilenKaydet(c: Context, s: Set<String>) = sp(c).edit().putStringSet("onay_ilet", HashSet(s)).apply()
    fun bilinenUygulamalar(c: Context): Set<String> = sp(c).getStringSet("bilinen_uyg", emptySet()) ?: emptySet()
    fun bilinenKaydet(c: Context, s: Set<String>) = sp(c).edit().putStringSet("bilinen_uyg", HashSet(s)).apply()

    // Guvenli bolgeler (JSON dizi: ad, lat, lng, r)
    fun bolgelerJson(c: Context): String = sp(c).getString("bolgeler", "[]") ?: "[]"
    fun bolgelerKaydet(c: Context, json: String) = sp(c).edit().putString("bolgeler", json).apply()
    fun bolgeDurum(c: Context): String = sp(c).getString("bolge_durum", "?") ?: "?"
    fun bolgeDurumKaydet(c: Context, ad: String) = sp(c).edit().putString("bolge_durum", ad).apply()

    // Telefonu caldir
    fun sonCaldir(c: Context): Long = sp(c).getLong("son_caldir", 0L)
    fun sonCaldirKaydet(c: Context, t: Long) = sp(c).edit().putLong("son_caldir", t).apply()

    // Olay gecmisi (JSON dizi: t, m) - son 30
    fun olaylarJson(c: Context): String = sp(c).getString("olaylar", "[]") ?: "[]"
    fun olaylarKaydet(c: Context, json: String) = sp(c).edit().putString("olaylar", json).apply()

    // Icerik filtresi (ebeveynden)
    fun filtre(c: Context): Boolean = sp(c).getBoolean("filtre", false)
    fun filtreKaydet(c: Context, b: Boolean) = sp(c).edit().putBoolean("filtre", b).apply()

    // Her zaman acik (acil) uygulamalar
    fun herZaman(c: Context): Set<String> = sp(c).getStringSet("her_zaman", emptySet()) ?: emptySet()
    fun herZamanKaydet(c: Context, s: Set<String>) = sp(c).edit().putStringSet("her_zaman", HashSet(s)).apply()

    // Kategori (grup) gunluk limitleri: 0 = limitsiz
    fun oyunLimit(c: Context): Int = sp(c).getInt("oyun_limit", 0)
    fun sosyalLimit(c: Context): Int = sp(c).getInt("sosyal_limit", 0)
    fun kategoriKaydet(c: Context, oyun: Int, sosyal: Int) =
        sp(c).edit().putInt("oyun_limit", oyun).putInt("sosyal_limit", sosyal).apply()

    // Avatar (emoji)
    fun avatar(c: Context): String = sp(c).getString("avatar", "") ?: ""
    fun avatarKaydet(c: Context, a: String) = sp(c).edit().putString("avatar", a).apply()

    // 5 dk kaldi uyarisi (gun basina bir kez)
    fun uyari5Gun(c: Context): Int = sp(c).getInt("uyari5_gun", 0)
    fun uyari5GunKaydet(c: Context, g: Int) = sp(c).edit().putInt("uyari5_gun", g).apply()

    // Ebeveynin uzaktan koruma kaldirma komutu (son islenen zaman)
    fun sonKorumaKaldir(c: Context): Long = sp(c).getLong("son_koruma_kaldir", 0L)
    fun sonKorumaKaldirKaydet(c: Context, t: Long) = sp(c).edit().putLong("son_koruma_kaldir", t).apply()

    // Canli takip (ebeveyn haritayi acikken)
    fun canliBitis(c: Context): Long = sp(c).getLong("canli_bitis", 0L)
    fun canliBitisKaydet(c: Context, t: Long) = sp(c).edit().putLong("canli_bitis", t).apply()

    // Ek sure istegi
    fun istekZamani(c: Context): Long = sp(c).getLong("istek_zaman", 0L)
    fun istekZamaniKaydet(c: Context, t: Long) = sp(c).edit().putLong("istek_zaman", t).apply()
}

fun pinSor(a: AppCompatActivity, basarili: () -> Unit) {
    val et = EditText(a)
    et.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
    AlertDialog.Builder(a)
        .setTitle("Ebeveyn PIN")
        .setView(et)
        .setPositiveButton("Tamam") { _, _ ->
            if (Ayarlar.pinDogru(a, et.text.toString())) {
                basarili()
            } else {
                Toast.makeText(a, "PIN hatali", Toast.LENGTH_SHORT).show()
            }
        }
        .setNegativeButton("İptal", null)
        .show()
}

fun pinBelirle(a: AppCompatActivity, bitti: () -> Unit) {
    val et = EditText(a)
    et.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
    AlertDialog.Builder(a)
        .setTitle("Yeni ebeveyn PIN (en az 4 rakam)")
        .setView(et)
        .setPositiveButton("Kaydet") { _, _ ->
            val p = et.text.toString()
            if (p.length >= 4) {
                Ayarlar.pinKaydet(a, p)
                Toast.makeText(a, "PIN kaydedildi", Toast.LENGTH_SHORT).show()
                bitti()
            } else {
                Toast.makeText(a, "En az 4 rakam girin", Toast.LENGTH_SHORT).show()
            }
        }
        .setNegativeButton("İptal", null)
        .show()
}
