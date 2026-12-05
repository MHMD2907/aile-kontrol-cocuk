// surum: 1.5.0 - M-ONUR Aile Cocuk Kontrol - bulut senkronizasyonu (istek siniri, bolgeler, olaylar, gecmis)
package com.monur.ailekontrol

import android.Manifest
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.os.BatteryManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.SetOptions
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

object Senkron {

    // Su an sure sayiliyor mu (ekran acik ve on planda sayilan bir uygulama var)
    @Volatile var sayiyor = false

    fun cihazRef(c: Context): DocumentReference =
        Bulut.db().collection("aileler").document(Ayarlar.aileId(c))
            .collection("cihazlar").document(Ayarlar.cihazId(c))

    fun eslestir(c: Context, kod: String, ad: String, sonuc: (Boolean, String) -> Unit) {
        Bulut.girisYap(c, {
            val eslesme = Bulut.db().collection("eslesme").document(kod)
            eslesme.get().addOnSuccessListener { d ->
                val aileId = d.getString("aileId")
                val zaman = d.getLong("olusturma") ?: 0L
                if (aileId.isNullOrEmpty()) {
                    sonuc(false, "Kod bulunamadi. Ebeveyn uygulamasindan yeni kod alin.")
                } else if (System.currentTimeMillis() - zaman > 15 * 60000L) {
                    sonuc(false, "Kodun suresi dolmus. Yeni kod alin.")
                } else {
                    // Once aileye uye ol (guvenlik kurallari sadece uyelere izin verir)
                    val devam = { uyeOldu: Boolean ->
                    Ayarlar.eslesmeKaydet(c, aileId, ad)
                    if (uyeOldu) Ayarlar.uyeKayitliKaydet(c, aileId)
                    val veri = hashMapOf<String, Any>(
                        "ad" to ad,
                        "model" to (Build.MANUFACTURER + " " + Build.MODEL),
                        "sonGorulme" to System.currentTimeMillis(),
                        "surum" to BuildConfig.VERSION_CODE,
                        "ayarlar" to yerelAyarlar(c)
                    )
                    cihazRef(c).set(veri, SetOptions.merge())
                        .addOnSuccessListener {
                            eslesme.delete()
                            uygulamaListesiGonder(c)
                            sonuc(true, "Aileye baglandi.")
                        }
                        .addOnFailureListener {
                            Ayarlar.eslesmeKaydet(c, "", "")
                            sonuc(false, it.message ?: "Yazma hatası")
                        }
                    }
                    // Kurallar henuz guncellenmediyse uyelik yazilamaz; eslestirme yine de devam eder
                    Bulut.uyeOl(aileId, kod, "cocuk", { devam(true) }, { devam(false) })
                }
            }.addOnFailureListener { sonuc(false, it.message ?: "Okuma hatasi") }
        }, { sonuc(false, it) })
    }

    fun yerelAyarlar(c: Context): HashMap<String, Any> = hashMapOf(
        "limitDk" to Ayarlar.gunlukLimitDk(c),
        "yatisBas" to Ayarlar.yatisBas(c),
        "yatisBit" to Ayarlar.yatisBit(c),
        "engelli" to Ayarlar.engelliler(c).toList(),
        "kilitli" to Ayarlar.kilitli(c),
        "pinHash" to Ayarlar.pinHash(c),
        "filtre" to Ayarlar.filtre(c)
    )

    // Sadece PIN'i buluta gonder (kurallari EZMEDEN)
    fun pinGonder(c: Context) {
        if (!Ayarlar.bagli(c)) return
        Bulut.girisYap(c, {
            cihazRef(c).update(mapOf<String, Any>("ayarlar.pinHash" to Ayarlar.pinHash(c), "ayarlar.pin" to FieldValue.delete()))
        })
    }

    fun ayarlariYukle(c: Context) {
        if (!Ayarlar.bagli(c)) return
        Bulut.girisYap(c, {
            cihazRef(c).set(hashMapOf("ayarlar" to yerelAyarlar(c)), SetOptions.merge())
        })
    }

    fun uzakAyarUygula(c: Context, d: DocumentSnapshot) {
        val ham = d.get("ayarlar") as? Map<*, *> ?: return
        // Ebeveyn yeni uygulama icin karar verdiyse (yeniler listesinden cikti) bekletmeyi kaldir;
        // bundan sonra acik/engelli durumu ebeveynin engelli listesine gore belirlenir
        val bulutYeniler = (d.get("yeniler") as? List<*>)?.filterIsInstance<String>()?.toSet() ?: emptySet()
        val karar = Ayarlar.onayIletilen(c).filter { !bulutYeniler.contains(it) }.toSet()
        if (karar.isNotEmpty()) {
            Ayarlar.onayBekleyenKaydet(c, Ayarlar.onayBekleyen(c) - karar)
            Ayarlar.onayIletilenKaydet(c, Ayarlar.onayIletilen(c) - karar)
        }
        (ham["limitDk"] as? Number)?.let { Ayarlar.limitKaydet(c, it.toInt()) }
        val bas = (ham["yatisBas"] as? Number)?.toInt()
        val bit = (ham["yatisBit"] as? Number)?.toInt()
        if (bas != null && bit != null) Ayarlar.yatisKaydet(c, bas, bit)
        (ham["engelli"] as? List<*>)?.let { l -> Ayarlar.engelliKaydet(c, l.filterIsInstance<String>().toSet()) }
        (ham["kilitli"] as? Boolean)?.let { Ayarlar.kilitliKaydet(c, it) }
        Ayarlar.kilitIzinKaydet(
            c,
            (ham["kilitIzinDk"] as? Number)?.toInt() ?: 0,
            (ham["kilitIzinGun"] as? Number)?.toInt() ?: 0,
            (ham["kilitIzinZaman"] as? Number)?.toLong() ?: 0L
        )
        val pinH = ham["pinHash"] as? String
        val eskiPin = ham["pin"] as? String
        if (!pinH.isNullOrEmpty()) {
            Ayarlar.pinHashKaydet(c, pinH)
        } else if (eskiPin != null && eskiPin.length >= 4) {
            // Eski surumden kalan duz PIN: ozete cevir ve buluttan sil
            Ayarlar.pinKaydet(c, eskiPin)
            pinGonder(c)
        }
        val ekDk = (ham["ekDk"] as? Number)?.toInt()
        val ekGun = (ham["ekGun"] as? Number)?.toInt()
        if (ekDk != null && ekGun != null) Ayarlar.ekKaydet(c, ekDk, ekGun)
        (ham["limitHs"] as? Number)?.let { Ayarlar.limitHsKaydet(c, it.toInt()) }
        Ayarlar.istekSinirKaydet(
            c,
            (ham["istekMaks"] as? Number)?.toInt() ?: Ayarlar.istekMaks(c),
            (ham["istekAra"] as? Number)?.toInt() ?: Ayarlar.istekAra(c)
        )
        val okBas = (ham["okulBas"] as? Number)?.toInt()
        val okBit = (ham["okulBit"] as? Number)?.toInt()
        if (okBas != null && okBit != null) Ayarlar.okulKaydet(c, okBas, okBit)
        Ayarlar.okulDersKaydet(c, ((ham["okulDers"] as? List<*>)?.filterIsInstance<String>() ?: emptyList()).joinToString(","))
        (ham["okulIzinli"] as? List<*>)?.let { l -> Ayarlar.okulIzinliKaydet(c, l.filterIsInstance<String>().toSet()) }
        (ham["uygLimit"] as? Map<*, *>)?.let { m ->
            val sonuc = HashMap<String, Int>()
            for ((k, v) in m) {
                val dk = (v as? Number)?.toInt() ?: continue
                if (k is String && dk > 0) sonuc[k] = dk
            }
            Ayarlar.uygLimitKaydet(c, sonuc)
        }
        (ham["yeniOnay"] as? Boolean)?.let { Ayarlar.yeniOnayKaydet(c, it) }
        (ham["filtre"] as? Boolean)?.let { Ayarlar.filtreKaydet(c, it) }
        (ham["herZaman"] as? List<*>)?.let { l -> Ayarlar.herZamanKaydet(c, l.filterIsInstance<String>().toSet()) }
        (ham["avatar"] as? String)?.let { Ayarlar.avatarKaydet(c, it) }
        run {
            val oyun = (ham["oyunLimit"] as? Number)?.toInt()
            val sosyal = (ham["sosyalLimit"] as? Number)?.toInt()
            if (oyun != null || sosyal != null) Ayarlar.kategoriKaydet(c, oyun ?: Ayarlar.oyunLimit(c), sosyal ?: Ayarlar.sosyalLimit(c))
        }
        (ham["bolgeler"] as? List<*>)?.let { l ->
            val j = JSONArray()
            for (b in l) {
                val m = b as? Map<*, *> ?: continue
                val o = JSONObject()
                o.put("ad", m["ad"] as? String ?: "Bolge")
                o.put("lat", (m["lat"] as? Number)?.toDouble() ?: continue)
                o.put("lng", (m["lng"] as? Number)?.toDouble() ?: continue)
                o.put("r", (m["r"] as? Number)?.toDouble() ?: 200.0)
                j.put(o)
            }
            Ayarlar.bolgelerKaydet(c, j.toString())
        }
        Ayarlar.canliBitisKaydet(c, d.getLong("canliBitis") ?: 0L)
        eskiGunleriTemizle(c, d)
        if (d.get("istek") == null) Ayarlar.istekZamaniKaydet(c, 0L)
    }

    // Gunluk kullanim gecmisinden 14 gunden eskileri sil (veri sismesin); gunde bir kez
    private var sonTemizlik = 0
    private fun eskiGunleriTemizle(c: Context, d: DocumentSnapshot) {
        val bugun = Ayarlar.bugunKod()
        if (sonTemizlik == bugun) return
        sonTemizlik = bugun
        val cal = Calendar.getInstance()
        cal.add(Calendar.DAY_OF_YEAR, -14)
        val sinir = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(cal.time).toInt()
        val silinecek = ArrayList<Any>()
        for (alan in listOf("gunluk", "gunlukDetay")) {
            val m = d.get(alan) as? Map<*, *> ?: continue
            for (k in m.keys) {
                val gun = (k as? String)?.toIntOrNull() ?: continue
                if (gun < sinir) {
                    silinecek.add(com.google.firebase.firestore.FieldPath.of(alan, k))
                    silinecek.add(FieldValue.delete())
                }
            }
        }
        if (silinecek.size >= 2) {
            try {
                val ilkAlan = silinecek[0] as com.google.firebase.firestore.FieldPath
                val ilkDeger = silinecek[1]
                cihazRef(c).update(ilkAlan, ilkDeger, *silinecek.drop(2).toTypedArray())
            } catch (e: Exception) {
            }
        }
    }

    // Ek sure istegi; sinirlara takilirsa aciklama doner
    fun istekEngeli(c: Context): String? {
        if (!Ayarlar.bagli(c)) return "Cihaz aileye bağlı değil."
        val maks = Ayarlar.istekMaks(c)
        if (maks <= 0) return "Ek süre isteme ebeveynin tarafından kapatıldı."
        val bekleyen = Ayarlar.istekZamani(c)
        if (bekleyen > 0 && System.currentTimeMillis() - bekleyen < 60 * 60000L) return "Önceki isteğin hâlâ cevap bekliyor."
        // Sadece suresi bitmis / kilitli / az kalmisken istenebilir
        val kalan = mevcutSureDk(c)
        if (kalan == -1L) return "Şu an telefonun serbest, ek süreye gerek yok."
        if (kalan > 5) return "Şu an " + kalan + " dk süren var. 5 dakikadan az kalınca isteyebilirsin."
        if (Ayarlar.istekSayisiBugun(c) >= maks) return "Bugünkü istek hakkın bitti (" + maks + " istek)."
        return null
    }

    // Cocugun su an kullanabilecegi sure (dk). -1 = hicbir sinir yok
    fun mevcutSureDk(c: Context): Long {
        val izin = Ayarlar.izinKalanSn(c)
        if (izin > 0) return (izin + 59) / 60
        // Kilit, uyku, ders saati veya dolan sure: telefon su an kapali
        val genel = KontrolServisi.ornek?.genelEngel()
        if (genel != null) return 0L
        if (Ayarlar.kilitli(c)) return 0L
        val limit = Ayarlar.etkinLimitDk(c)
        if (limit <= 0) return -1L
        return (limit - Kullanim.bugunDk(c)).coerceAtLeast(0L)
    }

    fun istekGonder(c: Context, dk: Int, sonuc: (Boolean, String) -> Unit) {
        val engel = istekEngeli(c)
        if (engel != null) {
            sonuc(false, engel)
            return
        }
        Bulut.girisYap(c, {
            val simdi = System.currentTimeMillis()
            cihazRef(c).set(hashMapOf("istek" to hashMapOf("dk" to dk, "zaman" to simdi)), SetOptions.merge())
                .addOnSuccessListener {
                    Ayarlar.istekZamaniKaydet(c, simdi)
                    Ayarlar.istekSay(c)
                    olayEkle(c, dk.toString() + " dk ek sure istedi")
                    sonuc(true, "Istegin ebeveynine gonderildi")
                }
                .addOnFailureListener { sonuc(false, "Gonderilemedi, internet baglantisini kontrol et") }
        }, { sonuc(false, "Gonderilemedi, internet baglantisini kontrol et") })
    }

    // Olay gecmisi: son 30 olay buluta yazilir
    fun olayEkle(c: Context, metin: String) {
        val eski = try {
            JSONArray(Ayarlar.olaylarJson(c))
        } catch (e: Exception) {
            JSONArray()
        }
        val yeni = JSONArray()
        val o = JSONObject()
        o.put("t", System.currentTimeMillis())
        o.put("m", metin)
        yeni.put(o)
        for (i in 0 until minOf(eski.length(), 29)) yeni.put(eski.getJSONObject(i))
        Ayarlar.olaylarKaydet(c, yeni.toString())
        if (!Ayarlar.bagli(c)) return
        val liste = ArrayList<HashMap<String, Any>>()
        for (i in 0 until yeni.length()) {
            val x = yeni.getJSONObject(i)
            liste.add(hashMapOf<String, Any>("t" to x.getLong("t"), "m" to x.getString("m")))
        }
        Bulut.girisYap(c, {
            cihazRef(c).set(hashMapOf("olaylar" to liste), SetOptions.merge())
        })
    }

    @Suppress("DEPRECATION")
    fun durumGonder(c: Context) {
        if (!Ayarlar.bagli(c)) return
        Kullanim.sifirla()
        val k = Kullanim.bugun(c)
        val toplam = k.toplamMs
        val liste = ArrayList<HashMap<String, Any>>()
        for ((p, ms) in k.uygMs.entries.sortedByDescending { it.value }) {
            if (ms >= 60000 && liste.size < 20) {
                liste.add(hashMapOf<String, Any>("ad" to etiket(c, p), "p" to p, "dk" to ms / 60000))
            }
        }
        val veri = hashMapOf<String, Any>(
            "sonGorulme" to System.currentTimeMillis(),
            "bugunDk" to toplam / 60000,
            "bugunSn" to toplam / 1000,
            "sayiyor" to sayiyor,
            "uid" to (com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid ?: ""),
            "izinBazSn" to Ayarlar.kilitIzinBazSn(c),
            "izinZaman" to Ayarlar.kilitIzinZaman(c),
            "ekranAcik" to ((c.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager).isInteractive),
            "kullanim" to liste,
            "surum" to BuildConfig.VERSION_CODE,
            "izinler" to Izinler.ozet(c),
            "gunluk" to hashMapOf(Ayarlar.bugunKod().toString() to toplam / 60000),
            "gunlukDetay" to hashMapOf(Ayarlar.bugunKod().toString() to liste),
            "bolge" to Ayarlar.bolgeDurum(c),
            "konumAcik" to try { androidx.core.location.LocationManagerCompat.isLocationEnabled(c.getSystemService(Context.LOCATION_SERVICE) as android.location.LocationManager) } catch (e: Exception) { true }
        )
        try {
            val bm = c.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            veri["pil"] = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            veri["sarj"] = bm.isCharging
        } catch (e: Exception) {
        }
        cihazRef(c).set(veri, SetOptions.merge())
    }

    @Suppress("DEPRECATION")
    fun launcherUygulamalari(c: Context): List<Pair<String, String>> {
        val pm = c.packageManager
        val ana = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(ana, 0)
            .map { Pair(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
            .distinctBy { it.first }
            .filter { it.first != c.packageName }
            .sortedBy { it.second.lowercase() }
    }

    fun uygulamaListesiGonder(c: Context) {
        if (!Ayarlar.bagli(c)) return
        val liste = launcherUygulamalari(c).map { hashMapOf("p" to it.first, "ad" to it.second) }
        cihazRef(c).set(hashMapOf("uygulamalar" to liste), SetOptions.merge())
    }

    // Yeni yuklenen uygulamalari bul; onay aciksa engelle ve ebeveyne bildir
    fun yeniUygulamaKontrol(c: Context) {
        val simdiki = launcherUygulamalari(c)
        val paketler = simdiki.map { it.first }.toSet()
        val bilinen = Ayarlar.bilinenUygulamalar(c)
        Ayarlar.bilinenKaydet(c, paketler)
        // Kaldirilan uygulamalar bekleme listesinden duser
        val bek = Ayarlar.onayBekleyen(c)
        if (bek.any { !paketler.contains(it) }) {
            Ayarlar.onayBekleyenKaydet(c, bek.filter { paketler.contains(it) }.toSet())
            Ayarlar.onayIletilenKaydet(c, Ayarlar.onayIletilen(c).filter { paketler.contains(it) }.toSet())
        }
        if (!Ayarlar.bagli(c)) return
        // Daha once buluta iletilemeyenleri tekrar gonder
        for (p in Ayarlar.onayBekleyen(c) - Ayarlar.onayIletilen(c)) onayIlet(c, p)
        if (bilinen.isEmpty()) return
        val yeniler = simdiki.filter { !bilinen.contains(it.first) }
        if (yeniler.isEmpty()) return
        uygulamaListesiGonder(c)
        for ((p, ad) in yeniler) {
            if (Ayarlar.yeniOnay(c)) {
                Ayarlar.onayBekleyenKaydet(c, Ayarlar.onayBekleyen(c) + p)
                onayIlet(c, p)
                olayEkle(c, "Yeni uygulama yuklendi: " + ad + " (onay bekliyor)")
            } else {
                Bulut.girisYap(c, {
                    cihazRef(c).update("yeniler", FieldValue.arrayUnion(p))
                })
                olayEkle(c, "Yeni uygulama yuklendi: " + ad)
            }
        }
    }

    private fun onayIlet(c: Context, p: String) {
        Bulut.girisYap(c, {
            cihazRef(c).update(
                mapOf<String, Any>(
                    "ayarlar.engelli" to FieldValue.arrayUnion(p),
                    "yeniler" to FieldValue.arrayUnion(p)
                )
            ).addOnSuccessListener { Ayarlar.onayIletilenKaydet(c, Ayarlar.onayIletilen(c) + p) }
        })
    }

    fun konumGonder(c: Context) {
        if (!Ayarlar.bagli(c)) return
        val ince = ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_FINE_LOCATION)
        val kaba = ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_COARSE_LOCATION)
        if (ince != PackageManager.PERMISSION_GRANTED && kaba != PackageManager.PERMISSION_GRANTED) return
        try {
            LocationServices.getFusedLocationProviderClient(c)
                .getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
                .addOnSuccessListener { l ->
                    if (l != null) {
                        konumYaz(c, l, System.currentTimeMillis())
                    } else {
                        // Anlik konum bulunamadi (kapali alan vb.): telefonun bildigi son konumu gonder
                        try {
                            LocationServices.getFusedLocationProviderClient(c).lastLocation
                                .addOnSuccessListener { s -> if (s != null) konumYaz(c, s, s.time) }
                        } catch (e: SecurityException) {
                        }
                    }
                }
        } catch (e: SecurityException) {
        }
    }

    private fun konumYaz(c: Context, l: Location, zaman: Long) {
        val konum = hashMapOf<String, Any>(
            "lat" to l.latitude,
            "lng" to l.longitude,
            "dogruluk" to l.accuracy.toDouble(),
            "zaman" to zaman
        )
        cihazRef(c).set(hashMapOf("konum" to konum), SetOptions.merge())
        if (System.currentTimeMillis() - zaman < 10 * 60000L) bolgeKontrol(c, l)
    }

    // Ev / okul gibi bolgelere giris-cikis
    private fun bolgeKontrol(c: Context, l: Location) {
        if (l.accuracy > 150f) return
        val bolgeler = try {
            JSONArray(Ayarlar.bolgelerJson(c))
        } catch (e: Exception) {
            JSONArray()
        }
        var icinde = ""
        val sonuc = FloatArray(1)
        for (i in 0 until bolgeler.length()) {
            val b = bolgeler.getJSONObject(i)
            Location.distanceBetween(l.latitude, l.longitude, b.getDouble("lat"), b.getDouble("lng"), sonuc)
            if (sonuc[0] <= b.optDouble("r", 200.0)) {
                icinde = b.optString("ad", "Bolge")
                break
            }
        }
        val onceki = Ayarlar.bolgeDurum(c)
        if (onceki == icinde) return
        Ayarlar.bolgeDurumKaydet(c, icinde)
        if (onceki == "?") return
        if (onceki.isNotEmpty()) olayEkle(c, onceki + " bolgesinden cikti")
        if (icinde.isNotEmpty()) olayEkle(c, icinde + " bolgesine vardi")
    }

    fun sureYaz(dk: Long): String = if (dk >= 60) (dk / 60).toString() + " sa" + (if (dk % 60 > 0) " " + (dk % 60) + " dk" else "") else dk.toString() + " dk"

    @Suppress("DEPRECATION")
    fun etiket(c: Context, pkg: String): String = try {
        c.packageManager.getApplicationLabel(c.packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (e: Exception) {
        pkg
    }
}
