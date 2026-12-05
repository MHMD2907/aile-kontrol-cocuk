// surum: 1.7.0 - M-ONUR Aile Cocuk Kontrol (cocuk) - ana ekran (kurulum sihirbazi + sade gorunum)
package com.monur.ailekontrol

import android.Manifest
import android.app.admin.DevicePolicyManager
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.net.URL
import java.util.Calendar
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private lateinit var sayfa: Sayfa
    private val zamanlayici = Handler(Looper.getMainLooper())
    private val tazele = object : Runnable {
        override fun run() {
            ciz()
            zamanlayici.postDelayed(this, 30000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sayfa = T.sayfa(this, "Aile Çocuk Kontrol", "")
        sayfa.sag.text = "⚙"
        sayfa.sag.visibility = View.VISIBLE
        sayfa.sag.setOnClickListener { ebeveynAyarlari() }
        setContentView(sayfa.kok)
        bildirimIzniIste()
        guncellemeKontrol()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    private var sonucDialogAcik = false

    // Ebeveynin cevabi okunmadiysa kapanmayan pencere goster
    private fun istekSonucGoster() {
        if (sonucDialogAcik || Ayarlar.istekSonucOkundu(this)) return
        val metin = Ayarlar.istekSonucMetin(this)
        if (metin.isEmpty()) return
        sonucDialogAcik = true
        val red = metin.contains("reddetti")
        AlertDialog.Builder(this)
            .setTitle(if (red) "❌ İsteğin reddedildi" else "✅ İsteğin onaylandı")
            .setMessage(metin)
            .setCancelable(false)
            .setPositiveButton("Tamam") { _, _ ->
                Ayarlar.istekSonucOkunduKaydet(this, true)
                sonucDialogAcik = false
                ciz()
            }
            .show()
    }

    override fun onResume() {
        super.onResume()
        istekSonucGoster()
        servisiBaslat()
        filtreSenkron()
        zamanlayici.removeCallbacks(tazele)
        zamanlayici.post(tazele)
    }

    private var filtreSoruldu = false

    private fun filtreSenkron() {
        try {
            if (Ayarlar.filtre(this)) {
                val niyet = VpnService.prepare(this)
                if (niyet == null) {
                    // Izin zaten var -> baslat
                    startService(Intent(this, FiltreVpnServisi::class.java))
                } else if (!filtreSoruldu) {
                    // Izni oturumda sadece bir kez sor, dongu olmasin
                    filtreSoruldu = true
                    AlertDialog.Builder(this)
                        .setTitle("İçerik filtresi")
                        .setMessage("Ebeveyn, zararlı ve yetişkin siteleri engellemek için içerik filtresini açtı. Bunun için bir kez VPN izni gerekiyor. İzin vermek ister misiniz?")
                        .setPositiveButton("İzin ver") { _, _ ->
                            try {
                                startActivityForResult(niyet, 9)
                            } catch (e: Exception) {
                            }
                        }
                        .setNegativeButton("Şimdi değil", null)
                        .show()
                }
            } else {
                startService(Intent(this, FiltreVpnServisi::class.java).setAction("dur"))
            }
        } catch (e: Exception) {
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 9 && resultCode == RESULT_OK) {
            startService(Intent(this, FiltreVpnServisi::class.java))
        }
    }

    override fun onPause() {
        zamanlayici.removeCallbacks(tazele)
        super.onPause()
    }

    private fun ciz() {
        sayfa.icerik.removeAllViews()
        if (Izinler.kurulumTamam(this)) anaGorunum() else sihirbaz()
    }

    // ================= Kurulum sihirbazi =================

    private fun sihirbaz() {
        sayfa.altBaslik.text = "Kurulum · v" + BuildConfig.VERSION_CODE
        val giris = T.kart(this)
        giris.addView(T.yazi(this, "Kurulumu tamamlayalım", 20f, T.YAZI, true))
        val a = T.yazi(this, "Bu adimlari ebeveyninle birlikte sirayla yap. Hepsi bitince bu ekran sadelesecek.", 14f, T.SOLUK)
        a.setPadding(0, T.dp(this, 6), 0, 0)
        giris.addView(a)
        sayfa.icerik.addView(giris, T.genis(T.dp(this, 14)))

        val bagli = Ayarlar.bagli(this)
        val adimlar = listOf(
            Adim("Aileye bağlan", "Ebeveyn uygulamasindaki '+ Cihaz Ekle' kodunu gir.", bagli, "Bağlan") { aileyeBaglan() },
            Adim("Kullanım erişimi", "Sure takibi icin. Listede 'Aile Cocuk Kontrol'u bulup ac.", Izinler.kullanim(this), "İzin ver") {
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            },
            Adim("Üstte gösterme", "Engel ekraninin acilabilmesi icin.", Izinler.ustte(this), "İzin ver") {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + packageName)))
            },
            Adim("Konum (her zaman)", "Ebeveynin konumu gorebilmesi icin. 'Her zaman izin ver'i sec.",
                Izinler.konum(this) && Izinler.arkaPlanKonum(this), "İzin ver") { konumIzniIste() },
            Adim("Silme koruması", "Uygulamanin ebeveyn izni olmadan silinmesini engeller.", Izinler.koruma(this), "Etkinleştir") {
                yoneticiIste()
            },
            Adim("Pil kısıtlamasını kaldır", "Telefon uygulamayı arka planda kapatmasın; kilit, konum ve bildirimler hemen çalışsın. Açılan pencerede 'İzin ver' deyin.", Izinler.pilMuaf(this), "Kaldır") {
                pilIzniIste()
            },
            Adim("Gelişmiş koruma (önerilir)", "Engellenen video uygulaması küçük pencerede açık kalmasın. Açılan listede 'Yüklü uygulamalar' > 'Aile Çocuk Kontrol - Gelişmiş koruma'yı açın. Ekrandaki yazıları okumaz.", Izinler.erisim(this), "Aç") {
                erisimAc()
            }
        )
        var ilkEksik = true
        for ((i, adim) in adimlar.withIndex()) {
            sayfa.icerik.addView(adimKarti(i + 1, adim, !adim.tamam && ilkEksik), T.genis(T.dp(this, 10)))
            if (!adim.tamam) ilkEksik = false
        }
    }

    private class Adim(val baslik: String, val aciklama: String, val tamam: Boolean, val buton: String, val eylem: () -> Unit)

    private fun adimKarti(no: Int, adim: Adim, sirada: Boolean): View {
        val k = T.kart(this)
        val satir = LinearLayout(this)
        satir.orientation = LinearLayout.HORIZONTAL
        satir.gravity = Gravity.CENTER_VERTICAL

        val numara = T.yazi(this, if (adim.tamam) "✓" else no.toString(), 16f, if (adim.tamam || sirada) android.graphics.Color.WHITE else T.SOLUK, true)
        numara.gravity = Gravity.CENTER
        val renk = when {
            adim.tamam -> T.YESIL
            sirada -> T.ANA
            else -> T.CIZGI
        }
        numara.background = T.sekil(renk, T.dp(this, 18).toFloat())
        satir.addView(numara, LinearLayout.LayoutParams(T.dp(this, 36), T.dp(this, 36)))

        val metin = LinearLayout(this)
        metin.orientation = LinearLayout.VERTICAL
        metin.setPadding(T.dp(this, 14), 0, T.dp(this, 8), 0)
        metin.addView(T.yazi(this, adim.baslik, 16f, T.YAZI, true))
        metin.addView(T.yazi(this, adim.aciklama, 13f, T.SOLUK))
        satir.addView(metin, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        k.addView(satir)

        if (!adim.tamam) {
            val b = if (sirada) T.buton(this, adim.buton) { adim.eylem() } else T.ikinci(this, adim.buton) { adim.eylem() }
            val lp = T.genis()
            lp.topMargin = T.dp(this, 12)
            k.addView(b, lp)
        }
        return k
    }

    // ================= Sade gorunum =================

    private fun anaGorunum() {
        sayfa.altBaslik.text = Ayarlar.cihazAdi(this) + " · v" + BuildConfig.VERSION_CODE
        val k = T.kart(this, T.BASLIK_ACIK)
        k.gravity = Gravity.CENTER_HORIZONTAL

        // Ebeveyn ekraniyla ayni kesin hesap (Kullanim) ve ayni kurallar
        Kullanim.sifirla()
        val bugunSn = Kullanim.bugunSn(this)
        val bugun = bugunSn / 60
        val limit = Ayarlar.etkinLimitDk(this)
        val izinSn = Ayarlar.izinKalanSn(this, bugunSn)
        val genel = KontrolServisi.ornek?.genelEngel()
        val halka = Halka(this, 200)
        fun renk(kalanSn: Long, oran: Float) = when {
            kalanSn <= 0 -> T.KIRMIZI
            kalanSn <= 300 || oran >= 0.75f -> T.TURUNCU
            else -> T.YESIL
        }
        if (izinSn > 0) {
            val toplam = Ayarlar.kilitIzinDk(this) * 60L
            val oran = 1f - izinSn.toFloat() / toplam.toFloat()
            halka.ayarla(oran, renk(izinSn, oran), snFormat(izinSn), "izin kalan")
        } else if (Ayarlar.kilitli(this)) {
            halka.ayarla(1f, T.KIRMIZI, "🔒", if (Ayarlar.izinBugunVerildi(this)) "süre bitti · kilitli" else "kilitli")
        } else if (limit > 0) {
            val kalanSn = (limit * 60L - bugunSn).coerceAtLeast(0L)
            val oran = 1f - kalanSn.toFloat() / (limit * 60L).toFloat()
            halka.ayarla(if (kalanSn <= 0) 1f else oran, renk(kalanSn, oran), snFormat(kalanSn), if (kalanSn > 0) "kalan süre" else "süre doldu")
        } else {
            halka.ayarla(0f, T.ANA, sure(bugun), "bugün kullanım")
        }
        k.addView(halka)

        val satirlar = mutableListOf<String>()
        if (genel != null && izinSn <= 0) satirlar.add("⛔ " + genel)
        if (limit > 0) satirlar.add("Bugün kullanılan: " + sure(bugun))
        satirlar.add(if (limit > 0) (if (Ayarlar.haftaSonu()) "Hafta sonu süresi: " else "Günlük süre: ") + sure(limit.toLong()) + (if (Ayarlar.ekDk(this) > 0) " (ek süre dahil)" else "") else "Günlük süre sınırı yok")
        val bas = Ayarlar.yatisBas(this)
        val bit = Ayarlar.yatisBit(this)
        if (bas >= 0 && bit >= 0 && bas != bit) satirlar.add("Uyku saati: " + dkYaz(bas) + " - " + dkYaz(bit))
        val okBas = Ayarlar.okulBas(this)
        val okBit = Ayarlar.okulBit(this)
        val dersler = Ayarlar.okulDers(this)
        if (dersler.isNotEmpty()) satirlar.add("Okul (hafta içi): " + dersler.size + " ders, " + dkYaz(dersler.first().first) + " - " + dkYaz(dersler.last().second) + "\nTeneffüs ve öğle arasında açık")
        else if (okBas >= 0 && okBit > okBas) satirlar.add("Okul saati (hafta içi): " + dkYaz(okBas) + " - " + dkYaz(okBit))
        if (izinSn > 0) satirlar.add("Ebeveynin " + Ayarlar.kilitIzinDk(this) + " dk izin verdi. " + (if (Ayarlar.kilitli(this)) "Süre bitince cihaz tekrar kilitlenecek." else "Süre bitince normal kurallar devam eder."))
        if (limit > 0 || izinSn > 0) satirlar.add("Süre, diğer uygulamaları kullanırken işler; bu ekranda ve ekran kapalıyken durur.")
        val detay = T.yazi(this, satirlar.joinToString("\n"), 14f, T.SOLUK)
        detay.gravity = Gravity.CENTER
        detay.setPadding(0, T.dp(this, 14), 0, T.dp(this, 16))
        k.addView(detay, T.genis())

        val bekliyor = Ayarlar.istekZamani(this) > 0 &&
            System.currentTimeMillis() - Ayarlar.istekZamani(this) < 60 * 60000L
        val sonuc = Ayarlar.istekSonucMetin(this)
        if (!bekliyor && sonuc.isNotEmpty() && (!Ayarlar.istekSonucOkundu(this) || System.currentTimeMillis() - Ayarlar.istekSonucZaman(this) < 30 * 60000L)) {
            val red = sonuc.contains("reddetti")
            val s = T.yazi(this, sonuc, 14f, if (red) T.KIRMIZI else T.YESIL, true)
            s.gravity = Gravity.CENTER
            s.background = T.sekil(if (red) T.KIRMIZI_ACIK else T.YESIL_ACIK, T.dp(this, 14).toFloat())
            val p0 = T.dp(this, 12)
            s.setPadding(p0, p0, p0, p0)
            k.addView(s, T.genis(T.dp(this, 10)))
        }
        if (bekliyor) {
            val b = T.yazi(this, "Ek süre isteğin ebeveynine iletildi. Cevap bekleniyor.", 14f, T.TURUNCU_KOYU, true)
            b.gravity = Gravity.CENTER
            b.background = T.sekil(T.TURUNCU_ACIK, T.dp(this, 14).toFloat())
            val p = T.dp(this, 14)
            b.setPadding(p, p, p, p)
            k.addView(b, T.genis())
        } else {
            val engel = Senkron.istekEngeli(this)
            if (engel == null) {
                val hak = Ayarlar.istekMaks(this) - Ayarlar.istekSayisiBugun(this)
                k.addView(T.buton(this, "Ek Süre İste (" + hak + " hakkın var)") { ekSureIste(this) { ciz() } }, T.genis())
            } else {
                val e = T.yazi(this, engel, 14f, T.SOLUK)
                e.gravity = Gravity.CENTER
                e.setPadding(0, T.dp(this, 6), 0, T.dp(this, 6))
                k.addView(e, T.genis())
            }
        }
        sayfa.icerik.addView(k, T.genis(T.dp(this, 14)))

        if (!Izinler.erisim(this) && !Ayarlar.erisimUyariGizli(this)) {
            val u = T.kart(this, T.TURUNCU_ACIK)
            u.addView(T.yazi(this, "Gelişmiş koruma kapalı (isteğe bağlı)", 15f, T.TURUNCU_KOYU, true))
            u.addView(T.yazi(this, "Açılınca engellenen video uygulamaları küçük pencerede açık kalamaz. Ebeveyninle birlikte aç.", 13f, T.TURUNCU_KOYU))
            val sat = LinearLayout(this)
            sat.orientation = LinearLayout.HORIZONTAL
            sat.setPadding(0, T.dp(this, 10), 0, 0)
            sat.addView(T.buton(this, "Aç", T.TURUNCU) { erisimAc() }, T.agirlik(0, T.dp(this, 6)))
            sat.addView(T.ikinci(this, "Gizle") {
                if (Ayarlar.pinVar(this)) pinSor(this) { Ayarlar.erisimUyariGizliKaydet(this); ciz() }
                else { Ayarlar.erisimUyariGizliKaydet(this); ciz() }
            }, T.agirlik(T.dp(this, 6), 0))
            u.addView(sat, T.genis())
            sayfa.icerik.addView(u, T.genis(T.dp(this, 14)))
        }
        if (!Izinler.arkaPlanKonum(this)) {
            val u = T.kart(this, T.TURUNCU_ACIK)
            u.addView(T.yazi(this, "Konum izni 'her zaman' değil", 15f, T.TURUNCU_KOYU, true))
            val lp = T.genis()
            lp.topMargin = T.dp(this, 10)
            u.addView(T.buton(this, "Düzelt", T.TURUNCU) { konumIzniIste() }, lp)
            sayfa.icerik.addView(u, T.genis(T.dp(this, 14)))
        }

        val alt = T.yazi(this, "Bu cihaz ailen tarafından korunuyor. Kuralları ebeveynin belirler.", 13f, T.SOLUK)
        alt.gravity = Gravity.CENTER
        alt.setPadding(T.dp(this, 16), T.dp(this, 4), T.dp(this, 16), 0)
        sayfa.icerik.addView(alt, T.genis())
    }

    // ================= Islemler =================

    private fun aileyeBaglan() {
        val alan = LinearLayout(this)
        alan.orientation = LinearLayout.VERTICAL
        alan.setPadding(T.dp(this, 20), T.dp(this, 4), T.dp(this, 20), 0)
        val kodAlan = EditText(this)
        kodAlan.hint = "6 haneli kod"
        kodAlan.inputType = InputType.TYPE_CLASS_NUMBER
        val adAlan = EditText(this)
        adAlan.hint = "Cihaz adi (or. Tuba'nin telefonu)"
        alan.addView(kodAlan)
        alan.addView(adAlan)
        AlertDialog.Builder(this)
            .setTitle("Aileye Baglan")
            .setMessage("Ebeveyn uygulamasinda '+ Cihaz Ekle'ye basin ve cikan kodu girin.")
            .setView(alan)
            .setPositiveButton("Bağlan") { _, _ ->
                val kod = kodAlan.text.toString().replace(" ", "").trim()
                val ad = adAlan.text.toString().trim().ifEmpty { Build.MODEL }
                if (kod.length != 6) {
                    mesaj("Kod 6 haneli olmali")
                    return@setPositiveButton
                }
                mesaj("Baglaniyor...")
                Senkron.eslestir(this, kod, ad) { basarili, m ->
                    runOnUiThread {
                        mesaj(m)
                        if (basarili) {
                            stopService(Intent(this, KontrolServisi::class.java))
                            servisiBaslat()
                            ciz()
                        }
                    }
                }
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun ebeveynAyarlari() {
        if (!Ayarlar.pinVar(this)) {
            if (Ayarlar.bagli(this)) {
                mesaj("Once ebeveyn uygulamasindan bu cihaz icin PIN belirleyin.")
            } else {
                pinBelirle(this) { startActivity(Intent(this, AyarlarActivity::class.java)) }
            }
        } else {
            pinSor(this) { startActivity(Intent(this, AyarlarActivity::class.java)) }
        }
    }

    private fun bildirimIzniIste() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    private fun konumIzniIste() {
        if (!Izinler.konum(this)) {
            requestPermissions(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 2
            )
        } else if (!Izinler.arkaPlanKonum(this)) {
            mesaj("Acilan ekranda 'Her zaman izin ver'i secin")
            requestPermissions(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION), 3)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 2 && Izinler.konum(this) && !Izinler.arkaPlanKonum(this)) {
            konumIzniIste()
        } else {
            ciz()
        }
    }

    private fun servisiBaslat() {
        if (Izinler.servisHazir(this)) {
            ContextCompat.startForegroundService(this, Intent(this, KontrolServisi::class.java))
        }
    }

    @android.annotation.SuppressLint("BatteryLife")
    private fun erisimAc() {
        Ayarlar.geciciIzinVer(this, 5) // erisilebilirlik sayfasi PIN ekranina takilmasin
        AlertDialog.Builder(this)
            .setTitle("Gelişmiş koruma")
            .setMessage("Açılan ekranda 'Yüklü uygulamalar' bölümünden 'Aile Çocuk Kontrol - Gelişmiş koruma'yı açın.\n\n'Erişim reddedildi / kısıtlanmış ayar' derse: önce 'Kısıtlanmış ayar izni'ne basın, açılan sayfada sağ üstteki ⋮ menüsünden 'Kısıtlanmış ayarlara izin ver' deyin, sonra 'Ayarları aç' ile tekrar deneyin.")
            .setPositiveButton("Ayarları aç") { _, _ ->
                try { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } catch (e: Exception) {}
            }
            .setNeutralButton("Kısıtlanmış ayar izni") { _, _ ->
                Ayarlar.geciciIzinVer(this, 5)
                try {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + packageName)))
                    mesaj("Sağ üstteki ⋮ menüsünden 'Kısıtlanmış ayarlara izin ver' seçin")
                } catch (e: Exception) {}
            }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    private fun pilIzniIste() {
        Ayarlar.geciciIzinVer(this, 3) // ayar penceresi PIN ekranina takilmasin
        try {
            val i = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
            i.data = Uri.parse("package:" + packageName)
            startActivity(i)
        } catch (e: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (e2: Exception) {
                mesaj("Ayarlar > Uygulamalar > Aile Çocuk Kontrol > Pil > Kısıtlanmamış seçin")
            }
        }
    }

    private fun yoneticiIste() {
        val admin = ComponentName(this, AdminReceiver::class.java)
        val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
        intent.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, admin)
        intent.putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, getString(R.string.admin_aciklama))
        startActivity(intent)
    }

    @Suppress("DEPRECATION")
    private fun bugunDk(): Long {
        if (!Izinler.kullanim(this)) return 0L
        val usm = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        val ana = packageManager.resolveActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0
        )?.activityInfo?.packageName
        var toplam = 0L
        try {
            for (u in usm.queryAndAggregateUsageStats(cal.timeInMillis, System.currentTimeMillis()).values) {
                if (u.packageName != packageName && u.packageName != ana) toplam += u.totalTimeInForeground
            }
        } catch (e: Exception) {
        }
        sonBugunSn = toplam / 1000
        return toplam / 60000
    }

    private var sonBugunSn = 0L

    // Ebeveyn ekraniyla ayni bicim: 13:56 (dk:sn) veya 1:05:10
    private fun snFormat(sn: Long): String {
        val x = if (sn < 0) 0 else sn
        val sa = x / 3600
        val dk = (x % 3600) / 60
        val s = x % 60
        return if (sa > 0) String.format("%d:%02d:%02d", sa, dk, s) else String.format("%02d:%02d", dk, s)
    }

    private fun ssFormat(dk: Long): String {
        val x = if (dk < 0) 0 else dk
        val sa = x / 60
        val d = x % 60
        return if (sa > 0) sa.toString() + " sa " + d + " dk" else d.toString() + " dk"
    }

    private fun saat(dk: Long): String {
        val d = if (dk < 0) 0 else dk
        val m = d % 60
        return (d / 60).toString() + ":" + (if (m < 10) "0" else "") + m
    }

    private fun sure(dk: Long): String =
        if (dk >= 60) (dk / 60).toString() + " sa " + (dk % 60).toString() + " dk" else dk.toString() + " dk"

    private fun dkYaz(m: Int): String {
        val s = m / 60
        val d = m % 60
        return (if (s < 10) "0" else "") + s + ":" + (if (d < 10) "0" else "") + d
    }

    private fun mesaj(m: String) {
        Toast.makeText(this, m, Toast.LENGTH_LONG).show()
    }

    private fun guncellemeKontrol() {
        thread {
            try {
                val api = "https://api.github.com/repos/MHMD2907/aile-kontrol-cocuk/releases/latest"
                val json = URL(api).readText()
                val tag = JSONObject(json).optString("tag_name", "")
                val sonKod = tag.filter { it.isDigit() }.toIntOrNull() ?: return@thread
                if (sonKod > BuildConfig.VERSION_CODE) {
                    runOnUiThread { guncellemeSor(sonKod) }
                }
            } catch (e: Exception) {
            }
        }
    }

    private fun guncellemeSor(kod: Int) {
        AlertDialog.Builder(this)
            .setTitle("Yeni sürüm var: v" + kod)
            .setMessage("Şu an v" + BuildConfig.VERSION_CODE + " kullanılıyor. Güncellemek ister misiniz?")
            .setPositiveButton("Güncelle") { _, _ -> Guncelleyici.indirVeKur(this, kod, "app-debug.apk") }
            .setNegativeButton("Sonra", null)
            .show()
    }
}

// Cocugun ek sure istemesi (ana ekran ve engel ekrani ortak)
fun ekSureIste(a: AppCompatActivity, sonra: () -> Unit = {}) {
    val engel = Senkron.istekEngeli(a)
    if (engel != null) {
        AlertDialog.Builder(a)
            .setTitle("Şu an ek süre istenemez")
            .setMessage(engel)
            .setPositiveButton("Tamam", null)
            .show()
        return
    }
    val kalan = Ayarlar.istekMaks(a) - Ayarlar.istekSayisiBugun(a)
    val secenekler = arrayOf("15 dakika", "30 dakika", "1 saat")
    val dakikalar = intArrayOf(15, 30, 60)
    AlertDialog.Builder(a)
        .setTitle("Ne kadar ek süre istiyorsun? (bugün " + kalan + " hakkın var)")
        .setItems(secenekler) { _, i ->
            Senkron.istekGonder(a, dakikalar[i]) { _, mesaj ->
                a.runOnUiThread {
                    Toast.makeText(a, mesaj, Toast.LENGTH_LONG).show()
                    sonra()
                }
            }
        }
        .setNegativeButton("Vazgeç", null)
        .show()
}
