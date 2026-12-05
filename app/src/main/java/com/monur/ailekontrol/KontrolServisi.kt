// surum: 1.7.0 - M-ONUR Aile Cocuk Kontrol - arka plan kontrol servisi (okul saati, uygulama limiti, caldir, yeni uygulama)
package com.monur.ailekontrol

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import com.google.firebase.firestore.ListenerRegistration
import java.util.Calendar

class KontrolServisi : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var mevcut: String? = null
    private var toplamOnbellek = 0L
    private var toplamZaman = 0L

    private var dinleyici: ListenerRegistration? = null
    private var dinleyiciKuruluyor = false
    private var sonDurum = 0L
    private var sonKonum = 0L
    private var sonUygulamaListesi = 0L
    private var sonCanli = 0L
    private var sonYeniKontrol = 0L
    private var sonIzinler: Map<String, Any>? = null
    private var uygOnbellek: Map<String, Long> = emptyMap()
    private var kategoriOnbellek: Map<String, Long> = emptyMap()
    private val katMap = HashMap<String, Int>()
    private var caliyor: android.media.Ringtone? = null

    // Limit/uyku saatinde bile acik kalacak paketler (telefon, sistem)
    private val herZamanIzinli = setOf(
        "com.android.systemui",
        "com.android.dialer",
        "com.google.android.dialer",
        "com.samsung.android.dialer",
        "com.android.phone",
        "com.android.incallui",
        "com.samsung.android.incallui",
        "com.google.android.contacts",
        "com.samsung.android.app.contacts",
        "com.android.contacts",
        "com.android.emergency",
        "com.samsung.android.emergency",
        "com.android.server.telecom",
        "com.android.emergency"
    )

    // Telefon Ayarlari serbest; sadece korumayi bozabilecek sayfalar PIN ister
    private val ayarPaketleri = setOf(
        "com.android.settings",
        "com.samsung.android.settings",
        "com.google.android.packageinstaller",
        "com.android.packageinstaller",
        "com.samsung.android.packageinstaller"
    )
    private val kritikSayfalar = listOf(
        "deviceadmin",            // cihaz yoneticisi (silme korumasi)
        "usageaccess",            // kullanim erisimi
        "accessibility",          // erisilebilirlik
        "overlay",                // ustte gosterme
        "appinfo", "installedappdetails", "appdetails", "applicationdetail", // uygulama bilgisi: durmaya zorla / kaldir
        "uninstall",              // kaldirma penceresi
        "highpower", "batteryoptimiz", "ignorebattery", // pil kisitlamasi
        "development",            // gelistirici secenekleri
        "masterclear", "factoryreset", "resetdashboard", "mainclear", // fabrika ayarlari
        "datetime",               // saat/tarih (sure hilesi)
        "usersettings"            // yeni kullanici ekleme
    )
    private var mevcutSinif: String? = null
    private var sonKurcalamaEkran = 0L
    private var sonIzinKontrol = 0L

    // Her zaman ebeveyn PIN'i isteyen guvenlik uygulamalari (ureticiye ozel)
    private val pinKorumali = setOf(
        "com.miui.securitycenter",
        "com.coloros.safecenter",
        "com.huawei.systemmanager"
    )

    private val dongu = object : Runnable {
        override fun run() {
            try {
                kontrol()
            } catch (e: Exception) {
            }
            try {
                bulutIsleri()
            } catch (e: Exception) {
            }
            handler.postDelayed(this, 2000)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    // Ekran acilip kapaninca ebeveyne hemen bildir (sayac orada da durup devam etsin);
    // yeni uygulama yuklenince hemen kontrol et
    private val olayAlici = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            try {
                when (i.action) {
                    Intent.ACTION_SCREEN_ON, Intent.ACTION_SCREEN_OFF -> {
                        sonDurum = System.currentTimeMillis()
                        Senkron.durumGonder(this@KontrolServisi)
                        if (i.action == Intent.ACTION_SCREEN_ON) bildirimGuncelle()
                    }
                }
            } catch (e: Exception) {
            }
        }
    }
    private val paketAlici = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            try {
                if (i.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return
                sonYeniKontrol = System.currentTimeMillis()
                Senkron.yeniUygulamaKontrol(this@KontrolServisi)
            } catch (e: Exception) {
            }
        }
    }

    companion object {
        @Volatile var ornek: KontrolServisi? = null
    }

    // Kucuk penceredeki (PiP) uygulama kapatilmali mi
    fun pipKapatilmali(pkg: String?): Boolean {
        if (System.currentTimeMillis() < Ayarlar.geciciIzinBitis(this)) return false
        val sistem = pkg == null || pkg == "com.android.systemui" || pkg.startsWith("com.android.wm")
        if (!sistem) {
            if (herZamanIzinli.contains(pkg!!) || Ayarlar.herZaman(this).contains(pkg)) return false
            return engelSebebi(pkg) != null
        }
        // Pencerenin sahibi gorunmuyorsa: son engellenen uygulama hala engelliyse ya da telefon tamamen kapaliysa
        val ep = engelliPaket
        return (ep != null && engelSebebi(ep) != null) || engelSebebi("com.monur.genel.kontrol") != null
    }

    fun sesiDurdurDisaridan() {
        if (System.currentTimeMillis() - sonSesKes > 3000) sesiKes()
    }

    override fun onCreate() {
        super.onCreate()
        ornek = this
        bildirimBaslat()
        try {
            val f1 = android.content.IntentFilter()
            f1.addAction(Intent.ACTION_SCREEN_ON)
            f1.addAction(Intent.ACTION_SCREEN_OFF)
            androidx.core.content.ContextCompat.registerReceiver(this, olayAlici, f1, androidx.core.content.ContextCompat.RECEIVER_EXPORTED)
            val f2 = android.content.IntentFilter(Intent.ACTION_PACKAGE_ADDED)
            f2.addDataScheme("package")
            androidx.core.content.ContextCompat.registerReceiver(this, paketAlici, f2, androidx.core.content.ContextCompat.RECEIVER_EXPORTED)
        } catch (e: Exception) {
        }
        handler.post(dongu)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        handler.removeCallbacks(dongu)
        ornek = null
        try { unregisterReceiver(olayAlici) } catch (e: Exception) {}
        try { unregisterReceiver(paketAlici) } catch (e: Exception) {}
        dinleyici?.remove()
        dinleyici = null
        super.onDestroy()
    }

    private var sonBildirim = 0L

    // Ebeveyn ek sure istegine cevap verdiyse cocuga bildir
    private fun istekCevapKontrol(d: com.google.firebase.firestore.DocumentSnapshot) {
        val red = d.getLong("istekRed") ?: 0L
        val onay = d.getLong("istekOnay") ?: 0L
        val son = Ayarlar.sonIstekCevap(this)
        val t = maxOf(red, onay)
        if (t <= son) return
        Ayarlar.sonIstekCevapKaydet(this, t)
        if (son == 0L && System.currentTimeMillis() - t > 60 * 60000L) return // ilk kurulumda eski cevaplari gosterme
        val metin = if (onay > red) {
            val dk = (d.getLong("istekOnayDk") ?: 0L)
            "Ebeveynin ek süre isteğini onayladı" + (if (dk > 0) ": +" + dk + " dk" else "") + "."
        } else "Ebeveynin ek süre isteğini reddetti."
        Ayarlar.istekSonucKaydet(this, metin, System.currentTimeMillis())
        Ayarlar.istekZamaniKaydet(this, 0L)
        uyariBildir(13, if (onay > red) "İsteğin onaylandı" else "İsteğin reddedildi", metin)
        // Cevap cocugun ekraninda kalsin: "Tamam"a basana kadar kapanmaz
        try {
            val i = Intent(this, MainActivity::class.java)
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            i.putExtra("istekSonuc", true)
            startActivity(i)
        } catch (e: Exception) {
        }
    }

    // Kalici bildirimde kalan sureyi goster (cocuk her uygulamada gorur)
    private fun bildirimGuncelle() {
        val bugun = bugunToplamDk()
        val metin: String
        val baslik: String
        if (Ayarlar.kilitli(this)) {
            val k = Ayarlar.kilitIzinKalan(this, bugun)
            if (k > 0) { baslik = "İzin verilen süre: " + saatYaz(k) + " kaldı"; metin = "Süre bitince cihaz tekrar kilitlenecek" }
            else { baslik = "Cihaz kilitli"; metin = "Ebeveyn cihazı kilitledi" }
        } else {
            val limit = Ayarlar.etkinLimitDk(this)
            if (limit > 0) {
                val k = (limit - bugun).coerceAtLeast(0L)
                baslik = if (k > 0) "Kalan süre: " + saatYaz(k) else "Bugünkü süre doldu"
                metin = "Bugün kullanılan " + saatYaz(bugun) + " / " + saatYaz(limit.toLong()) + " · ekran kapalıyken süre durur"
            } else {
                baslik = "Aile Kontrol aktif"
                metin = "Bugün kullanılan " + saatYaz(bugun) + " · günlük sınır yok"
            }
        }
        val b = NotificationCompat.Builder(this, "aile_kontrol")
            .setContentTitle(baslik)
            .setContentText(metin)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(android.app.PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), android.app.PendingIntent.FLAG_IMMUTABLE))
            .build()
        try {
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(1, b)
        } catch (e: Exception) {
        }
    }

    private fun saatYaz(dk: Long): String = if (dk >= 60) (dk / 60).toString() + " sa " + (dk % 60) + " dk" else dk.toString() + " dk"

    private fun bildirimBaslat() {
        val kanal = "aile_kontrol"
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel(kanal, "Aile Cocuk Kontrol", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val bildirim = NotificationCompat.Builder(this, kanal)
            .setContentTitle("Aile Cocuk Kontrol")
            .setContentText("Ebeveyn kontrolu aktif")
            .setSmallIcon(R.mipmap.ic_launcher)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, bildirim, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, bildirim)
        }
    }

    // ---------- Bulut (ebeveyn uygulamasi ile baglanti) ----------

    private fun bulutIsleri() {
        if (!Ayarlar.bagli(this)) return
        if (dinleyici == null) {
            if (dinleyiciKuruluyor) return
            dinleyiciKuruluyor = true
            Bulut.girisYap(this, {
                dinleyici = Senkron.cihazRef(this).addSnapshotListener { d, _ ->
                    if (d != null && d.exists()) {
                        Senkron.uzakAyarUygula(this, d)
                        val istek = d.getLong("konumIste") ?: 0L
                        if (istek > Ayarlar.sonKonumIstegi(this)) {
                            Ayarlar.sonKonumIstegiKaydet(this, istek)
                            Senkron.konumGonder(this)
                        }
                        canliKontrol()
                        val caldir = d.getLong("caldir") ?: 0L
                        if (caldir > Ayarlar.sonCaldir(this)) {
                            Ayarlar.sonCaldirKaydet(this, caldir)
                            if (System.currentTimeMillis() - caldir < 3 * 60000L) telefonuCaldir()
                        }
                        istekCevapKontrol(d)
                        val kk = d.getLong("korumaKaldir") ?: 0L
                        if (kk > Ayarlar.sonKorumaKaldir(this)) {
                            Ayarlar.sonKorumaKaldirKaydet(this, kk)
                            korumayiKaldir()
                        }
                    }
                }
                dinleyiciKuruluyor = false
            }, {
                dinleyiciKuruluyor = false
            })
            return
        }
        val simdi = System.currentTimeMillis()
        canliKontrol()
        val ekranAcik = (getSystemService(Context.POWER_SERVICE) as android.os.PowerManager).isInteractive
        if (ekranAcik && simdi - sonBildirim > 30000) {
            sonBildirim = simdi
            bildirimGuncelle()
        }
        if (simdi - sonDurum > (if (ekranAcik) 30000 else 120000)) {
            sonDurum = simdi
            Senkron.durumGonder(this)
            izinDegisimKontrol()
        }
        sureUyariKontrol()
        if (simdi - sonYeniKontrol > 5 * 60000L) {
            sonYeniKontrol = simdi
            Senkron.yeniUygulamaKontrol(this)
        }
        if (simdi - sonKonum > 15 * 60000) {
            sonKonum = simdi
            Senkron.konumGonder(this)
        }
        if (simdi - sonUygulamaListesi > 6 * 3600000L) {
            sonUygulamaListesi = simdi
            Senkron.uygulamaListesiGonder(this)
        }
    }

    // Ebeveyn haritayi acik tuttugu surece 10 sn'de bir konum
    private fun canliKontrol() {
        val simdi = System.currentTimeMillis()
        if (Ayarlar.canliBitis(this) > simdi && simdi - sonCanli >= 10000) {
            sonCanli = simdi
            Senkron.konumGonder(this)
        }
    }

    // Bir izin kapanirsa olay gecmisine yaz (ebeveyne bildirim gider)
    private fun izinDegisimKontrol() {
        val simdi = Izinler.ozet(this)
        val onceki = sonIzinler
        sonIzinler = simdi
        if (onceki == null) return
        val adlar = mapOf("kullanim" to "Kullanım erişimi", "ustte" to "Üstte gösterme", "konum" to "Konum izni", "koruma" to "Silme koruması", "erisim" to "Gelişmiş koruma")
        for ((k, ad) in adlar) {
            if (onceki[k] == true && simdi[k] == false) {
                Senkron.olayEkle(this, ad + " kapatıldı!")
                // Koruma icin sart olan izinler kapatildiysa telefon kilitlenir, PIN ile duzeltilir
                if (k != "konum" && k != "erisim" && !(k == "koruma" && Ayarlar.korumaSerbest(this))) Ayarlar.kurcalamaKaydet(this, true)
            }
        }
        if (simdi["koruma"] == true) Ayarlar.korumaSerbestKaydet(this, false)
        if (simdi["kullanim"] == true && simdi["ustte"] == true && (simdi["koruma"] == true || Ayarlar.korumaSerbest(this))) Ayarlar.kurcalamaKaydet(this, false)
    }

    // Ebeveyn "Telefonu Caldir" dedi: sessizde olsa bile 30 sn alarm cal
    private fun telefonuCaldir() {
        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
            am.setStreamVolume(android.media.AudioManager.STREAM_ALARM, am.getStreamMaxVolume(android.media.AudioManager.STREAM_ALARM), 0)
            val uri = android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM)
                ?: android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_RINGTONE)
            val r = android.media.RingtoneManager.getRingtone(this, uri) ?: return
            r.audioAttributes = android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_ALARM)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            caliyor?.stop()
            caliyor = r
            r.play()
            handler.postDelayed({
                r.stop()
                if (caliyor === r) caliyor = null
            }, 30000)
        } catch (e: Exception) {
        }
    }

    private fun uyariBildir(id: Int, baslik: String, metin: String) {
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(NotificationChannel("aile_uyari", "Aile uyarilari", NotificationManager.IMPORTANCE_HIGH))
            }
            val b = NotificationCompat.Builder(this, "aile_uyari")
                .setContentTitle(baslik)
                .setContentText(metin)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .build()
            nm.notify(id, b)
        } catch (e: Exception) {
        }
    }

    // Limit dolmadan 5 dk kala bir kez uyar
    private fun sureUyariKontrol() {
        // Kilitliyken verilen sure bitmek uzere
        if (Ayarlar.kilitli(this) && Ayarlar.kilitIzinDk(this) > 0) {
            val k = Ayarlar.kilitIzinKalan(this, bugunToplamDk())
            val z = Ayarlar.kilitIzinZaman(this)
            if (k in 1..5 && Ayarlar.uyariIzinZaman(this) != z) {
                Ayarlar.uyariIzinZamanKaydet(this, z)
                uyariBildir(12, "Süren bitiyor", k.toString() + " dakika kaldı. Süre bitince cihaz tekrar kilitlenecek.")
            }
        }
        val limit = Ayarlar.etkinLimitDk(this)
        if (limit <= 0) return
        val kalan = limit - bugunToplamDk()
        if (kalan in 1..5 && Ayarlar.uyari5Gun(this) != Ayarlar.bugunKod()) {
            Ayarlar.uyari5GunKaydet(this, Ayarlar.bugunKod())
            uyariBildir(11, "Süren azalıyor", "Bugünkü ekran süresine " + kalan + " dakika kaldı.")
        }
    }

    // Ebeveyn uzaktan "Korumayi Kaldir" dedi: cihaz yoneticisini kapat ve servisi durdur
    private fun korumayiKaldir() {
        Ayarlar.korumaSerbestKaydet(this, true)
        try {
            val dpm = getSystemService(Context.DEVICE_POLICY_SERVICE) as android.app.admin.DevicePolicyManager
            val admin = android.content.ComponentName(this, AdminReceiver::class.java)
            if (dpm.isAdminActive(admin)) dpm.removeActiveAdmin(admin)
        } catch (e: Exception) {
        }
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val b = NotificationCompat.Builder(this, "aile_kontrol")
                .setContentTitle("Koruma kaldirildi")
                .setContentText("Ebeveyn korumayi kaldirdi. Uygulama artik silinebilir.")
                .setSmallIcon(R.mipmap.ic_launcher)
                .build()
            nm.notify(9, b)
        } catch (e: Exception) {
        }
        stopSelf()
    }

    // ---------- Yerel kontrol ----------

    @Suppress("DEPRECATION")
    private fun onPlandakiUygulama(): String? {
        val usm = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val simdi = System.currentTimeMillis()
        val olaylar = usm.queryEvents(simdi - 10000, simdi)
        val olay = UsageEvents.Event()
        var son: String? = null
        while (olaylar.hasNextEvent()) {
            olaylar.getNextEvent(olay)
            if (olay.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND) {
                son = olay.packageName
                mevcutSinif = olay.className
            }
        }
        return son
    }

    @Suppress("DEPRECATION")
    private fun anaEkranPaketi(): String? {
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return packageManager.resolveActivity(i, 0)?.activityInfo?.packageName
    }

    private fun kontrol() {
        val t0 = System.currentTimeMillis()
        if (t0 - sonIzinKontrol > 10000) {
            sonIzinKontrol = t0
            try { izinDegisimKontrol() } catch (e: Exception) {}
        }
        // Koruma izinleri kapatildiysa (kurcalama) ebeveyn PIN'i girilene kadar engel ekrani
        if (Ayarlar.kurcalama(this) && System.currentTimeMillis() >= Ayarlar.geciciIzinBitis(this)) {
            val pm0 = getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
            val simdi0 = System.currentTimeMillis()
            if (pm0.isInteractive && simdi0 - sonKurcalamaEkran > 3000) {
                sonKurcalamaEkran = simdi0
                val i = Intent(this, EngelActivity::class.java)
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                i.putExtra("sebep", "Koruma ayarları kapatıldı. Ebeveynin PIN'i girip izinleri tekrar açması gerekiyor.")
                try { startActivity(i) } catch (e: Exception) {}
            }
            return
        }
        val yeni = onPlandakiUygulama()
        if (yeni != null) mevcut = yeni
        val pkg = mevcut ?: return
        val pm = getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
        val sayiyorSimdi = pm.isInteractive && pkg != packageName && pkg != anaEkranPaketi()
        if (sayiyorSimdi != Senkron.sayiyor) {
            Senkron.sayiyor = sayiyorSimdi
            sonDurum = System.currentTimeMillis()
            toplamZaman = 0L
            try { Senkron.durumGonder(this) } catch (e: Exception) {}
        }
        // Engellenen uygulama kucuk pencerede (resim icinde resim) calmaya devam etmesin:
        // engel surdukce ses odagini tut, uygulama oynatmayi durdurur
        val ep = engelliPaket
        if (ep != null) {
            if (engelSebebi(ep) == null) {
                engelliPaket = null
                sesiBirak()
            } else if ((pkg == packageName || pkg == anaEkranPaketi()) && System.currentTimeMillis() - sonSesKes > 3000) {
                sesiKes()
            }
        }
        if (System.currentTimeMillis() - sonPip > 2000 && (engelliPaket != null || engelSebebi("com.monur.genel.kontrol") != null)) {
            sonPip = System.currentTimeMillis()
            ErisimServisi.ornek?.pipKontrol()
        }
        // Telefon tamamen kapaliyken (kilit, uyku, ders, sure bitti) arka planda/kucuk pencerede ses caliyorsa durdur
        if ((pkg == packageName || pkg == anaEkranPaketi()) && System.currentTimeMillis() - sonSesKes > 3000) {
            val am = getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
            if (am.isMusicActive && engelSebebi("com.monur.genel.kontrol") != null) sesiKes()
        }
        if (pkg == packageName) return
        if (pkg == anaEkranPaketi()) return
        if (herZamanIzinli.contains(pkg)) return
        if (Ayarlar.herZaman(this).contains(pkg)) return

        val sebep = engelSebebi(pkg) ?: return
        val i = Intent(this, EngelActivity::class.java)
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        i.putExtra("sebep", sebep)
        startActivity(i)
        engelliPaket = pkg
        sesiKes()
        handler.postDelayed({ ErisimServisi.ornek?.pipKontrol() }, 800)
        try {
            (getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager).killBackgroundProcesses(pkg)
        } catch (e: Exception) {
        }
    }

    private var engelliPaket: String? = null
    private var sonPip = 0L
    private var sonSesKes = 0L
    private var odakIstegi: android.media.AudioFocusRequest? = null

    private fun sesiKes() {
        sonSesKes = System.currentTimeMillis()
        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
            if (Build.VERSION.SDK_INT >= 26) {
                val r = odakIstegi ?: android.media.AudioFocusRequest.Builder(android.media.AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA).setContentType(android.media.AudioAttributes.CONTENT_TYPE_MOVIE).build())
                    .setOnAudioFocusChangeListener { }
                    .build().also { odakIstegi = it }
                am.abandonAudioFocusRequest(r)
                am.requestAudioFocus(r)
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(null, android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.AUDIOFOCUS_GAIN)
            }
        } catch (e: Exception) {
        }
    }

    private fun sesiBirak() {
        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
            if (Build.VERSION.SDK_INT >= 26) odakIstegi?.let { am.abandonAudioFocusRequest(it) }
        } catch (e: Exception) {
        }
    }

    private fun engelSebebi(pkg: String): String? {
        if (System.currentTimeMillis() < Ayarlar.geciciIzinBitis(this)) return null
        if (Ayarlar.onayBekleyen(this).contains(pkg)) return "Bu uygulama yeni yüklendi. Ebeveyn onaylayınca açılacak."
        if (Ayarlar.kilitli(this)) {
            val izinKalan = Ayarlar.kilitIzinKalan(this, bugunToplamDk())
            if (izinKalan <= 0) {
                return if (Ayarlar.kilitIzinDk(this) > 0 && Ayarlar.kilitIzinGun(this) == Ayarlar.bugunKod())
                    "Verilen süre bitti. Cihaz tekrar kilitlendi."
                else
                    "Cihaz ebeveyn tarafından kilitlendi."
            }
        }
        if (Ayarlar.pin(this).isNotEmpty() && pinKorumali.contains(pkg)) {
            return "Bu bölüm ebeveyn PIN'i ile korunuyor."
        }
        if (Ayarlar.pin(this).isNotEmpty() && ayarPaketleri.contains(pkg)) {
            val sinif = (mevcutSinif ?: "").lowercase()
            if (kritikSayfalar.any { sinif.contains(it) })
                return "Bu ayar sayfası ebeveyn PIN'i ile korunuyor. Telefonun diğer ayarlarını kullanabilirsin."
        }
        if (Ayarlar.engelliler(this).contains(pkg)) {
            return "Bu uygulama ebeveyn tarafindan engellendi."
        }
        if (yatisSaatiMi()) {
            return "Uyku saati. Cihaz su an kullanima kapali."
        }
        if (okulSaatiMi() && !Ayarlar.okulIzinli(this).contains(pkg)) {
            val bitis = dersBitis()
            return if (bitis >= 0) "Ders saati. Teneffüste açılacak (" + String.format("%02d:%02d", bitis / 60, bitis % 60) + ")."
            else "Okul saati. Bu uygulama okul saatinde kapalı."
        }
        val uygLimit = Ayarlar.uygLimit(this)[pkg]
        if (uygLimit != null && uygLimit > 0) {
            bugunToplamDk()
            if ((uygOnbellek[pkg] ?: 0L) >= uygLimit) {
                return Senkron.etiket(this, pkg) + " icin bugunku sure doldu (" + uygLimit + " dk)."
            }
        }
        bugunToplamDk() // onbellekleri tazele
        val kat = kategori(pkg)
        if (kat == "oyun") {
            val ol = Ayarlar.oyunLimit(this)
            if (ol > 0 && (kategoriOnbellek["oyun"] ?: 0L) >= ol) return "Bugunku oyun suresi doldu (" + ol + " dk)."
        } else if (kat == "sosyal") {
            val sl = Ayarlar.sosyalLimit(this)
            if (sl > 0 && (kategoriOnbellek["sosyal"] ?: 0L) >= sl) return "Bugunku sosyal medya suresi doldu (" + sl + " dk)."
        }
        val limit = Ayarlar.etkinLimitDk(this)
        if (limit > 0 && bugunToplamDk() >= limit) {
            return "Bugunku ekran suren doldu (" + limit + " dk)."
        }
        return null
    }

    private fun yatisSaatiMi(): Boolean {
        val bas = Ayarlar.yatisBas(this)
        val bit = Ayarlar.yatisBit(this)
        if (bas < 0 || bit < 0 || bas == bit) return false
        val cal = Calendar.getInstance()
        val simdi = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        return if (bas < bit) {
            simdi >= bas && simdi < bit
        } else {
            simdi >= bas || simdi < bit
        }
    }

    private fun okulSaatiMi(): Boolean {
        if (Ayarlar.haftaSonu()) return false
        val cal = Calendar.getInstance()
        val simdi = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val dersler = Ayarlar.okulDers(this)
        if (dersler.isNotEmpty()) return dersler.any { simdi >= it.first && simdi < it.second }
        val bas = Ayarlar.okulBas(this)
        val bit = Ayarlar.okulBit(this)
        if (bas < 0 || bit < 0 || bas >= bit) return false
        return simdi >= bas && simdi < bit
    }

    // Su anki dersin bitis dakikasi (ders programi yoksa -1)
    private fun dersBitis(): Int {
        val cal = Calendar.getInstance()
        val simdi = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        return Ayarlar.okulDers(this).firstOrNull { simdi >= it.first && simdi < it.second }?.second ?: -1
    }

    private fun kategori(pkg: String): String {
        val c = katMap.getOrPut(pkg) {
            try {
                packageManager.getApplicationInfo(pkg, 0).category
            } catch (e: Exception) {
                -1
            }
        }
        return when (c) {
            android.content.pm.ApplicationInfo.CATEGORY_GAME -> "oyun"
            android.content.pm.ApplicationInfo.CATEGORY_SOCIAL -> "sosyal"
            else -> ""
        }
    }

    private fun bugunToplamDk(): Long {
        val simdi = System.currentTimeMillis()
        if (simdi - toplamZaman > 30000) {
            toplamZaman = simdi
            val cal = Calendar.getInstance()
            cal.set(Calendar.HOUR_OF_DAY, 0)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            val usm = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            val ana = anaEkranPaketi()
            var toplam = 0L
            val uyg = HashMap<String, Long>()
            val kat = HashMap<String, Long>()
            for (u in usm.queryAndAggregateUsageStats(cal.timeInMillis, simdi).values) {
                if (u.packageName != packageName && u.packageName != ana) {
                    toplam += u.totalTimeInForeground
                    val dk = u.totalTimeInForeground / 60000
                    uyg[u.packageName] = dk
                    val g = kategori(u.packageName)
                    if (g.isNotEmpty()) kat[g] = (kat[g] ?: 0L) + dk
                }
            }
            toplamOnbellek = toplam / 60000
            uygOnbellek = uyg
            kategoriOnbellek = kat
        }
        return toplamOnbellek
    }
}
