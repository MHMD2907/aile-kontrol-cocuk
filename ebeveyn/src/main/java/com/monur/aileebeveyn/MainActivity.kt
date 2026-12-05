// surum: 0.22.0 - M-ONUR Aile Kontrol Ebeveyn - ana ekran (modern, bildirim)
package com.monur.aileebeveyn

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
import org.json.JSONObject
import java.net.URL
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private lateinit var sayfa: Sayfa
    private var liste: LinearLayout? = null
    private var bilgi: TextView? = null
    private var dinleyici: ListenerRegistration? = null
    private var sonCihazlar: List<DocumentSnapshot> = emptyList()
    private val zamanlayici = Handler(Looper.getMainLooper())
    private val kartHalkalari = mutableListOf<Pair<Halka, DocumentSnapshot>>()
    private val saniye = object : Runnable {
        override fun run() {
            for ((h, d) in kartHalkalari) {
                val hd = Yardim.halkaDegerleri(d)
                h.ayarla(hd.oran, hd.renk, hd.ust, hd.alt)
            }
            zamanlayici.postDelayed(this, 1000)
        }
    }
    private val tazele = object : Runnable {
        override fun run() {
            if (liste != null) listeyiCiz(sonCihazlar)
            zamanlayici.postDelayed(this, 30000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sayfa = T.sayfa(this, "Aile Kontrol Ebeveyn", "Panel · v" + BuildConfig.VERSION_CODE)
        setContentView(sayfa.kok)
        sayfa.sag.text = "\u2699"
        sayfa.sag.visibility = View.VISIBLE
        sayfa.sag.setOnClickListener { startActivity(Intent(this, AyarlarEbeveyn::class.java)) }
        ekraniKur()
        guncellemeKontrol()
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        Bildirimci.planla(this)
    }

    override fun onResume() {
        super.onResume()
        zamanlayici.postDelayed(tazele, 30000)
        zamanlayici.removeCallbacks(saniye)
        zamanlayici.post(saniye)
    }

    override fun onPause() {
        zamanlayici.removeCallbacks(tazele)
        zamanlayici.removeCallbacks(saniye)
        super.onPause()
    }

    override fun onDestroy() {
        dinleyici?.remove()
        super.onDestroy()
    }

    private fun ekraniKur() {
        dinleyici?.remove()
        dinleyici = null
        liste = null
        sayfa.icerik.removeAllViews()
        if (Yardim.aileId(this).isEmpty()) kurulumEkrani() else anaEkran()
    }

    // ---------------- Ilk kurulum ----------------

    private fun kurulumEkrani() {
        val k = T.kart(this)
        k.addView(T.yazi(this, "Hoş geldiniz", 22f, T.YAZI, true))
        val a = T.yazi(
            this,
            "Ilk kez kuruyorsaniz 'Yeni Aile Olustur'a basin.\n\n" +
                "Diğer ebeveyn aileyi zaten oluşturduysa ondan davet kodunu isteyin ve 'Mevcut Aileye Katıl'a basın.",
            15f, T.SOLUK
        )
        a.setPadding(0, T.dp(this, 8), 0, T.dp(this, 20))
        k.addView(a)
        k.addView(T.buton(this, "Yeni Aile Oluştur") { yeniAile() }, T.genis(T.dp(this, 10)))
        k.addView(T.ikinci(this, "Mevcut Aileye Katıl") { aileyeKatil() }, T.genis())
        sayfa.icerik.addView(k, T.genis())
    }

    private fun yeniAile() {
        Bulut.girisYap(this, {
            val ref = Bulut.db().collection("aileler").document()
            val uid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid ?: ""
            val bitir = {
                Bulut.uyeOl(ref.id, null, "ebeveyn", {
                    Yardim.aileIdKaydet(this, ref.id)
                    Yardim.uyeKayitliKaydet(this, ref.id)
                    ekraniKur()
                }, {
                    Yardim.aileIdKaydet(this, ref.id)
                    ekraniKur()
                })
            }
            ref.set(hashMapOf("olusturma" to System.currentTimeMillis(), "kurucu" to uid))
                .addOnSuccessListener { bitir() }
                .addOnFailureListener {
                    // Eski kurallar 'kurucu' alanini kabul etmiyorsa
                    ref.set(hashMapOf("olusturma" to System.currentTimeMillis()))
                        .addOnSuccessListener { bitir() }
                        .addOnFailureListener { e -> mesaj("Hata: " + e.message) }
                }
        }, { mesaj(it) })
    }

    private fun aileyeKatil() {
        val alan = EditText(this)
        alan.hint = "6 haneli davet kodu"
        alan.inputType = android.text.InputType.TYPE_CLASS_NUMBER
        val kap = LinearLayout(this)
        kap.setPadding(T.dp(this, 20), 0, T.dp(this, 20), 0)
        kap.addView(alan, T.genis())
        AlertDialog.Builder(this)
            .setTitle("Aileye Katıl")
            .setMessage("Eşinizin ayarlardaki 'Eş Davet Et' ile aldığı 6 haneli kodu girin (15 dakika geçerli).")
            .setView(kap)
            .setPositiveButton("Katıl") { _, _ ->
                val kod = alan.text.toString().filter { it.isDigit() }
                if (kod.length != 6) {
                    mesaj("Kod 6 haneli olmalı")
                    return@setPositiveButton
                }
                Bulut.girisYap(this, {
                    val e = Bulut.db().collection("eslesme").document(kod)
                    e.get()
                        .addOnSuccessListener { d ->
                            val aile = d.getString("aileId")
                            val zaman = d.getLong("olusturma") ?: 0L
                            if (aile.isNullOrEmpty() || System.currentTimeMillis() - zaman > 15 * 60000L) {
                                mesaj("Kod bulunamadı veya süresi dolmuş. Eşinizden yeni kod isteyin.")
                            } else {
                                val katil = { uyeOldu: Boolean ->
                                    e.delete()
                                    Yardim.aileIdKaydet(this, aile)
                                    if (uyeOldu) Yardim.uyeKayitliKaydet(this, aile)
                                    ekraniKur()
                                }
                                Bulut.uyeOl(aile, kod, "ebeveyn", { katil(true) }, { katil(false) })
                            }
                        }
                        .addOnFailureListener { mesaj("Hata: " + it.message) }
                }, { mesaj(it) })
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    // ---------------- Ana ekran ----------------

    private fun anaEkran() {
        val b = T.yazi(this, "Cihazlar yükleniyor...", 15f, T.SOLUK, true)
        b.setPadding(T.dp(this, 4), 0, 0, T.dp(this, 10))
        sayfa.icerik.addView(b)
        bilgi = b

        val l = LinearLayout(this)
        l.orientation = LinearLayout.VERTICAL
        sayfa.icerik.addView(l, T.genis(T.dp(this, 16)))
        liste = l

        sayfa.icerik.addView(T.yazi(this, "Cihaz veya eş eklemek için sağ üstteki ⚙ ayarlar simgesine dokunun.", 13f, T.SOLUK), T.genis(T.dp(this, 12)))
        sayfa.icerik.addView(T.buton(this, "Uygulamadan Çık", T.KIRMIZI_ACIK, T.KIRMIZI) { finishAffinity() }, T.genis())

        Bulut.girisYap(this, {
            if (Yardim.uyeKayitli(this) != Yardim.aileId(this)) {
                // Guvenlik kurallari icin bu telefonu aileye uye olarak kaydet (gecis donemi, bir kez), sonra listeyi dinle
                Bulut.uyeOl(Yardim.aileId(this), null, "ebeveyn", {
                    Yardim.uyeKayitliKaydet(this, Yardim.aileId(this))
                    cihazlariDinle()
                }, { cihazlariDinle() })
            } else {
                cihazlariDinle()
            }
        }, { bilgi?.text = it })
    }

    // Islem gunlugunde "kim yapti" icin ebeveynin adini bir kez sor
    private fun adSorGerekirse() {
        if (Yardim.ebeveynAdi(this).isNotEmpty()) return
        adSor()
    }

    fun adSor() {
        val alan = EditText(this)
        alan.hint = "Örn. Onur, Anne, Baba"
        alan.setText(Yardim.ebeveynAdi(this))
        val kap = LinearLayout(this)
        kap.setPadding(T.dp(this, 20), 0, T.dp(this, 20), 0)
        kap.addView(alan, T.genis())
        AlertDialog.Builder(this)
            .setTitle("Adınız")
            .setMessage("İki ebeveyn aynı uygulamayı kullandığında, yapılan işlemlerde kimin yaptığı bu adla görünür (örn. 'Onur: 15 dk ek süre verdi').")
            .setView(kap)
            .setPositiveButton("Kaydet") { _, _ ->
                val ad = alan.text.toString().trim()
                if (ad.isNotEmpty()) Yardim.ebeveynAdiKaydet(this, ad)
            }
            .setNegativeButton("Sonra", null)
            .show()
    }

    private fun cihazlariDinle() {
            adSorGerekirse()
            dinleyici?.remove()
            dinleyici = Bulut.db().collection("aileler").document(Yardim.aileId(this))
                .collection("cihazlar")
                .addSnapshotListener { qs, e ->
                    if (e != null) {
                        bilgi?.text = if (e.message?.contains("PERMISSION") == true)
                            "Bu telefonun aileye erişim izni yok. Eşinizden 'Eş Davet Et' ile yeni kod alıp 'Mevcut Aileye Katıl' deyin."
                        else "Bağlantı hatası: " + e.message
                    } else if (qs != null) {
                        sonCihazlar = qs.documents
                        listeyiCiz(sonCihazlar)
                        for (d in qs.documents) Bildirimci.cihazKontrol(this, d)
                        yeniUygulamaPopup(qs.documents)
                    }
                }
    }

    fun esimiEkle() = Davet.esDavetEt(this)

    private fun listeyiCiz(cihazlar: List<DocumentSnapshot>) {
        val l = liste ?: return
        l.removeAllViews()
        kartHalkalari.clear()
        if (cihazlar.isEmpty()) {
            bilgi?.text = "CIHAZLAR"
            val k = T.kart(this)
            k.addView(T.yazi(this, "Henüz cihaz yok", 18f, T.YAZI, true))
            val a = T.yazi(
                this,
                "1. '+ Cihaz Ekle'ye basin, 6 haneli kod cikar.\n" +
                    "2. Cocugun telefonunda Aile Cocuk Kontrol'u acin.\n" +
                    "3. 'Aileye Baglan'a basip kodu girin.",
                15f, T.SOLUK
            )
            a.setPadding(0, T.dp(this, 8), 0, T.dp(this, 12))
            k.addView(a)
            k.addView(T.buton(this, "+ Çocuk Cihazı Ekle") { kodOlustur() }, T.genis())
            l.addView(k, T.genis())
            return
        }
        bilgi?.text = "CIHAZLAR (" + cihazlar.size + ")"
        for (d in cihazlar.sortedBy { it.getString("ad") ?: "" }) {
            l.addView(cihazKarti(d), T.genis(T.dp(this, 12)))
        }
    }

    private fun cihazKarti(d: DocumentSnapshot): View {
        val k = T.kart(this)
        val satir = LinearLayout(this)
        satir.orientation = LinearLayout.HORIZONTAL
        satir.gravity = Gravity.CENTER_VERTICAL

        val h = Halka(this, 78)
        val hd = Yardim.halkaDegerleri(d)
        h.ayarla(hd.oran, hd.renk, hd.ust, hd.alt)
        kartHalkalari.add(h to d)
        satir.addView(h)

        val sag = LinearLayout(this)
        sag.orientation = LinearLayout.VERTICAL
        sag.setPadding(T.dp(this, 16), 0, 0, 0)

        val isimSatir = LinearLayout(this)
        isimSatir.orientation = LinearLayout.HORIZONTAL
        isimSatir.gravity = android.view.Gravity.CENTER_VERTICAL
        val ayar = d.get("ayarlar") as? Map<*, *>
        val foto = ayar?.get("foto") as? String
        val av = ayar?.get("avatar") as? String
        if (!foto.isNullOrEmpty()) {
            val bm = try {
                val b = android.util.Base64.decode(foto, android.util.Base64.NO_WRAP)
                android.graphics.BitmapFactory.decodeByteArray(b, 0, b.size)
            } catch (e: Exception) { null }
            if (bm != null) {
                val iv = android.widget.ImageView(this)
                iv.setImageBitmap(yuvarlak(bm))
                val lp = LinearLayout.LayoutParams(T.dp(this, 34), T.dp(this, 34))
                lp.rightMargin = T.dp(this, 8)
                isimSatir.addView(iv, lp)
            }
        } else if (!av.isNullOrEmpty()) {
            val aTv = T.yazi(this, av, 20f, T.YAZI)
            aTv.setPadding(0, 0, T.dp(this, 6), 0)
            isimSatir.addView(aTv)
        }
        isimSatir.addView(T.yazi(this, d.getString("ad") ?: "Cihaz", 19f, T.YAZI, true))
        sag.addView(isimSatir)

        val cevrimici = Yardim.cevrimici(d)
        val durum = T.yazi(
            this,
            if (cevrimici) "● Cevrimici" else "● " + Yardim.sureOnce(d.getLong("sonGorulme") ?: 0L) + " goruldu",
            14f,
            if (cevrimici) T.YESIL else T.SOLUK
        )
        sag.addView(durum)

        val pil = d.getLong("pil")
        val limit = Yardim.limit(d)
        val alt = "Bugün " + Yardim.sure(Yardim.bugunDk(d)) + " kullanıldı" +
            (if (Yardim.kilitli(d)) "" else "  ·  " + (if (limit > 0) "Limit " + Yardim.sure(limit.toLong()) else "Süre sınırı yok")) +
            (if (pil != null) "  ·  Pil %" + pil else "")
        sag.addView(T.yazi(this, alt, 13f, T.SOLUK))

        val rozetler = LinearLayout(this)
        rozetler.orientation = LinearLayout.HORIZONTAL
        rozetler.setPadding(0, T.dp(this, 6), 0, 0)
        fun rozetEkle(r: TextView) {
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.rightMargin = T.dp(this, 6)
            rozetler.addView(r, lp)
        }
        if (Yardim.kilitli(d)) rozetEkle(T.rozet(this, "KILITLI", T.KIRMIZI_ACIK, T.KIRMIZI))
        if (d.get("istek") != null) rozetEkle(T.rozet(this, "Ek sure istiyor", T.TURUNCU_ACIK, T.TURUNCU_KOYU))
        val eksik = Yardim.eksikIzinler(d)
        val uzun = System.currentTimeMillis() - (d.getLong("sonGorulme") ?: 0L) > 60 * 60000L
        if (eksik.isNotEmpty() || uzun) rozetEkle(T.rozet(this, "Dikkat", T.KIRMIZI_ACIK, T.KIRMIZI))
        if (rozetler.childCount > 0) sag.addView(rozetler)

        satir.addView(sag, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val cark = T.yazi(this, "⚙", 24f, T.ANA)
        cark.setPadding(T.dp(this, 10), T.dp(this, 6), T.dp(this, 10), T.dp(this, 6))
        cark.setOnClickListener {
            val i = Intent(this, CihazActivity::class.java)
            i.putExtra("cihazId", d.id)
            i.putExtra("ayar", true)
            startActivity(i)
        }
        satir.addView(cark)
        satir.addView(T.yazi(this, "›", 28f, T.SOLUK))
        k.addView(satir)

        k.isClickable = true
        k.setOnClickListener {
            val i = Intent(this, CihazActivity::class.java)
            i.putExtra("cihazId", d.id)
            startActivity(i)
        }
        return k
    }

    fun kodOlustur() {
        val kod = (100000..999999).random().toString()
        Bulut.girisYap(this, {
            Bulut.db().collection("eslesme").document(kod)
                .set(hashMapOf("aileId" to Yardim.aileId(this), "olusturma" to System.currentTimeMillis()))
                .addOnSuccessListener {
                    val kap = LinearLayout(this)
                    kap.orientation = LinearLayout.VERTICAL
                    kap.gravity = Gravity.CENTER_HORIZONTAL
                    kap.setPadding(T.dp(this, 20), T.dp(this, 8), T.dp(this, 20), 0)
                    val kodYazi = T.yazi(this, kod.substring(0, 3) + " " + kod.substring(3), 40f, T.ANA, true)
                    kodYazi.gravity = Gravity.CENTER
                    kap.addView(kodYazi, T.genis(T.dp(this, 8)))
                    val ac = T.yazi(
                        this,
                        "Cocugun cihazinda Aile Cocuk Kontrol'u acin, 'Aileye Baglan'a basin ve bu kodu girin.\n\nKod 15 dakika gecerlidir.",
                        15f, T.SOLUK
                    )
                    kap.addView(ac)
                    AlertDialog.Builder(this)
                        .setTitle("Eslestirme Kodu")
                        .setView(kap)
                        .setPositiveButton("Tamam", null)
                        .show()
                }
                .addOnFailureListener { mesaj("Hata: " + it.message) }
        }, { mesaj(it) })
    }

    private fun mesaj(m: String) {
        Toast.makeText(this, m, Toast.LENGTH_LONG).show()
    }

    private var popupAcik = false

    private fun yuvarlak(kaynak: android.graphics.Bitmap): android.graphics.Bitmap {
        val boy = Math.min(kaynak.width, kaynak.height)
        val kare = android.graphics.Bitmap.createBitmap(kaynak, (kaynak.width - boy) / 2, (kaynak.height - boy) / 2, boy, boy)
        val cikti = android.graphics.Bitmap.createBitmap(boy, boy, android.graphics.Bitmap.Config.ARGB_8888)
        val tuval = android.graphics.Canvas(cikti)
        val boya = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        boya.shader = android.graphics.BitmapShader(kare, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP)
        tuval.drawCircle(boy / 2f, boy / 2f, boy / 2f, boya)
        return cikti
    }

    private fun yeniUygulamaPopup(cihazlar: List<DocumentSnapshot>) {
        if (!Yardim.yeniPopup(this) || popupAcik) return
        for (d in cihazlar) {
            val yeniler = (d.get("yeniler") as? List<*>)?.filterIsInstance<String>() ?: continue
            if (yeniler.isEmpty()) continue
            val p = yeniler.first()
            val uyg = (d.get("uygulamalar") as? List<*>)?.mapNotNull { it as? Map<*, *> } ?: emptyList()
            val adi = uyg.firstOrNull { it["p"] == p }?.get("ad") as? String ?: p
            val cihazAd = d.getString("ad") ?: "Cihaz"
            val ref = Bulut.db().collection("aileler").document(Yardim.aileId(this))
                .collection("cihazlar").document(d.id)
            popupAcik = true
            AlertDialog.Builder(this)
                .setTitle("Yeni uygulama")
                .setMessage(cihazAd + " yeni bir uygulama yükledi:\n\n" + adi + "\n\n" +
                    (if ((d.get("ayarlar") as? Map<*, *>)?.get("yeniOnay") as? Boolean == true) "Siz onaylayana kadar çocuğun telefonunda açılmıyor." else "Onay ayarı kapalı olduğu için şu an kullanılabiliyor.") +
                    "\nNe yapmak istersiniz?")
                .setCancelable(false)
                .setPositiveButton("İzin ver") { _, _ ->
                    ref.update("ayarlar.engelli", FieldValue.arrayRemove(p), "yeniler", FieldValue.arrayRemove(p))
                    Yardim.ebeveynOlayYaz(this, ref, d, "yeni uygulamaya izin verdi: " + adi)
                    popupAcik = false
                }
                .setNegativeButton("Engelle") { _, _ ->
                    ref.update("ayarlar.engelli", FieldValue.arrayUnion(p), "yeniler", FieldValue.arrayRemove(p))
                    Yardim.ebeveynOlayYaz(this, ref, d, "yeni uygulamayı engelledi: " + adi)
                    popupAcik = false
                }
                .setNeutralButton("Sonra") { _, _ -> popupAcik = false }
                .show()
            return
        }
    }

    private fun guncellemeKontrol() {
        thread {
            try {
                val api = "https://api.github.com/repos/MHMD2907/aile-kontrol-cocuk/releases/latest"
                val json = URL(api).readText()
                val tag = JSONObject(json).optString("tag_name", "")
                val sonKod = tag.filter { it.isDigit() }.toIntOrNull() ?: return@thread
                if (sonKod > BuildConfig.VERSION_CODE) {
                    runOnUiThread {
                        AlertDialog.Builder(this)
                            .setTitle("Yeni sürüm var: v" + sonKod)
                            .setMessage("Şu an v" + BuildConfig.VERSION_CODE + " kullanılıyor. Güncellemek ister misiniz?")
                            .setPositiveButton("Güncelle") { _, _ -> Guncelleyici.indirVeKur(this, sonKod, "ebeveyn-debug.apk") }
                            .setNegativeButton("Sonra", null)
                            .show()
                    }
                }
            } catch (e: Exception) {
            }
        }
    }
}

