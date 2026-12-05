// surum: 0.33.0 - M-ONUR Aile Kontrol Ebeveyn - cihaz detay (canli harita, ek sure, bolgeler, okul, uygulama limiti, gecmis)
package com.monur.aileebeveyn

import android.annotation.SuppressLint
import android.app.TimePickerDialog
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.CheckBox
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration

class CihazActivity : AppCompatActivity() {

    private lateinit var ref: DocumentReference
    private lateinit var sayfa: Sayfa
    private var dinleyici: ListenerRegistration? = null
    private var son: DocumentSnapshot? = null
    private var ad = "Cihaz"

    // ozet
    private lateinit var halka: Halka
    private lateinit var ozetYazi: TextView
    private lateinit var sayacYazi: TextView
    private var sayacSn: Long = -1L
    private var sayacTik = false
    private var sayacToplamSn: Long = 0L
    private var sayacEtiket = "kalan süre"
    private var sayacDurdu = false
    private var sayacDurduNeden = "durdu"
    private var ayarModu = false
    private lateinit var herZamanKutu: LinearLayout
    private var sonHerZamanImza = ""

    // Kilitte, limitte, uyku/okul saatinde bile acik kalacak uygulamalar
    private val iletisimPaketleri = listOf(
        "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "com.google.android.apps.messaging",
        "com.samsung.android.messaging", "org.thoughtcrime.securesms", "com.google.android.apps.maps"
    )

    private fun herZamanKarti(): View {
        val k = T.kart(this)
        k.addView(T.bolumBaslik(this, "Her Zaman Açık Uygulamalar"))
        k.addView(T.yazi(this, "Burada açtığınız uygulamalar kilitliyken, süre bitince, uyku ve ders saatinde de kullanılabilir.", 13f, T.SOLUK))
        val sabit = T.yazi(this, "📞  Telefon, rehber ve acil arama: her zaman açık (güvenlik için kapatılamaz)", 14f, T.YAZI)
        sabit.setPadding(0, T.dp(this, 10), 0, T.dp(this, 6))
        k.addView(sabit)
        herZamanKutu = LinearLayout(this)
        herZamanKutu.orientation = LinearLayout.VERTICAL
        k.addView(herZamanKutu, T.genis())
        k.addView(T.ikinci(this, "+  Başka uygulama ekle") { herZamanEkle() }, T.genis(T.dp(this, 4)))
        return k
    }

    private fun herZamanCiz(d: DocumentSnapshot, a: Map<*, *>) {
        val secili = (a["herZaman"] as? List<*>)?.filterIsInstance<String>()?.toSet() ?: emptySet()
        val uygulamalar = (d.get("uygulamalar") as? List<*>)?.mapNotNull { it as? Map<*, *> } ?: emptyList()
        val adlar = LinkedHashMap<String, String>()
        for (m in uygulamalar) { val p = m["p"] as? String ?: continue; adlar[p] = (m["ad"] as? String) ?: p }
        // Gosterilecekler: telefonda yuklu iletisim uygulamalari + secilmis olanlar
        val liste = (iletisimPaketleri.filter { adlar.containsKey(it) } + secili.sorted()).distinct()
        val imza = liste.joinToString(",") + "|" + secili.sorted().joinToString(",")
        if (imza == sonHerZamanImza) return
        sonHerZamanImza = imza
        herZamanKutu.removeAllViews()
        if (liste.isEmpty()) {
            herZamanKutu.addView(T.yazi(this, "Henüz seçili uygulama yok.", 13f, T.SOLUK))
            return
        }
        for (p in liste) {
            val satir = LinearLayout(this)
            satir.orientation = LinearLayout.HORIZONTAL
            satir.gravity = Gravity.CENTER_VERTICAL
            satir.setPadding(0, T.dp(this, 6), 0, T.dp(this, 6))
            satir.addView(T.yazi(this, adlar[p] ?: p, 15f, T.YAZI), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            val sw = SwitchCompat(this)
            sw.isChecked = secili.contains(p)
            sw.setOnCheckedChangeListener { _, acik ->
                kaydet(hashMapOf<String, Any>("ayarlar.herZaman" to (if (acik) FieldValue.arrayUnion(p) else FieldValue.arrayRemove(p))),
                    (adlar[p] ?: p) + (if (acik) " her zaman açık" else " artık normal kurallara tabi"))
            }
            satir.addView(sw)
            herZamanKutu.addView(satir, T.genis())
        }
    }

    private fun herZamanEkle() {
        val d = son ?: return
        val secili = (Yardim.ayarlar(d)["herZaman"] as? List<*>)?.filterIsInstance<String>()?.toSet() ?: emptySet()
        val uyg = ((d.get("uygulamalar") as? List<*>)?.mapNotNull { it as? Map<*, *> } ?: emptyList())
            .mapNotNull { m -> val p = m["p"] as? String ?: return@mapNotNull null; p to ((m["ad"] as? String) ?: p) }
            .filter { !secili.contains(it.first) }.sortedBy { it.second.lowercase() }
        if (uyg.isEmpty()) { mesaj("Uygulama listesi çocuk cihazından bekleniyor"); return }
        AlertDialog.Builder(this)
            .setTitle("Her zaman açık olsun")
            .setItems(uyg.map { it.second }.toTypedArray()) { _, i ->
                kaydet(hashMapOf<String, Any>("ayarlar.herZaman" to FieldValue.arrayUnion(uyg[i].first)), uyg[i].second + " her zaman açık")
            }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    private fun ayarlariAc() {
        val i = Intent(this, CihazActivity::class.java)
        i.putExtra("cihazId", intent.getStringExtra("cihazId"))
        i.putExtra("ayar", true)
        startActivity(i)
    }
    private lateinit var durumYazi: TextView
    private lateinit var kilitBtn: TextView
    private lateinit var avatarYazi: TextView
    private lateinit var avatarResim: android.widget.ImageView
    private lateinit var haftaOzetYazi: TextView
    private lateinit var oyunYazi: TextView
    private lateinit var sosyalYazi: TextView
    private lateinit var limitGrup: CipGrup
    private lateinit var hsGrup: CipGrup
    private lateinit var istekMaksGrup: CipGrup
    private lateinit var oyunGrup: CipGrup
    private lateinit var sosyalGrup: CipGrup

    // istek ve uyari
    private lateinit var istekKart: LinearLayout
    private lateinit var istekYazi: TextView
    private lateinit var uyariKart: LinearLayout
    private lateinit var uyariYazi: TextView

    // konum
    private lateinit var harita: WebView
    private var haritaHazir = false
    private var haritaVar = false
    private var bekleyenKonum: String? = null
    private lateinit var konumYazi: TextView
    private lateinit var canliBtn: TextView
    private lateinit var haritaAcBtn: TextView
    private lateinit var haritaBolum: LinearLayout
    private lateinit var kullanimAcBtn: TextView
    private lateinit var kurallarAcBtn: TextView
    private lateinit var kurallarKutu: LinearLayout
    private var canli = false
    private var sonLat = 0.0
    private var sonLng = 0.0
    private var konumVar = false
    private val zamanlayici = Handler(Looper.getMainLooper())
    private val canliUzat = object : Runnable {
        override fun run() {
            if (canli) {
                ref.update("canliBitis", System.currentTimeMillis() + 5 * 60000L)
                zamanlayici.postDelayed(this, 4 * 60000L)
            }
        }
    }

    // kullanim ve kurallar
    private lateinit var kullanimKutu: LinearLayout
    private lateinit var limitYazi: TextView
    private lateinit var uykuBasBtn: TextView
    private lateinit var uykuBitBtn: TextView
    private lateinit var uykuDurum: TextView
    private lateinit var uygulamaKutu: LinearLayout
    private lateinit var aramaAlan: EditText
    private var uygulamaSayisi = -1
    private val anahtarlar = mutableListOf<Triple<String, String, SwitchCompat>>()
    private val altYazilar = HashMap<String, TextView>()
    private var anahtarGuncelleniyor = false

    // paket 5
    private lateinit var haftaKutu: LinearLayout
    private lateinit var olayKutu: LinearLayout
    private lateinit var bolgeYazi: TextView
    private lateinit var hsYazi: TextView
    private lateinit var istekSinirYazi: TextView
    private lateinit var okulBasBtn: TextView
    private lateinit var okulBitBtn: TextView
    private lateinit var okulDurum: TextView
    private lateinit var yeniOnaySw: SwitchCompat
    private var yeniOnayGuncelleniyor = false
    private lateinit var filtreSw: SwitchCompat
    private var filtreGuncelleniyor = false
    private lateinit var kisitliBtn: TextView
    private lateinit var kisitliKutu: LinearLayout
    private lateinit var tumBtn: TextView
    private lateinit var tumKutu: LinearLayout
    private var kisitliSayi = 0
    private var sonEngelli: Set<String>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val cihazId = intent.getStringExtra("cihazId") ?: run { finish(); return }
        ayarModu = intent.getBooleanExtra("ayar", false)
        if (!Bulut.baslat(this)) {
            finish()
            return
        }
        ref = Bulut.db().collection("aileler").document(Yardim.aileId(this))
            .collection("cihazlar").document(cihazId)

        sayfa = T.sayfa(this, "Cihaz", "Yukleniyor...")
        setContentView(sayfa.kok)
        if (!ayarModu) {
            // Sag ustte ayar carki: bu cocugun Kurallar ve Uygulamalar ekranini acar
            sayfa.sag.text = "⚙"
            sayfa.sag.textSize = 28f
            sayfa.sag.contentDescription = "Ayarlar"
            sayfa.sag.visibility = View.VISIBLE
            sayfa.sag.setOnClickListener { ayarlariAc() }
        }
        val ic = sayfa.icerik
        val bosluk = T.dp(this, 14)

        try {
            // Iki gorunum: takip (ozet, konum, kullanim) ve ayar (kurallar, uygulamalar).
            // Tum kartlar her iki modda da kurulur; sadece ilgili olanlar ekrana eklenir.
            val ozet = ozetKarti()
            istekKart = istekKartiKur()
            uyariKart = uyariKartiKur()
            val konum = konumKarti()
            val kullanim = kullanimKarti()
            val hafta = haftaKarti()
            val olay = olayKarti()
            val kural = kurallarKarti()
            val uyg = uygulamalarKarti()
            val herZamanK = herZamanKarti()
            val istekK = istekAyarKarti()
            if (ayarModu) {
                ic.addView(kural, T.genis(bosluk))
                ic.addView(istekK, T.genis(bosluk))
                ic.addView(herZamanK, T.genis(bosluk))
                ic.addView(uyg, T.genis(bosluk))
                val cikar = T.buton(this, "Bu Cihazı Aileden Çıkar", T.KIRMIZI_ACIK, T.KIRMIZI) { cihaziCikar() }
                ic.addView(cikar, T.genis())
            } else {
                ic.addView(ozet, T.genis(bosluk))
                ic.addView(istekKart, T.genis(bosluk))
                ic.addView(uyariKart, T.genis(bosluk))
                ic.addView(konum, T.genis(bosluk))
                ic.addView(kullanim, T.genis(bosluk))
                ic.addView(hafta, T.genis(bosluk))
                ic.addView(olay, T.genis(bosluk))
            }
        } catch (e: Exception) {
            ic.addView(T.yazi(this, "Ekran olusturma hatasi: " + e.toString(), 13f, T.KIRMIZI), T.genis())
        }

        Bulut.girisYap(this, {
            ref.update("konumIste", System.currentTimeMillis())
            dinleyici = ref.addSnapshotListener { d, e ->
                if (e != null) {
                    durumYazi.text = "Baglanti hatasi: " + e.message
                } else if (d != null && d.exists()) {
                    son = d
                    try {
                        guncelle(d)
                    } catch (ex: Exception) {
                        android.widget.Toast.makeText(this, "Görüntüleme hatası: " + ex.toString(), android.widget.Toast.LENGTH_LONG).show()
                    }
                } else if (d != null) {
                    finish()
                }
            }
        }, { durumYazi.text = it })
    }

    override fun onResume() {
        super.onResume()
        zamanlayici.removeCallbacks(sayacRun)
        zamanlayici.post(sayacRun)
    }

    override fun onPause() {
        if (canli && ::ref.isInitialized) canliKapat()
        zamanlayici.removeCallbacks(sayacRun)
        super.onPause()
    }

    private val sayacRun = object : Runnable {
        override fun run() {
            sayacYaz()
            zamanlayici.postDelayed(this, 1000)
        }
    }

    private fun ssFormat(sn: Long): String {
        val x = if (sn < 0) 0 else sn
        val sa = x / 3600
        val dk = (x % 3600) / 60
        val san = x % 60
        return if (sa > 0) String.format("%d:%02d:%02d", sa, dk, san) else String.format("%02d:%02d", dk, san)
    }

    // Cember = sayac: limit varsa kalan sureyi saniye saniye gosterir
    // Halka her saniye ortak hesaptan (Yardim) cizilir; kartla ayni deger
    private fun sayacYaz() {
        val d = son ?: return
        val hd = Yardim.halkaDegerleri(d)
        halka.ayarla(hd.oran, hd.renk, hd.ust, hd.alt)
    }

    private fun sayacYazEski() {
        if (sayacSn < 0 || sayacToplamSn <= 0) return
        val oran = 1f - sayacSn.toFloat() / sayacToplamSn.toFloat()
        val renk = when {
            sayacSn <= 0 -> T.KIRMIZI
            sayacSn <= 300 || oran >= 0.75f -> T.TURUNCU
            else -> T.YESIL
        }
        halka.ayarla(if (sayacSn <= 0) 1f else oran, if (sayacSn <= 0) T.KIRMIZI else renk,
            ssFormat(sayacSn), if (sayacSn > 0) (if (sayacDurdu) sayacDurduNeden else sayacEtiket) else (if (sayacEtiket == "izin kalan") "kilitlendi" else "süre doldu"))
    }

    override fun onDestroy() {
        dinleyici?.remove()
        zamanlayici.removeCallbacksAndMessages(null)
        if (haritaVar && ::harita.isInitialized) harita.destroy()
        super.onDestroy()
    }

    // ================= Kartlar =================

    private fun ozetKarti(): View {
        val k = T.kart(this, T.BASLIK_ACIK)
        k.gravity = Gravity.CENTER_HORIZONTAL

        avatarResim = android.widget.ImageView(this)
        avatarResim.visibility = View.GONE
        avatarResim.isClickable = true
        avatarResim.setOnClickListener { avatarSec() }
        val arlp = LinearLayout.LayoutParams(T.dp(this, 76), T.dp(this, 76))
        arlp.bottomMargin = T.dp(this, 6)
        k.addView(avatarResim, arlp)

        avatarYazi = T.yazi(this, "\uD83D\uDC66", 40f, T.YAZI)
        avatarYazi.gravity = Gravity.CENTER
        avatarYazi.setPadding(0, 0, 0, T.dp(this, 6))
        avatarYazi.isClickable = true
        avatarYazi.setOnClickListener { avatarSec() }
        k.addView(avatarYazi)

        halka = Halka(this, 150)
        k.addView(halka)

        sayacYazi = T.yazi(this, "", 34f, T.BASLIK, true)
        sayacYazi.gravity = Gravity.CENTER
        sayacYazi.setPadding(0, T.dp(this, 8), 0, 0)
        sayacYazi.visibility = View.GONE
        k.addView(sayacYazi, T.genis())

        ozetYazi = T.yazi(this, "", 16f, T.YAZI, true)
        ozetYazi.gravity = Gravity.CENTER
        ozetYazi.setPadding(0, T.dp(this, 6), 0, 0)
        k.addView(ozetYazi, T.genis())

        durumYazi = T.yazi(this, "", 14f, T.SOLUK)
        durumYazi.gravity = Gravity.CENTER
        durumYazi.setPadding(0, T.dp(this, 4), 0, T.dp(this, 14))
        k.addView(durumYazi, T.genis())

        val satir = LinearLayout(this)
        satir.orientation = LinearLayout.HORIZONTAL
        kilitBtn = T.buton(this, "Kilitle", T.KIRMIZI) { kilitDegistir() }
        satir.addView(kilitBtn, T.agirlik(0, T.dp(this, 6)))
        satir.addView(T.ikinci(this, "Ek Süre Ver") { ekSureVer() }, T.agirlik(T.dp(this, 6), 0))
        k.addView(satir, T.genis(T.dp(this, 8)))
        k.addView(T.ikinci(this, "İsim Değiştir") { isimDegistir() }, T.genis())
        return k
    }

    private fun avatarSec() {
        AlertDialog.Builder(this)
            .setTitle("Fotoğraf / Avatar")
            .setItems(arrayOf("Galeriden fotoğraf seç", "Emoji seç", "Kaldır")) { _, i ->
                when (i) {
                    0 -> fotoSec()
                    1 -> emojiSec()
                    else -> kaydet(hashMapOf("ayarlar.foto" to FieldValue.delete(), "ayarlar.avatar" to FieldValue.delete()), "Avatar kaldırıldı")
                }
            }
            .show()
    }

    private fun emojiSec() {
        val emojiler = arrayOf("\uD83D\uDC66", "\uD83D\uDC67", "\uD83E\uDDD2", "\uD83D\uDC68\u200D\uD83C\uDF93", "\uD83D\uDC69\u200D\uD83C\uDF93", "\uD83D\uDC76", "\uD83D\uDE0A", "\uD83D\uDE0E", "\uD83D\uDC31", "\uD83D\uDC36", "\uD83E\uDD84", "\u26BD", "\uD83C\uDFAE", "\uD83C\uDF1F", "\uD83D\uDE80", "\uD83C\uDF88")
        AlertDialog.Builder(this)
            .setTitle("Emoji seç")
            .setItems(emojiler) { _, i -> kaydet(hashMapOf("ayarlar.foto" to FieldValue.delete(), "ayarlar.avatar" to emojiler[i]), "Avatar değiştirildi") }
            .show()
    }

    private fun fotoSec() {
        try {
            val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
            i.addCategory(Intent.CATEGORY_OPENABLE)
            i.type = "image/*"
            startActivityForResult(i, 11)
        } catch (e: Exception) {
            mesaj("Galeri açılamadı")
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 11 && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            fotoIsle(uri)
        }
    }

    private fun fotoIsle(uri: android.net.Uri) {
        try {
            val giris = contentResolver.openInputStream(uri) ?: return
            var bm = android.graphics.BitmapFactory.decodeStream(giris)
            giris.close()
            if (bm == null) {
                mesaj("Fotoğraf okunamadı")
                return
            }
            val en = 220
            val oran = Math.min(en.toFloat() / bm.width, en.toFloat() / bm.height)
            if (oran < 1f) {
                bm = android.graphics.Bitmap.createScaledBitmap(bm, (bm.width * oran).toInt(), (bm.height * oran).toInt(), true)
            }
            var kalite = 70
            var b64: String
            while (true) {
                val cikti = java.io.ByteArrayOutputStream()
                bm.compress(android.graphics.Bitmap.CompressFormat.JPEG, kalite, cikti)
                val bayt = cikti.toByteArray()
                b64 = android.util.Base64.encodeToString(bayt, android.util.Base64.NO_WRAP)
                if (b64.length < 700000 || kalite <= 30) break
                kalite -= 15
            }
            kaydet(hashMapOf("ayarlar.foto" to b64, "ayarlar.avatar" to FieldValue.delete()), "Fotoğraf kaydedildi")
        } catch (e: Exception) {
            mesaj("Fotoğraf işlenemedi: " + e.message)
        }
    }

    private fun fotoDecode(b64: String): android.graphics.Bitmap? = try {
        val bayt = android.util.Base64.decode(b64, android.util.Base64.NO_WRAP)
        android.graphics.BitmapFactory.decodeByteArray(bayt, 0, bayt.size)
    } catch (e: Exception) {
        null
    }

    private fun yuvarlakBitmap(kaynak: android.graphics.Bitmap): android.graphics.Bitmap {
        val boy = Math.min(kaynak.width, kaynak.height)
        val x = (kaynak.width - boy) / 2
        val y = (kaynak.height - boy) / 2
        val kare = android.graphics.Bitmap.createBitmap(kaynak, x, y, boy, boy)
        val cikti = android.graphics.Bitmap.createBitmap(boy, boy, android.graphics.Bitmap.Config.ARGB_8888)
        val tuval = android.graphics.Canvas(cikti)
        val boya = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        boya.shader = android.graphics.BitmapShader(kare, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP)
        tuval.drawCircle(boy / 2f, boy / 2f, boy / 2f, boya)
        return cikti
    }

    private fun odulVer() {
        val secenekler = arrayOf("+15 dakika ödül", "+30 dakika ödül", "+1 saat ödül")
        val dk = intArrayOf(15, 30, 60)
        AlertDialog.Builder(this)
            .setTitle("Ödül olarak ek süre")
            .setItems(secenekler) { _, i ->
                val d = son ?: return@setItems
                val alanlar = hashMapOf<String, Any>(
                    "ayarlar.ekDk" to Yardim.ekDk(d) + dk[i],
                    "ayarlar.ekGun" to Yardim.bugun(),
                    "ayarlar.kilitli" to false
                )
                ref.update(alanlar)
                Senkron_olay(d, "Ödül verildi: +" + dk[i] + " dk")
                mesaj("Ödül verildi: +" + dk[i] + " dk")
            }
            .show()
    }

    // Ebeveyn tarafindan olay gecmisine kayit (cihaz dokumaninda olaylar dizisine ekler)
    private fun Senkron_olay(d: DocumentSnapshot, metin: String) {
        val eski = (d.get("olaylar") as? List<*>)?.mapNotNull { it as? Map<*, *> } ?: emptyList()
        val yeni = ArrayList<HashMap<String, Any>>()
        yeni.add(hashMapOf<String, Any>("t" to System.currentTimeMillis(), "m" to metin))
        for (o in eski.take(29)) {
            yeni.add(hashMapOf<String, Any>("t" to ((o["t"] as? Number)?.toLong() ?: 0L), "m" to ((o["m"] as? String) ?: "")))
        }
        ref.update("olaylar", yeni)
    }

    private fun isimDegistir() {
        val alan = EditText(this)
        alan.setText(ad)
        val kap = LinearLayout(this)
        kap.setPadding(T.dp(this, 20), 0, T.dp(this, 20), 0)
        kap.addView(alan, T.genis())
        AlertDialog.Builder(this)
            .setTitle("Cihaz ismi")
            .setView(kap)
            .setPositiveButton("Kaydet") { _, _ ->
                val yeni = alan.text.toString().trim()
                if (yeni.isNotEmpty()) kaydet(hashMapOf("ad" to yeni), "İsim değiştirildi")
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun istekKartiKur(): LinearLayout {
        val k = T.kart(this, T.TURUNCU_ACIK)
        istekYazi = T.yazi(this, "", 16f, T.TURUNCU_KOYU, true)
        istekYazi.setPadding(0, 0, 0, T.dp(this, 12))
        k.addView(istekYazi)
        val satir = LinearLayout(this)
        satir.orientation = LinearLayout.HORIZONTAL
        satir.addView(T.buton(this, "Onayla", T.YESIL) { istekCevap(true) }, T.agirlik(0, T.dp(this, 6)))
        satir.addView(T.buton(this, "Reddet", Color.WHITE, T.KIRMIZI) { istekCevap(false) }, T.agirlik(T.dp(this, 6), 0))
        k.addView(satir, T.genis())
        k.visibility = View.GONE
        return k
    }

    private fun uyariKartiKur(): LinearLayout {
        val k = T.kart(this, T.KIRMIZI_ACIK)
        k.addView(T.yazi(this, "Dikkat", 16f, T.KIRMIZI, true))
        uyariYazi = T.yazi(this, "", 14f, T.YAZI)
        uyariYazi.setPadding(0, T.dp(this, 6), 0, 0)
        k.addView(uyariYazi)
        k.visibility = View.GONE
        return k
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun konumKarti(): View {
        val k = T.kart(this)
        k.addView(T.bolumBaslik(this, "Konum"))

        konumYazi = T.yazi(this, "Konum bekleniyor...", 14f, T.SOLUK)
        konumYazi.setPadding(0, 0, 0, T.dp(this, 10))
        k.addView(konumYazi)

        // Haritayi acilir kutuya al
        haritaAcBtn = T.buton(this, "Haritayı Göster  \u25be") { haritaGosterGizle() }
        k.addView(haritaAcBtn, T.genis(T.dp(this, 8)))

        haritaBolum = LinearLayout(this)
        haritaBolum.orientation = LinearLayout.VERTICAL
        haritaBolum.visibility = View.GONE

        try {
            harita = WebView(this)
            harita.settings.javaScriptEnabled = true
            harita.settings.domStorageEnabled = true
            harita.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    haritaHazir = true
                    bekleyenKonum?.let { harita.evaluateJavascript(it, null) }
                    bekleyenKonum = null
                }
            }
            harita.addJavascriptInterface(object {
                @android.webkit.JavascriptInterface
                fun secilen(lat: Double, lng: Double) {
                    runOnUiThread { this@CihazActivity.noktaSecildi(lat, lng) }
                }
            }, "Kopru")
            harita.loadDataWithBaseURL("https://aile.local/", HARITA_HTML, "text/html", "utf-8", null)
            harita.setOnTouchListener { v, _ ->
                v.parent.requestDisallowInterceptTouchEvent(true)
                false
            }
            val hlp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, T.dp(this, 240))
            hlp.bottomMargin = T.dp(this, 10)
            haritaBolum.addView(harita, hlp)
            haritaVar = true
        } catch (e: Exception) {
            haritaBolum.addView(T.yazi(this, "Harita bu cihazda acilamadi; 'Haritalarda Ac' ile Google Haritalar'da gorebilirsiniz.", 13f, T.SOLUK), T.genis())
        }

        val satir = LinearLayout(this)
        satir.orientation = LinearLayout.HORIZONTAL
        canliBtn = T.buton(this, "Canlı Takip") { if (canli) canliKapat() else canliAc() }
        satir.addView(canliBtn, T.agirlik(0, T.dp(this, 6)))
        satir.addView(T.ikinci(this, "Haritalarda Aç") { haritadaAc() }, T.agirlik(T.dp(this, 6), 0))
        haritaBolum.addView(satir, T.genis())
        k.addView(haritaBolum, T.genis(T.dp(this, 10)))

        k.addView(T.ikinci(this, "Telefonu Çaldır (sessizde bile)") { telefonuCaldir() }, T.genis(T.dp(this, 18)))

        k.addView(T.yazi(this, "Güvenli bölgeler", 15f, T.YAZI, true))
        k.addView(T.yazi(this, "Haritayı açıp bir noktaya dokunarak da Ev/Okul seçebilirsiniz.", 12f, T.SOLUK), T.genis(T.dp(this, 4)))
        bolgeYazi = T.yazi(this, "Henüz bölge yok.", 13f, T.SOLUK)
        bolgeYazi.setPadding(0, T.dp(this, 4), 0, T.dp(this, 8))
        k.addView(bolgeYazi)
        val bolgeSatir = LinearLayout(this)
        bolgeSatir.orientation = LinearLayout.HORIZONTAL
        bolgeSatir.addView(T.ikinci(this, "Burası Ev") { bolgeEkle("Ev") }, T.agirlik(0, T.dp(this, 4)))
        bolgeSatir.addView(T.ikinci(this, "Burası Okul") { bolgeEkle("Okul") }, T.agirlik(T.dp(this, 4), T.dp(this, 4)))
        bolgeSatir.addView(T.ikinci(this, "Sil") { bolgeSil() }, T.agirlik(T.dp(this, 4), 0))
        k.addView(bolgeSatir, T.genis())
        return k
    }

    private fun haritaGosterGizle() {
        val acik = haritaBolum.visibility == View.VISIBLE
        haritaBolum.visibility = if (acik) View.GONE else View.VISIBLE
        haritaAcBtn.text = if (acik) "Haritayı Göster  \u25be" else "Haritayı Gizle  \u25b4"
    }

    private fun haftaKarti(): View {
        val k = T.kart(this)
        k.addView(T.bolumBaslik(this, "Son 7 Gün"))
        haftaOzetYazi = T.yazi(this, "", 14f, T.ANA, true)
        haftaOzetYazi.setPadding(0, 0, 0, T.dp(this, 10))
        k.addView(haftaOzetYazi)
        k.addView(T.yazi(this, "Bir güne dokununca o günün özetini görürsünüz.", 12f, T.SOLUK), T.genis(T.dp(this, 8)))
        haftaKutu = LinearLayout(this)
        haftaKutu.orientation = LinearLayout.HORIZONTAL
        haftaKutu.gravity = Gravity.BOTTOM
        k.addView(haftaKutu, T.genis())
        return k
    }

    private fun olayKarti(): View {
        val k = T.kart(this)
        k.addView(T.bolumBaslik(this, "Son Olaylar"))
        olayKutu = LinearLayout(this)
        olayKutu.orientation = LinearLayout.VERTICAL
        k.addView(olayKutu, T.genis())
        return k
    }

    private fun kullanimKarti(): View {
        val k = T.kart(this)
        k.addView(T.bolumBaslik(this, "Bugünkü Kullanım"))
        kullanimAcBtn = T.ikinci(this, "Kullanımı Göster  \u25be") {
            val acik = kullanimKutu.visibility == View.VISIBLE
            kullanimKutu.visibility = if (acik) View.GONE else View.VISIBLE
            kullanimAcBtn.text = if (acik) "Kullanımı Göster  \u25be" else "Kullanımı Gizle  \u25b4"
        }
        k.addView(kullanimAcBtn, T.genis(T.dp(this, 8)))
        kullanimKutu = LinearLayout(this)
        kullanimKutu.orientation = LinearLayout.VERTICAL
        kullanimKutu.visibility = View.GONE
        k.addView(kullanimKutu, T.genis())
        return k
    }

    // Cocugun "Ek Sure Iste" dugmesi icin sinirlar (ayar ekraninda ayri kart)
    private fun istekAyarKarti(): View {
        val k = T.kart(this)
        k.addView(T.bolumBaslik(this, "Ek Süre İstekleri"))
        // Ek sure istekleri
        istekSinirYazi = T.yazi(this, "Ek süre istekleri", 14f, T.SOLUK)
        k.addView(istekSinirYazi)
        istekMaksGrup = cipGrup(listOf(Pair("Kapalı", 0), Pair("Günde 1", 1), Pair("Günde 2", 2), Pair("Günde 3", 3), Pair("Günde 5", 5))) { n ->
            kaydet(hashMapOf("ayarlar.istekMaks" to n), if (n == 0) "Ek süre isteği kapatıldı" else "Günde en fazla " + n + " istek")
        }
        k.addView(istekMaksGrup.view, T.genis(T.dp(this, 6)))
        k.addView(T.yazi(this, "Çocuk sadece süresi bittiğinde, kilitliyken veya 5 dakikadan az kaldığında isteyebilir. Onaylasanız da reddetseniz de her istek bir haktan düşer.", 13f, T.SOLUK).also { it.setPadding(0, T.dp(this, 4), 0, T.dp(this, 8)) })
        return k
    }

    private fun kurallarKarti(): View {
        val k = T.kart(this)
        kurallarAcBtn = T.ikinci(this, "Kuralları Göster  \u25be") {
            val acik = kurallarKutu.visibility == View.VISIBLE
            kurallarKutu.visibility = if (acik) View.GONE else View.VISIBLE
            kurallarAcBtn.text = if (acik) "Kuralları Göster  \u25be" else "Kuralları Gizle  \u25b4"
        }
        k.addView(T.bolumBaslik(this, "Kurallar"))
        k.addView(kurallarAcBtn, T.genis(T.dp(this, 8)))
        val kr = LinearLayout(this)
        kr.orientation = LinearLayout.VERTICAL
        kr.visibility = View.GONE
        kurallarKutu = kr

        // Gunluk limit
        kr.addView(T.yazi(this, "Günlük ekran süresi", 14f, T.SOLUK))
        val limitSatir = LinearLayout(this)
        limitSatir.orientation = LinearLayout.HORIZONTAL
        limitSatir.gravity = Gravity.CENTER_VERTICAL
        limitSatir.setPadding(0, T.dp(this, 6), 0, T.dp(this, 8))
        val eksi = T.ikinci(this, "−15") { limitDegistir(-15) }
        val arti = T.ikinci(this, "+15") { limitDegistir(15) }
        limitYazi = T.yazi(this, "-", 22f, T.YAZI, true)
        limitYazi.gravity = Gravity.CENTER
        limitSatir.addView(eksi, LinearLayout.LayoutParams(T.dp(this, 72), LinearLayout.LayoutParams.WRAP_CONTENT))
        limitSatir.addView(limitYazi, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        limitSatir.addView(arti, LinearLayout.LayoutParams(T.dp(this, 72), LinearLayout.LayoutParams.WRAP_CONTENT))
        kr.addView(limitSatir, T.genis())

        limitGrup = cipGrup(listOf(Pair("Limitsiz", 0), Pair("1 sa", 60), Pair("2 sa", 120), Pair("3 sa", 180), Pair("4 sa", 240))) { limitKaydet(it) }
        kr.addView(limitGrup.view, T.genis(T.dp(this, 6)))
        val ozelB = T.rozet(this, "Özel dakika gir…", T.BASLIK_ACIK, T.BASLIK)
        ozelB.textSize = 14f
        ozelB.setPadding(T.dp(this, 14), T.dp(this, 8), T.dp(this, 14), T.dp(this, 8))
        ozelB.setOnClickListener { ozelLimit() }
        kr.addView(ozelB, T.genis(T.dp(this, 14)))

        // Hafta sonu
        hsYazi = T.yazi(this, "Hafta sonu: hafta içi ile aynı", 14f, T.SOLUK)
        kr.addView(hsYazi)
        hsGrup = cipGrup(listOf(Pair("Aynı", -1), Pair("2 sa", 120), Pair("3 sa", 180), Pair("4 sa", 240), Pair("5 sa", 300), Pair("Limitsiz", 0))) { dk ->
            kaydet(hashMapOf("ayarlar.limitHs" to dk), "Hafta sonu: " + (if (dk < 0) "hafta içi ile aynı" else Yardim.limitYaz(dk)))
        }
        kr.addView(hsGrup.view, T.genis(T.dp(this, 18)))

        // Uyku saati
        kr.addView(T.yazi(this, "Uyku saati (bu saatlerde cihaz kapalı)", 14f, T.SOLUK))
        val uyku = LinearLayout(this)
        uyku.orientation = LinearLayout.HORIZONTAL
        uyku.setPadding(0, T.dp(this, 6), 0, T.dp(this, 4))
        uykuBasBtn = T.ikinci(this, "Başlangıç") { saatSec(true) }
        uykuBitBtn = T.ikinci(this, "Bitiş") { saatSec(false) }
        uyku.addView(uykuBasBtn, T.agirlik(0, T.dp(this, 6)))
        uyku.addView(uykuBitBtn, T.agirlik(T.dp(this, 6), 0))
        kr.addView(uyku, T.genis())
        uykuDurum = T.yazi(this, "", 13f, T.SOLUK)
        uykuDurum.setPadding(0, T.dp(this, 4), 0, 0)
        kr.addView(uykuDurum)
        val kapat = T.yazi(this, "Uyku saatini kapat", 14f, T.KIRMIZI, true)
        kapat.setPadding(0, T.dp(this, 8), 0, T.dp(this, 18))
        kapat.setOnClickListener {
            kaydet(hashMapOf("ayarlar.yatisBas" to -1, "ayarlar.yatisBit" to -1), "Uyku saati kapatildi")
        }
        kr.addView(kapat)

        // Okul saati
        kr.addView(T.yazi(this, "Okul saati (hafta içi). Ders programı girerseniz teneffüs ve öğle arasında telefon açılır, derste kapanır.", 14f, T.SOLUK))
        val okul = LinearLayout(this)
        okul.orientation = LinearLayout.HORIZONTAL
        okul.setPadding(0, T.dp(this, 6), 0, T.dp(this, 4))
        okulBasBtn = T.ikinci(this, "Başlangıç") { okulSaatSec(true) }
        okulBitBtn = T.ikinci(this, "Bitiş") { okulSaatSec(false) }
        okul.addView(okulBasBtn, T.agirlik(0, T.dp(this, 6)))
        okul.addView(okulBitBtn, T.agirlik(T.dp(this, 6), 0))
        kr.addView(okul, T.genis())
        kr.addView(T.buton(this, "Ders Programı (teneffüs / öğle arası)") { dersProgramiAc() }, T.genis())
        okulDurum = T.yazi(this, "", 13f, T.SOLUK)
        okulDurum.setPadding(0, T.dp(this, 4), 0, 0)
        kr.addView(okulDurum)
        val okulKapat = T.yazi(this, "Okul saatini kapat", 14f, T.KIRMIZI, true)
        okulKapat.setPadding(0, T.dp(this, 8), 0, T.dp(this, 18))
        okulKapat.setOnClickListener {
            kaydet(hashMapOf<String, Any>("ayarlar.okulBas" to -1, "ayarlar.okulBit" to -1, "ayarlar.okulDers" to FieldValue.delete()), "Okul saati kapatıldı")
        }
        kr.addView(okulKapat)

        // Yeni uygulama onayi
        val yeniSatir = LinearLayout(this)
        yeniSatir.orientation = LinearLayout.HORIZONTAL
        yeniSatir.gravity = Gravity.CENTER_VERTICAL
        val yeniMetin = LinearLayout(this)
        yeniMetin.orientation = LinearLayout.VERTICAL
        yeniMetin.addView(T.yazi(this, "Yeni uygulama onayi", 15f, T.YAZI, true))
        yeniMetin.addView(T.yazi(this, "Yuklenen her yeni uygulama siz acana kadar kapali kalir", 13f, T.SOLUK))
        yeniSatir.addView(yeniMetin, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        yeniOnaySw = SwitchCompat(this)
        yeniOnaySw.setOnCheckedChangeListener { _, acik ->
            if (yeniOnayGuncelleniyor) return@setOnCheckedChangeListener
            kaydet(hashMapOf("ayarlar.yeniOnay" to acik), if (acik) "Yeni uygulamalar onayinizi bekleyecek" else "Yeni uygulama onayi kapatildi")
        }
        yeniSatir.addView(yeniOnaySw)
        kr.addView(yeniSatir, T.genis(T.dp(this, 18)))

        // Icerik filtresi (DNS)
        val filtreSatir = LinearLayout(this)
        filtreSatir.orientation = LinearLayout.HORIZONTAL
        filtreSatir.gravity = Gravity.CENTER_VERTICAL
        val filtreMetin = LinearLayout(this)
        filtreMetin.orientation = LinearLayout.VERTICAL
        filtreMetin.addView(T.yazi(this, "İçerik filtresi", 15f, T.YAZI, true))
        filtreMetin.addView(T.yazi(this, "Zararlı ve yetişkin siteleri tüm tarayıcılarda engeller. Çocuk cihazında bir kez VPN izni ister.", 13f, T.SOLUK))
        filtreSatir.addView(filtreMetin, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        filtreSw = SwitchCompat(this)
        filtreSw.setOnCheckedChangeListener { _, acik ->
            if (filtreGuncelleniyor) return@setOnCheckedChangeListener
            kaydet(hashMapOf("ayarlar.filtre" to acik), if (acik) "İçerik filtresi açıldı (çocuk cihazında izin verilmeli)" else "İçerik filtresi kapatıldı")
        }
        filtreSatir.addView(filtreSw)
        kr.addView(filtreSatir, T.genis(T.dp(this, 18)))

        // Grup (kategori) limitleri
        kr.addView(T.yazi(this, "Grup limitleri (gunluk)", 15f, T.YAZI, true))
        oyunYazi = T.yazi(this, "Oyunlar: limitsiz", 14f, T.SOLUK)
        oyunYazi.setPadding(0, T.dp(this, 6), 0, 0)
        kr.addView(oyunYazi)
        oyunGrup = cipGrup(listOf(Pair("Limitsiz", 0), Pair("30 dk", 30), Pair("1 sa", 60), Pair("2 sa", 120))) { dk ->
            kaydet(hashMapOf("ayarlar.oyunLimit" to dk), "Oyunlar: " + Yardim.limitYaz(dk))
        }
        kr.addView(oyunGrup.view, T.genis(T.dp(this, 10)))
        sosyalYazi = T.yazi(this, "Sosyal medya: limitsiz", 14f, T.SOLUK)
        kr.addView(sosyalYazi)
        sosyalGrup = cipGrup(listOf(Pair("Limitsiz", 0), Pair("30 dk", 30), Pair("1 sa", 60), Pair("2 sa", 120))) { dk ->
            kaydet(hashMapOf("ayarlar.sosyalLimit" to dk), "Sosyal medya: " + Yardim.limitYaz(dk))
        }
        kr.addView(sosyalGrup.view, T.genis(T.dp(this, 6)))
        kr.addView(T.yazi(this, "Not: Gruplar uygulamalarin kendi kategorisine gore otomatik belirlenir; bazi uygulamalar kategorisiz olabilir.", 12f, T.SOLUK), T.genis(T.dp(this, 18)))

        // PIN
        kr.addView(T.yazi(this, "Çocuk cihazındaki ebeveyn şifresi", 14f, T.SOLUK))
        val pin = T.ikinci(this, "PIN Değiştir") { pinDegistir() }
        val plp = T.genis()
        plp.topMargin = T.dp(this, 6)
        kr.addView(pin, plp)
        k.addView(kr, T.genis())
        return k
    }

    private fun uygulamalarKarti(): View {
        val k = T.kart(this)
        k.addView(T.bolumBaslik(this, "Uygulamalar"))

        // Kisitlanan programlar: sadece engelli olanlar, tik kaldirilinca acilir
        kisitliBtn = T.buton(this, "Kısıtlanan Programlar  ▾", T.KIRMIZI_ACIK, T.KIRMIZI) {
            kisitliKutu.visibility = if (kisitliKutu.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            kisitliBaslikYaz()
        }
        k.addView(kisitliBtn, T.genis(T.dp(this, 8)))
        kisitliKutu = LinearLayout(this)
        kisitliKutu.orientation = LinearLayout.VERTICAL
        kisitliKutu.setPadding(T.dp(this, 4), 0, 0, T.dp(this, 8))
        kisitliKutu.visibility = View.GONE
        k.addView(kisitliKutu, T.genis())

        // Tum uygulamalar: ac/kapat, sure siniri, okul izni
        tumBtn = T.ikinci(this, "Tüm Uygulamalar  ▾") {
            tumKutu.visibility = if (tumKutu.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            tumBtn.text = if (tumKutu.visibility == View.VISIBLE) "Tüm Uygulamalar  ▴" else "Tüm Uygulamalar  ▾"
        }
        k.addView(tumBtn, T.genis())
        tumKutu = LinearLayout(this)
        tumKutu.orientation = LinearLayout.VERTICAL
        tumKutu.visibility = View.GONE
        tumKutu.addView(
            T.yazi(this, "Anahtari kapatilan uygulama acilmaz. Sure siniri ve okul izni icin uygulama adina dokunun.", 13f, T.SOLUK),
            T.genis()
        )
        aramaAlan = EditText(this)
        aramaAlan.hint = "Uygulama ara"
        aramaAlan.setSingleLine()
        aramaAlan.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) = uygulamaFiltrele()
        })
        tumKutu.addView(aramaAlan, T.genis())
        uygulamaKutu = LinearLayout(this)
        uygulamaKutu.orientation = LinearLayout.VERTICAL
        tumKutu.addView(uygulamaKutu, T.genis())
        k.addView(tumKutu, T.genis())
        return k
    }

    private fun kisitliBaslikYaz() {
        val ok = if (kisitliKutu.visibility == View.VISIBLE) "▴" else "▾"
        kisitliBtn.text = "Kısıtlanan Programlar (" + kisitliSayi + ")  " + ok
    }

    private fun kisitlilariCiz(engelli: Set<String>, adlar: Map<String, String>) {
        kisitliKutu.removeAllViews()
        kisitliSayi = engelli.size
        kisitliBaslikYaz()
        if (engelli.isEmpty()) {
            kisitliKutu.addView(T.yazi(this, "Kısıtlanan program yok.", 14f, T.SOLUK))
            return
        }
        kisitliKutu.addView(T.yazi(this, "Acmak istediginiz programin tikini kaldirin.", 13f, T.SOLUK))
        for (p in engelli.sortedBy { (adlar[it] ?: it).lowercase() }) {
            val adi = adlar[p] ?: p
            val cb = CheckBox(this)
            cb.text = adi
            cb.textSize = 15f
            cb.setTextColor(T.YAZI)
            cb.isChecked = true
            cb.setOnCheckedChangeListener { _, isaretli ->
                if (!isaretli) {
                    ref.update("ayarlar.engelli", FieldValue.arrayRemove(p), "yeniler", FieldValue.arrayRemove(p))
                        .addOnSuccessListener { mesaj(adi + " açıldı"); Yardim.ebeveynOlayYaz(this, ref, son, adi + " açıldı") }
                        .addOnFailureListener { mesaj("Hata: " + it.message) }
                }
            }
            kisitliKutu.addView(cb, T.genis())
        }
    }

    // ================= Guncelleme =================

    private fun guncelle(d: DocumentSnapshot) {
        ad = d.getString("ad") ?: "Cihaz"
        sayfa.baslik.text = ad
        sayfa.altBaslik.text = if (ayarModu) "Kurallar ve uygulamalar" else (d.getString("model") ?: "")

        // Ozet
        val foto = Yardim.ayarlar(d)["foto"] as? String
        val av = Yardim.ayarlar(d)["avatar"] as? String
        val bm = if (!foto.isNullOrEmpty()) fotoDecode(foto) else null
        if (bm != null) {
            avatarResim.setImageBitmap(yuvarlakBitmap(bm))
            avatarResim.visibility = View.VISIBLE
            avatarYazi.visibility = View.GONE
        } else {
            avatarResim.visibility = View.GONE
            avatarYazi.visibility = View.VISIBLE
            avatarYazi.text = if (av.isNullOrEmpty()) "\uD83D\uDC66" else av
        }
        // Halka her saniye ortak hesaptan (Yardim.halkaDegerleri) cizilir
        sayacYazi.visibility = View.GONE
        sayacYaz()
        val limit = Yardim.limit(d)
        val ek = Yardim.ekDk(d)
        val bugun = Yardim.simdikiSn(d) / 60L
        val izinKalan = Yardim.izinKalanSn(d)
        ozetYazi.text = if (izinKalan > 0)
            "🔓 Geçici izin · " + Yardim.kilitIzinDk(d) + " dk verildi, " + (if (Yardim.kilitli(d)) "bitince kilitlenecek" else "bitince kurallar devam eder")
        else if (Yardim.kilitli(d)) "🔒 Cihaz kilitli"
        else if (Yardim.limitBugun(d) > 0)
            "Günlük limit " + Yardim.sure(Yardim.limitBugun(d).toLong()) + (if (ek > 0) " + " + ek + " dk ek" else "") + "  ·  Kullanılan " + Yardim.sure(bugun)
        else
            "Süre sınırı yok · Bugün " + Yardim.sure(bugun) + " kullanıldı"
        // Okul/uyku gibi o an etkin kurali da belirt (gecici izin yoksa)
        val etkin = etkinKuralMetni(d)
        if (etkin.isNotEmpty() && izinKalan <= 0 && !Yardim.kilitli(d)) ozetYazi.text = ozetYazi.text.toString() + "\n" + etkin
        val pil = d.getLong("pil")
        val sarj = d.getBoolean("sarj") ?: false
        val koruma = (d.get("izinler") as? Map<*, *>)?.get("koruma") as? Boolean ?: true
        durumYazi.text = (if (Yardim.cevrimici(d)) "● Çevrimiçi" else "Son görülme " + Yardim.sureOnce(d.getLong("sonGorulme") ?: 0L)) +
            (if (pil != null) "   ·   Pil %" + pil + (if (sarj) " (şarjda)" else "") else "") +
            "\nKoruma: " + (if (koruma) "açık" else "KAPALI (silinebilir)")
        durumYazi.setTextColor(if (Yardim.cevrimici(d)) T.YESIL else T.SOLUK)
        val kilitli = Yardim.kilitli(d)
        kilitBtn.text = if (kilitli) "Kilidi Aç" else "Şimdi Kilitle"
        kilitBtn.background = T.sekil(if (kilitli) T.YESIL else T.KIRMIZI, T.dp(this, 14).toFloat())

        // Ek sure istegi
        val istek = d.get("istek") as? Map<*, *>
        if (istek != null) {
            val dk = (istek["dk"] as? Number)?.toInt() ?: 15
            val zaman = (istek["zaman"] as? Number)?.toLong() ?: 0L
            istekYazi.text = ad + " " + dk + " dk ek sure istiyor (" + Yardim.sureOnce(zaman) + ")"
            istekKart.visibility = View.VISIBLE
        } else {
            istekKart.visibility = View.GONE
        }

        // Uyarilar
        val uyarilar = Yardim.eksikIzinler(d).toMutableList()
        val sonGorulme = d.getLong("sonGorulme") ?: 0L
        if (System.currentTimeMillis() - sonGorulme > 60 * 60000L) {
            uyarilar.add("Cihaz " + Yardim.sureOnce(sonGorulme) + " goruldu. Kapali, internetsiz veya uygulama durdurulmus olabilir.")
        }
        if (uyarilar.isEmpty()) {
            uyariKart.visibility = View.GONE
        } else {
            uyariYazi.text = uyarilar.joinToString("\n") { "• $it" }
            uyariKart.visibility = View.VISIBLE
        }

        // Konum
        val konum = d.get("konum") as? Map<*, *>
        if (konum != null) {
            sonLat = (konum["lat"] as? Number)?.toDouble() ?: 0.0
            sonLng = (konum["lng"] as? Number)?.toDouble() ?: 0.0
            val dogruluk = (konum["dogruluk"] as? Number)?.toInt() ?: 0
            val zaman = (konum["zaman"] as? Number)?.toLong() ?: 0L
            konumVar = true
            konumYazi.text = "Son konum " + Yardim.sureOnce(zaman) + "  ·  yaklaşık " + dogruluk + " m" +
                (if (this.canli) "\nCanlı takip açık (10 sn'de bir güncellenir)" else "")
            haritayaGonder(sonLat, sonLng, dogruluk)
        } else {
            konumYazi.text = if (d.getBoolean("konumAcik") == false) "Çocuğun telefonunda konum kapalı." else "Henüz konum gelmedi. Çocuk telefonunda konum açık ve izni 'her zaman' olmalı."
        }

        // Kullanim
        kullanimCiz(d.get("kullanim") as? List<*>)

        // Kurallar
        limitYazi.text = Yardim.limitYaz(limit)
        limitGrup.secili(limit)
        val a = Yardim.ayarlar(d)
        val bas = (a["yatisBas"] as? Number)?.toInt() ?: -1
        val bit = (a["yatisBit"] as? Number)?.toInt() ?: -1
        uykuBasBtn.text = if (bas >= 0) "Baslangic  " + Yardim.dkYaz(bas) else "Başlangıç seç"
        uykuBitBtn.text = if (bit >= 0) "Bitis  " + Yardim.dkYaz(bit) else "Bitiş seç"
        uykuDurum.text = if (bas >= 0 && bit >= 0 && bas != bit) "Açık: " + Yardim.dkYaz(bas) + " - " + Yardim.dkYaz(bit) else "Şu an kapalı (saat seçilmedi)"

        val hs = Yardim.limitHs(d)
        hsYazi.text = "Hafta sonu: " + (if (hs < 0) "hafta içi ile aynı" else Yardim.limitYaz(hs))
        hsGrup.secili(hs)
        val okBas = (a["okulBas"] as? Number)?.toInt() ?: -1
        val okBit = (a["okulBit"] as? Number)?.toInt() ?: -1
        okulBasBtn.text = if (okBas >= 0) "Baslangic  " + Yardim.dkYaz(okBas) else "Başlangıç seç"
        okulBitBtn.text = if (okBit >= 0) "Bitis  " + Yardim.dkYaz(okBit) else "Bitiş seç"
        val dersler = dersListesi(a)
        okulDurum.text = if (dersler.isNotEmpty()) dersOzet(dersler)
            else if (okBas >= 0 && okBit > okBas) "Pzt-Cuma " + Yardim.dkYaz(okBas) + " - " + Yardim.dkYaz(okBit) + " arası tümüyle kapalı (ders programı yok)"
            else "Şu an kapalı (saat seçilmedi)"
        val maks = (a["istekMaks"] as? Number)?.toInt() ?: 3
        istekSinirYazi.text = "Çocuk günde kaç kez isteyebilir: " + (if (maks == 0) "kapalı" else maks.toString() + " kez")
        istekMaksGrup.secili(maks)
        yeniOnayGuncelleniyor = true
        yeniOnaySw.isChecked = a["yeniOnay"] as? Boolean ?: false
        yeniOnayGuncelleniyor = false
        filtreGuncelleniyor = true
        filtreSw.isChecked = a["filtre"] as? Boolean ?: false
        filtreGuncelleniyor = false
        val oyunL = (a["oyunLimit"] as? Number)?.toInt() ?: 0
        val sosyalL = (a["sosyalLimit"] as? Number)?.toInt() ?: 0
        oyunYazi.text = "Oyunlar: " + Yardim.limitYaz(oyunL)
        sosyalYazi.text = "Sosyal medya: " + Yardim.limitYaz(sosyalL)
        oyunGrup.secili(oyunL)
        sosyalGrup.secili(sosyalL)

        // Bolgeler
        val bolgeler = (a["bolgeler"] as? List<*>)?.mapNotNull { it as? Map<*, *> } ?: emptyList()
        val suan = d.getString("bolge") ?: "?"
        bolgeYazi.text = if (bolgeler.isEmpty()) "Henuz bolge yok. Cocuk evdeyken 'Burasi Ev'e basin." else
            bolgeler.joinToString(", ") { (it["ad"] as? String) ?: "?" } +
                (if (suan != "?") "\nSu an: " + (if (suan.isEmpty()) "bolge disinda" else suan) else "")
        val js = StringBuilder("bolgeler([")
        for ((i, b) in bolgeler.withIndex()) {
            if (i > 0) js.append(",")
            js.append("[").append((b["lat"] as? Number)?.toDouble() ?: 0.0).append(",")
                .append((b["lng"] as? Number)?.toDouble() ?: 0.0).append(",")
                .append((b["r"] as? Number)?.toDouble() ?: 200.0).append("]")
        }
        js.append("]);")
        haritaJs(js.toString())

        // Gecmis ve olaylar - bugunku deger her zaman bugunDk'dan da gelsin
        val gmap = HashMap<Any?, Any?>()
        (d.get("gunluk") as? Map<*, *>)?.forEach { (k, v) -> gmap[k] = v }
        val bugunAnahtar = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())
        if (((gmap[bugunAnahtar] as? Number)?.toLong() ?: 0L) < bugun) gmap[bugunAnahtar] = bugun
        haftaCiz(gmap)
        haftaOzetHesapla(gmap, d.get("gunlukDetay") as? Map<*, *>)
        // Cocugun olaylari + ebeveyn islemleri, zamana gore tek listede
        val tumOlaylar = ArrayList<Map<*, *>>()
        (d.get("olaylar") as? List<*>)?.mapNotNull { it as? Map<*, *> }?.let { tumOlaylar.addAll(it) }
        (d.get("ebeveynOlaylar") as? List<*>)?.mapNotNull { it as? Map<*, *> }?.let { tumOlaylar.addAll(it) }
        tumOlaylar.sortByDescending { (it["t"] as? Number)?.toLong() ?: 0L }
        olaylariCiz(tumOlaylar)

        // Uygulamalar
        uygulamalariCiz(d, a)
        herZamanCiz(d, a)
    }

    private fun haftaCiz(gunluk: Map<*, *>?) {
        haftaKutu.removeAllViews()
        val bicim = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US)
        val gunAdi = java.text.SimpleDateFormat("EEE", java.util.Locale("tr"))
        val cal = java.util.Calendar.getInstance()
        cal.add(java.util.Calendar.DAY_OF_YEAR, -6)
        val tamTarih = java.text.SimpleDateFormat("d MMMM EEEE", java.util.Locale("tr"))
        val gunler = ArrayList<Triple<String, Long, String>>()
        val tarihler = ArrayList<String>()
        for (i in 0 until 7) {
            val anahtar = bicim.format(cal.time)
            gunler.add(Triple(gunAdi.format(cal.time), (gunluk?.get(anahtar) as? Number)?.toLong() ?: 0L, anahtar))
            tarihler.add(tamTarih.format(cal.time))
            cal.add(java.util.Calendar.DAY_OF_YEAR, 1)
        }
        val enCok = gunler.maxOf { it.second }.coerceAtLeast(1L)
        val yukseklik = T.dp(this, 110)
        for ((idx, g) in gunler.withIndex()) {
            val ad = g.first
            val dk = g.second
            val anahtar = g.third
            val tarihAd = tarihler[idx]
            val sutun = LinearLayout(this)
            sutun.orientation = LinearLayout.VERTICAL
            sutun.gravity = Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM
            val deger = T.yazi(this, if (dk > 0) Yardim.saat(dk) else "-", 11f, T.SOLUK)
            deger.gravity = Gravity.CENTER
            sutun.addView(deger)
            val cubuk = View(this)
            cubuk.background = T.sekil(T.ANA, T.dp(this, 6).toFloat())
            val h = (yukseklik * (dk.toFloat() / enCok.toFloat())).toInt().coerceAtLeast(T.dp(this, 4))
            val clp = LinearLayout.LayoutParams(T.dp(this, 22), h)
            clp.topMargin = T.dp(this, 4)
            sutun.addView(cubuk, clp)
            val etiket = T.yazi(this, ad, 12f, T.YAZI)
            etiket.gravity = Gravity.CENTER
            sutun.addView(etiket)
            val slp = LinearLayout.LayoutParams(0, yukseklik + T.dp(this, 44), 1f)
            sutun.isClickable = true
            sutun.setOnClickListener { gunOzet(anahtar, tarihAd, dk) }
            haftaKutu.addView(sutun, slp)
        }
    }

    private fun haftaOzetHesapla(gunluk: Map<*, *>?, detay: Map<*, *>?) {
        val bicim = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US)
        val gunAdi = java.text.SimpleDateFormat("EEEE", java.util.Locale("tr"))
        val cal = java.util.Calendar.getInstance()
        cal.add(java.util.Calendar.DAY_OF_YEAR, -6)
        var toplam = 0L
        var enCokGun = ""
        var enCokGunDk = -1L
        val uygToplam = HashMap<String, Long>()
        for (i in 0 until 7) {
            val anahtar = bicim.format(cal.time)
            val dk = (gunluk?.get(anahtar) as? Number)?.toLong() ?: 0L
            toplam += dk
            if (dk > enCokGunDk) { enCokGunDk = dk; enCokGun = gunAdi.format(cal.time) }
            val gunDetay = (detay?.get(anahtar) as? List<*>)?.mapNotNull { it as? Map<*, *> } ?: emptyList()
            for (m in gunDetay) {
                val ad = (m["ad"] as? String) ?: continue
                uygToplam[ad] = (uygToplam[ad] ?: 0L) + ((m["dk"] as? Number)?.toLong() ?: 0L)
            }
        }
        if (toplam <= 0L) {
            haftaOzetYazi.text = "Bu hafta icin henuz yeterli veri yok."
            return
        }
        val enCokUyg = uygToplam.maxByOrNull { it.value }
        val gunlukOrt = toplam / 7
        var metin = "Bu hafta toplam " + Yardim.sure(toplam) + " (gunde ort. " + Yardim.sure(gunlukOrt) + ")."
        if (enCokGunDk > 0) metin += "\nEn yogun gun: " + enCokGun + " (" + Yardim.sure(enCokGunDk) + ")."
        if (enCokUyg != null) metin += "\nEn cok: " + enCokUyg.key + " (" + Yardim.sure(enCokUyg.value) + ")."
        haftaOzetYazi.text = metin
    }

    private fun gunOzet(anahtar: String, tarihAd: String, toplamDk: Long) {
        val detay = (son?.get("gunlukDetay") as? Map<*, *>)?.get(anahtar) as? List<*>
        val ogeler = detay?.mapNotNull { it as? Map<*, *> } ?: emptyList()
        val sb = StringBuilder()
        sb.append("Toplam: ").append(Yardim.sure(toplamDk)).append("\n\n")
        if (ogeler.isEmpty()) {
            sb.append(if (anahtar == java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())) "Uygulama dokumu birazdan gelecek." else "Bu gun icin uygulama dokumu kaydedilmemis.")
        } else {
            for (m in ogeler.take(15)) {
                sb.append("• ").append((m["ad"] as? String) ?: "?").append("  ").append(Yardim.sure((m["dk"] as? Number)?.toLong() ?: 0L)).append("\n")
            }
        }
        AlertDialog.Builder(this)
            .setTitle(tarihAd)
            .setMessage(sb.toString().trim())
            .setPositiveButton("Tamam", null)
            .show()
    }

    private fun olaylariCiz(liste: List<*>?) {
        olayKutu.removeAllViews()
        val olaylar = liste?.mapNotNull { it as? Map<*, *> } ?: emptyList()
        if (olaylar.isEmpty()) {
            olayKutu.addView(T.yazi(this, "Henüz olay yok.", 14f, T.SOLUK))
            return
        }
        for (o in olaylar.take(10)) {
            val t = (o["t"] as? Number)?.toLong() ?: 0L
            val satir = LinearLayout(this)
            satir.orientation = LinearLayout.HORIZONTAL
            satir.setPadding(0, T.dp(this, 4), 0, T.dp(this, 4))
            satir.addView(T.yazi(this, Yardim.saatYaz(t), 13f, T.SOLUK), LinearLayout.LayoutParams(T.dp(this, 96), LinearLayout.LayoutParams.WRAP_CONTENT))
            val ebeveyn = o["e"] == true
            satir.addView(T.yazi(this, (if (ebeveyn) "👤 " else "") + ((o["m"] as? String) ?: ""), 14f, if (ebeveyn) T.BASLIK else T.YAZI), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            olayKutu.addView(satir, T.genis())
        }
    }

    inner class CipGrup(val view: View, val cipler: List<Pair<Int, TextView>>) {
        fun secili(deger: Int) {
            for ((v, tv) in cipler) {
                val aktif = v == deger
                tv.background = T.sekil(if (aktif) T.ANA else T.ANA_ACIK, T.dp(this@CihazActivity, 12).toFloat())
                tv.setTextColor(if (aktif) android.graphics.Color.WHITE else T.ANA)
                tv.setPadding(T.dp(this@CihazActivity, 14), T.dp(this@CihazActivity, 8), T.dp(this@CihazActivity, 14), T.dp(this@CihazActivity, 8))
            }
        }
    }

    private fun cipGrup(secenekler: List<Pair<String, Int>>, sec: (Int) -> Unit): CipGrup {
        val satir = LinearLayout(this)
        satir.orientation = LinearLayout.HORIZONTAL
        val liste = ArrayList<Pair<Int, TextView>>()
        for ((yazi, deger) in secenekler) {
            val b = T.rozet(this, yazi, T.ANA_ACIK, T.ANA)
            b.textSize = 14f
            b.setPadding(T.dp(this, 14), T.dp(this, 8), T.dp(this, 14), T.dp(this, 8))
            b.setOnClickListener { sec(deger) }
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.rightMargin = T.dp(this, 8)
            satir.addView(b, lp)
            liste.add(Pair(deger, b))
        }
        val yatay = HorizontalScrollView(this)
        yatay.isHorizontalScrollBarEnabled = false
        yatay.addView(satir)
        return CipGrup(yatay, liste)
    }

    private fun cipSatiri(secenekler: List<Pair<String, Int>>, sec: (Int) -> Unit): View = cipGrup(secenekler, sec).view

    private fun kullanimCiz(liste: List<*>?) {
        kullanimKutu.removeAllViews()
        val ogeler = liste?.mapNotNull { it as? Map<*, *> } ?: emptyList()
        if (ogeler.isEmpty()) {
            kullanimKutu.addView(T.yazi(this, "Henüz veri yok.", 14f, T.SOLUK))
            return
        }
        val enCok = ogeler.maxOf { (it["dk"] as? Number)?.toLong() ?: 0L }.coerceAtLeast(1L)
        for (m in ogeler.take(12)) {
            val dk = (m["dk"] as? Number)?.toLong() ?: 0L
            val satir = LinearLayout(this)
            satir.orientation = LinearLayout.VERTICAL
            satir.setPadding(0, T.dp(this, 6), 0, T.dp(this, 6))
            val ust = LinearLayout(this)
            ust.orientation = LinearLayout.HORIZONTAL
            ust.addView(T.yazi(this, (m["ad"] as? String) ?: "?", 15f, T.YAZI), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            ust.addView(T.yazi(this, Yardim.sure(dk), 14f, T.SOLUK, true))
            satir.addView(ust)
            val cubuk = LinearLayout(this)
            cubuk.orientation = LinearLayout.HORIZONTAL
            cubuk.background = T.sekil(T.CIZGI, T.dp(this, 4).toFloat())
            val dolu = View(this)
            dolu.background = T.sekil(T.ANA, T.dp(this, 4).toFloat())
            val oran = dk.toFloat() / enCok.toFloat()
            cubuk.weightSum = 1f
            cubuk.addView(dolu, LinearLayout.LayoutParams(0, T.dp(this, 8), oran.coerceIn(0.02f, 1f)))
            val clp = T.genis()
            clp.topMargin = T.dp(this, 4)
            satir.addView(cubuk, clp)
            kullanimKutu.addView(satir, T.genis())
        }
    }

    private fun uygulamalariCiz(d: DocumentSnapshot, a: Map<*, *>) {
        val engelli = (a["engelli"] as? List<*>)?.filterIsInstance<String>()?.toSet() ?: emptySet()
        val uygulamalar = (d.get("uygulamalar") as? List<*>)?.mapNotNull { it as? Map<*, *> } ?: emptyList()
        val adlar = HashMap<String, String>()
        for (m in uygulamalar) {
            val p = m["p"] as? String ?: continue
            adlar[p] = (m["ad"] as? String) ?: p
        }
        if (engelli != sonEngelli) {
            sonEngelli = engelli
            kisitlilariCiz(engelli, adlar)
        }
        if (uygulamalar.isEmpty()) {
            if (uygulamaSayisi != 0) {
                uygulamaSayisi = 0
                uygulamaKutu.removeAllViews()
                uygulamaKutu.addView(T.yazi(this, "Uygulama listesi cocuk cihazindan bekleniyor...", 14f, T.SOLUK))
            }
            return
        }
        if (uygulamalar.size != uygulamaSayisi) {
            uygulamaSayisi = uygulamalar.size
            uygulamaKutu.removeAllViews()
            anahtarlar.clear()
            altYazilar.clear()
            for (m in uygulamalar) {
                val p = m["p"] as? String ?: continue
                val adi = (m["ad"] as? String) ?: p
                val satir = LinearLayout(this)
                satir.orientation = LinearLayout.HORIZONTAL
                satir.gravity = Gravity.CENTER_VERTICAL
                satir.setPadding(0, T.dp(this, 4), 0, T.dp(this, 4))
                val metin = LinearLayout(this)
                metin.orientation = LinearLayout.VERTICAL
                metin.addView(T.yazi(this, adi, 15f, T.YAZI))
                val alt = T.yazi(this, "", 12f, T.ANA)
                alt.visibility = View.GONE
                metin.addView(alt)
                altYazilar[p] = alt
                metin.setOnClickListener { uygulamaAyari(p, adi) }
                satir.addView(metin, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                val sw = SwitchCompat(this)
                sw.setOnCheckedChangeListener { _, acik ->
                    if (anahtarGuncelleniyor) return@setOnCheckedChangeListener
                    // acik = izinli, kapali = engelli
                    val deger = if (acik) FieldValue.arrayRemove(p) else FieldValue.arrayUnion(p)
                    ref.update("ayarlar.engelli", deger, "yeniler", FieldValue.arrayRemove(p))
                        .addOnSuccessListener { mesaj(adi + (if (acik) " izinli" else " engellendi")); Yardim.ebeveynOlayYaz(this, ref, son, adi + (if (acik) " açıldı" else " engellendi")) }
                        .addOnFailureListener { mesaj("Hata: " + it.message) }
                }
                satir.addView(sw)
                uygulamaKutu.addView(satir, T.genis())
                anahtarlar.add(Triple(p, adi, sw))
            }
            uygulamaFiltrele()
        }
        anahtarGuncelleniyor = true
        for ((p, _, sw) in anahtarlar) sw.isChecked = !engelli.contains(p)
        anahtarGuncelleniyor = false

        val limitler = a["uygLimit"] as? Map<*, *> ?: emptyMap<String, Any>()
        val okulIzinli = (a["okulIzinli"] as? List<*>)?.filterIsInstance<String>()?.toSet() ?: emptySet()
        val yeniler = (d.get("yeniler") as? List<*>)?.filterIsInstance<String>()?.toSet() ?: emptySet()
        for ((p, alt) in altYazilar) {
            val parca = mutableListOf<String>()
            if (yeniler.contains(p)) parca.add("YENI")
            val lim = (limitler[p] as? Number)?.toInt() ?: 0
            if (lim > 0) parca.add("Gunluk " + Yardim.sure(lim.toLong()))
            if (okulIzinli.contains(p)) parca.add("Okulda acik")
            alt.text = parca.joinToString("  ·  ")
            alt.visibility = if (parca.isEmpty()) View.GONE else View.VISIBLE
        }
    }

    private fun uygulamaAyari(p: String, adi: String) {
        val d = son ?: return
        val a = Yardim.ayarlar(d)
        val limitler = a["uygLimit"] as? Map<*, *> ?: emptyMap<String, Any>()
        val lim = (limitler[p] as? Number)?.toInt() ?: 0
        val okulda = ((a["okulIzinli"] as? List<*>)?.contains(p)) ?: false
        val herZaman = ((a["herZaman"] as? List<*>)?.contains(p)) ?: false
        val secenekler = arrayOf(
            "Gunluk sure siniri: " + (if (lim > 0) Yardim.sure(lim.toLong()) else "yok") + "  (degistir)",
            if (okulda) "Okul saatinde KAPAT" else "Okul saatinde ACIK olsun",
            if (herZaman) "Her zaman acik ozelligini KALDIR" else "Her zaman acik (acil - limit/kilit etkilemez)"
        )
        AlertDialog.Builder(this)
            .setTitle(adi)
            .setItems(secenekler) { _, i ->
                if (i == 2) {
                    val deger = if (herZaman) FieldValue.arrayRemove(p) else FieldValue.arrayUnion(p)
                    kaydet(hashMapOf("ayarlar.herZaman" to deger), adi + (if (herZaman) " artik normal kurallara tabi" else " her zaman acik"))
                } else if (i == 0) {
                    val sureler = arrayOf("Sinir yok", "15 dk", "30 dk", "45 dk", "1 saat", "1,5 saat", "2 saat")
                    val dk = intArrayOf(0, 15, 30, 45, 60, 90, 120)
                    AlertDialog.Builder(this)
                        .setTitle(adi + " - gunluk sure")
                        .setItems(sureler) { _, j ->
                            val deger: Any = if (dk[j] == 0) FieldValue.delete() else dk[j]
                            ref.update(com.google.firebase.firestore.FieldPath.of("ayarlar", "uygLimit", p), deger, com.google.firebase.firestore.FieldPath.of("yeniler"), FieldValue.arrayRemove(p))
                                .addOnSuccessListener { mesaj(adi + ": " + sureler[j]); Yardim.ebeveynOlayYaz(this, ref, son, adi + " günlük süresi: " + sureler[j]) }
                                .addOnFailureListener { mesaj("Hata: " + it.message) }
                        }
                        .show()
                } else {
                    val deger = if (okulda) FieldValue.arrayRemove(p) else FieldValue.arrayUnion(p)
                    kaydet(hashMapOf("ayarlar.okulIzinli" to deger), adi + (if (okulda) " okul saatinde kapali" else " okul saatinde acik"))
                }
            }
            .show()
    }

    private fun uygulamaFiltrele() {
        val q = aramaAlan.text.toString().trim().lowercase()
        for ((_, adi, sw) in anahtarlar) {
            val satir = sw.parent as? View ?: continue
            satir.visibility = if (q.isEmpty() || adi.lowercase().contains(q)) View.VISIBLE else View.GONE
        }
    }

    // ================= Islemler =================

    private fun kaydet(alanlar: Map<String, Any>, basari: String) {
        // Yapilan islem, yapan ebeveynin adiyla gunluge yazilir (iki ebeveyn de gorur)
        val tum = HashMap<String, Any>(alanlar)
        tum["ebeveynOlaylar"] = Yardim.ebeveynOlayListe(this, son, basari)
        ref.update(tum)
            .addOnSuccessListener { mesaj(basari) }
            .addOnFailureListener { mesaj("Hata: " + it.message) }
    }

    private fun kilitDegistir() {
        val d = son ?: return
        val yeni = !Yardim.kilitli(d)
        kaydet(hashMapOf("ayarlar.kilitli" to yeni, "ayarlar.kilitIzinDk" to 0, "ayarlar.kilitIzinZaman" to System.currentTimeMillis()), if (yeni) "Cihaz kilitlendi" else "Kilit açıldı")
        if (yeni) {
            val cev = Yardim.cevrimici(d)
            AlertDialog.Builder(this)
                .setTitle("Cihaz kilitlendi")
                .setMessage("Çocuk telefonunda hangi uygulama açılırsa açılsın kilit ekranı çıkar; telefon araması açık kalır. Tamamen açmak için 'Kilidi Aç'a basın. Belirli bir süre kullansın istiyorsanız 'Ek Süre Ver'den dakika seçin; süre bitince cihaz kendiliğinden tekrar kilitlenir." +
                    (if (!cev) "\n\nDikkat: cihaz şu an çevrimdışı (son görülme " + Yardim.sureOnce(d.getLong("sonGorulme") ?: 0L) + "). Kilit, telefon internete bağlanınca uygulanır." else ""))
                .setPositiveButton("Tamam", null)
                .show()
        }
    }

    private fun ozelLimit() {
        val d = son
        val alan = EditText(this)
        alan.inputType = android.text.InputType.TYPE_CLASS_NUMBER
        alan.hint = "Dakika (0 = limitsiz)"
        if (d != null && Yardim.limit(d) > 0) alan.setText(Yardim.limit(d).toString())
        val kap = LinearLayout(this)
        kap.setPadding(T.dp(this, 20), 0, T.dp(this, 20), 0)
        kap.addView(alan, T.genis())
        AlertDialog.Builder(this)
            .setTitle("Özel günlük süre")
            .setMessage("Kaç dakika olsun? Örnek: 90 = 1 saat 30 dakika.")
            .setView(kap)
            .setPositiveButton("Kaydet") { _, _ ->
                val dk = alan.text.toString().trim().toIntOrNull()
                if (dk == null || dk < 0) mesaj("Geçersiz değer")
                else limitKaydet(dk.coerceAtMost(24 * 60))
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun limitKaydet(dk: Int) {
        kaydet(hashMapOf("ayarlar.limitDk" to dk.coerceAtLeast(0)), "Limit: " + Yardim.limitYaz(dk))
    }

    private fun limitDegistir(fark: Int) {
        val d = son ?: return
        limitKaydet((Yardim.limit(d) + fark).coerceIn(0, 24 * 60))
    }

    private fun ekSureVer() {
        val secenekler = arrayOf("+15 dakika", "+30 dakika", "+1 saat", "Özel (dakika gir)…", "Bugünkü ek süreyi sıfırla")
        AlertDialog.Builder(this)
            .setTitle("Ek süre")
            .setItems(secenekler) { _, i ->
                when (i) {
                    0 -> ekSureEkle(15)
                    1 -> ekSureEkle(30)
                    2 -> ekSureEkle(60)
                    3 -> ozelEkSure()
                    else -> kaydet(hashMapOf("ayarlar.ekDk" to 0, "ayarlar.ekGun" to Yardim.bugun()), "Ek süre sıfırlandı")
                }
            }
            .show()
    }

    private fun ozelEkSure() {
        val alan = EditText(this)
        alan.inputType = android.text.InputType.TYPE_CLASS_NUMBER
        alan.hint = "Dakika"
        val kap = LinearLayout(this)
        kap.setPadding(T.dp(this, 20), 0, T.dp(this, 20), 0)
        kap.addView(alan, T.genis())
        AlertDialog.Builder(this)
            .setTitle("Ek süre (dakika)")
            .setMessage("Bugün için kaç dakika ek süre verilsin?")
            .setView(kap)
            .setPositiveButton("Ver") { _, _ ->
                val dk = alan.text.toString().trim().toIntOrNull()
                if (dk == null || dk <= 0) mesaj("Geçersiz değer")
                else ekSureEkle(dk.coerceAtMost(24 * 60))
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    // Ek sure mantigi (cocuk telefonuyla ayni kurallar):
    // - Telefon su an kapaliysa (kilit, uyku, ders, gunluk sure doldu) veya zaten gecici izin varsa:
    //   X dakika gecici izin verilir; bitince kurallar (kilit dahil) kaldigi yerden devam eder.
    // - Telefon acik ve gunluk limit varsa: limite X dakika eklenir.
    // - Hicbir sinir yoksa: "X dk kullansin, sonra kilitlensin" sorulur.
    private fun ekSureEkle(dk: Int, istekSil: Boolean = false) {
        val d = son ?: return
        val kapali = Yardim.kilitli(d) || etkinKuralMetni(d).isNotEmpty() || Yardim.izinKalanSn(d) > 0 ||
            (Yardim.limitBugun(d) > 0 && Yardim.simdikiSn(d) >= (Yardim.limitBugun(d) + Yardim.ekDk(d)) * 60L)
        if (kapali) {
            gecIciAc(d, dk, istekSil, false)
            return
        }
        if (Yardim.limitBugun(d) > 0) {
            val alanlar = hashMapOf<String, Any>(
                "ayarlar.ekDk" to Yardim.ekDk(d) + dk,
                "ayarlar.ekGun" to Yardim.bugun()
            )
            if (istekSil) { alanlar["istek"] = FieldValue.delete(); alanlar["istekOnay"] = System.currentTimeMillis(); alanlar["istekOnayDk"] = dk }
            kaydet(alanlar, "+" + dk + " dk ek süre verildi (günlük limite eklendi)")
            return
        }
        if (istekSil) {
            kaydet(hashMapOf<String, Any>("istek" to FieldValue.delete(), "istekOnay" to System.currentTimeMillis(), "istekOnayDk" to dk), "Telefon zaten serbest (sınır yok)")
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Telefon şu an serbest")
            .setMessage(ad + " şu an kilitli değil ve süre sınırı yok. " + dk + " dakika kullansın, süre bitince telefon kilitlensin mi?")
            .setPositiveButton(dk.toString() + " dk sonra kilitle") { _, _ -> gecIciAc(d, dk, false, true) }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    // Gecici izin: dk dakika gercek kullanim boyunca kilit/uyku/ders/sure sinirlari askida
    private fun gecIciAc(d: DocumentSnapshot, dk: Int, istekSil: Boolean, kilitle: Boolean) {
        val alanlar = hashMapOf<String, Any>()
        if (Yardim.izinKalanSn(d) > 0) {
            alanlar["ayarlar.kilitIzinDk"] = Yardim.kilitIzinDk(d) + dk
        } else {
            alanlar["ayarlar.kilitIzinDk"] = dk
            alanlar["ayarlar.kilitIzinGun"] = Yardim.bugun()
            alanlar["ayarlar.kilitIzinZaman"] = System.currentTimeMillis()
        }
        if (kilitle) alanlar["ayarlar.kilitli"] = true
        if (istekSil) { alanlar["istek"] = FieldValue.delete(); alanlar["istekOnay"] = System.currentTimeMillis(); alanlar["istekOnayDk"] = dk }
        val sonra = if (kilitle || Yardim.kilitli(d)) "süre bitince telefon tekrar kilitlenecek" else "süre bitince kurallar devam edecek"
        kaydet(alanlar, dk.toString() + " dk açıldı; " + sonra)
        if (!Yardim.cevrimici(d)) mesaj("Telefon şu an çevrimdışı; internete bağlanınca uygulanır")
    }

    private fun istekCevap(onay: Boolean) {
        val d = son ?: return
        val istek = d.get("istek") as? Map<*, *> ?: return
        if (onay) {
            ekSureEkle((istek["dk"] as? Number)?.toInt() ?: 15, true)
        } else {
            kaydet(hashMapOf("istek" to FieldValue.delete(), "istekRed" to System.currentTimeMillis()), "İstek reddedildi, çocuğa bildirildi")
        }
    }

    private fun saatSec(baslangic: Boolean) {
        val d = son ?: return
        val a = Yardim.ayarlar(d)
        val mevcut = (a[if (baslangic) "yatisBas" else "yatisBit"] as? Number)?.toInt() ?: -1
        val varsayilan = if (baslangic) 21 * 60 + 30 else 7 * 60
        val m = if (mevcut >= 0) mevcut else varsayilan
        TimePickerDialog(this, { _, s, dk ->
            val deger = s * 60 + dk
            val digerAnahtar = if (baslangic) "ayarlar.yatisBit" else "ayarlar.yatisBas"
            val diger = (a[if (baslangic) "yatisBit" else "yatisBas"] as? Number)?.toInt() ?: -1
            val alanlar = hashMapOf<String, Any>((if (baslangic) "ayarlar.yatisBas" else "ayarlar.yatisBit") to deger)
            if (diger < 0) alanlar[digerAnahtar] = if (baslangic) 7 * 60 else 21 * 60 + 30
            kaydet(alanlar, "Uyku saati kaydedildi")
        }, m / 60, m % 60, true).show()
    }

    private fun pinDegistir() {
        val alan = EditText(this)
        alan.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        alan.hint = "En az 4 rakam"
        val kap = LinearLayout(this)
        kap.setPadding(T.dp(this, 20), 0, T.dp(this, 20), 0)
        kap.addView(alan, T.genis())
        AlertDialog.Builder(this)
            .setTitle("Yeni ebeveyn PIN'i")
            .setMessage("Cocuk cihazinda ayarlara girmek ve engeli gecici kaldirmak icin kullanilir.")
            .setView(kap)
            .setPositiveButton("Kaydet") { _, _ ->
                val pin = alan.text.toString().trim()
                if (pin.length < 4) mesaj("PIN en az 4 rakam olmali")
                else kaydet(hashMapOf<String, Any>("ayarlar.pinHash" to Yardim.pinOzet(pin), "ayarlar.pin" to FieldValue.delete()), "PIN cihaza gönderildi")
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun canliAc() {
        canli = true
        canliBtn.text = "Takibi Durdur"
        canliBtn.background = T.sekil(T.KIRMIZI, T.dp(this, 14).toFloat())
        zamanlayici.removeCallbacks(canliUzat)
        zamanlayici.post(canliUzat)
        mesaj("Canli takip basladi")
    }

    private fun canliKapat() {
        canli = false
        zamanlayici.removeCallbacks(canliUzat)
        ref.update("canliBitis", 0L)
        canliBtn.text = "Canlı Takip"
        canliBtn.background = T.sekil(T.ANA, T.dp(this, 14).toFloat())
    }

    private fun haritayaGonder(lat: Double, lng: Double, dogruluk: Int) {
        haritaJs("konum(" + lat + "," + lng + "," + dogruluk + ");")
    }

    private fun haritaJs(js: String) {
        if (!haritaVar) return
        if (haritaHazir) harita.evaluateJavascript(js, null) else bekleyenKonum = (bekleyenKonum ?: "") + js
    }

    private fun telefonuCaldir() {
        AlertDialog.Builder(this)
            .setTitle("Telefonu çaldır")
            .setMessage(ad + " cihazi sessizde olsa bile 30 saniye alarm calacak.")
            .setPositiveButton("Çaldır") { _, _ ->
                kaydet(hashMapOf("caldir" to System.currentTimeMillis()), "Cihaz caliyor (cevrimiciyse)")
            }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    private fun bolgeEkle(bolgeAdi: String) {
        val d = son ?: return
        if (!konumVar) {
            mesaj("Once cihazin konumu gelmeli")
            return
        }
        val a = Yardim.ayarlar(d)
        val eski = (a["bolgeler"] as? List<*>)?.mapNotNull { it as? Map<*, *> } ?: emptyList()
        val yeni = ArrayList<HashMap<String, Any>>()
        for (b in eski) {
            val bAd = b["ad"] as? String ?: continue
            if (bAd == bolgeAdi) continue
            yeni.add(hashMapOf("ad" to bAd, "lat" to ((b["lat"] as? Number)?.toDouble() ?: 0.0),
                "lng" to ((b["lng"] as? Number)?.toDouble() ?: 0.0), "r" to ((b["r"] as? Number)?.toDouble() ?: 200.0)))
        }
        yeni.add(hashMapOf("ad" to bolgeAdi, "lat" to sonLat, "lng" to sonLng, "r" to 200.0))
        AlertDialog.Builder(this)
            .setTitle(bolgeAdi + " bolgesi")
            .setMessage(ad + " cihazinin su anki konumu (200 m cevresi) '" + bolgeAdi + "' olarak kaydedilsin mi? Girip cikinca olaylarda gorunur ve bildirim gelir.")
            .setPositiveButton("Kaydet") { _, _ -> kaydet(hashMapOf("ayarlar.bolgeler" to yeni), bolgeAdi + " kaydedildi") }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    private fun noktaSecildi(lat: Double, lng: Double) {
        AlertDialog.Builder(this)
            .setTitle("Seçilen nokta")
            .setMessage("Bu noktayı güvenli bölge olarak kaydet:")
            .setItems(arrayOf("Ev olarak kaydet", "Okul olarak kaydet", "Vazgeç")) { _, i ->
                when (i) {
                    0 -> bolgeKaydet("Ev", lat, lng)
                    1 -> bolgeKaydet("Okul", lat, lng)
                }
            }
            .show()
    }

    private fun bolgeKaydet(bolgeAdi: String, lat: Double, lng: Double) {
        val d = son ?: return
        val a = Yardim.ayarlar(d)
        val eski = (a["bolgeler"] as? List<*>)?.mapNotNull { it as? Map<*, *> } ?: emptyList()
        val yeni = ArrayList<HashMap<String, Any>>()
        for (b in eski) {
            val bAd = b["ad"] as? String ?: continue
            if (bAd == bolgeAdi) continue
            yeni.add(hashMapOf("ad" to bAd, "lat" to ((b["lat"] as? Number)?.toDouble() ?: 0.0),
                "lng" to ((b["lng"] as? Number)?.toDouble() ?: 0.0), "r" to ((b["r"] as? Number)?.toDouble() ?: 200.0)))
        }
        yeni.add(hashMapOf("ad" to bolgeAdi, "lat" to lat, "lng" to lng, "r" to 200.0))
        AlertDialog.Builder(this)
            .setTitle(bolgeAdi + " bölgesi")
            .setMessage("Seçilen nokta (200 m çevresi) '" + bolgeAdi + "' olarak kaydedilsin mi? Çocuk girip çıkınca olaylarda görünür ve bildirim gelir.")
            .setPositiveButton("Kaydet") { _, _ -> kaydet(hashMapOf("ayarlar.bolgeler" to yeni), bolgeAdi + " kaydedildi") }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    private fun bolgeSil() {
        val d = son ?: return
        val eski = (Yardim.ayarlar(d)["bolgeler"] as? List<*>)?.mapNotNull { it as? Map<*, *> } ?: emptyList()
        if (eski.isEmpty()) {
            mesaj("Silinecek bolge yok")
            return
        }
        val adlar = eski.map { (it["ad"] as? String) ?: "?" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Hangi bolge silinsin?")
            .setItems(adlar) { _, i ->
                val kalan = eski.filterIndexed { j, _ -> j != i }
                kaydet(hashMapOf("ayarlar.bolgeler" to kalan), adlar[i] + " silindi")
            }
            .show()
    }

    private fun okulSaatSec(baslangic: Boolean) {
        val d = son ?: return
        val a = Yardim.ayarlar(d)
        val mevcut = (a[if (baslangic) "okulBas" else "okulBit"] as? Number)?.toInt() ?: -1
        val m = if (mevcut >= 0) mevcut else if (baslangic) 8 * 60 else 15 * 60
        TimePickerDialog(this, { _, s, dk ->
            val deger = s * 60 + dk
            val diger = (a[if (baslangic) "okulBit" else "okulBas"] as? Number)?.toInt() ?: -1
            val alanlar = hashMapOf<String, Any>((if (baslangic) "ayarlar.okulBas" else "ayarlar.okulBit") to deger)
            if (diger < 0) alanlar[if (baslangic) "ayarlar.okulBit" else "ayarlar.okulBas"] = if (baslangic) 15 * 60 else 8 * 60
            if (dersListesi(a).isNotEmpty()) alanlar["ayarlar.okulDers"] = FieldValue.delete()
            kaydet(alanlar, "Okul saati kaydedildi")
        }, m / 60, m % 60, true).show()
    }

    // Su an telefonda etkin olan zaman kurali (uyku / ders)
    private fun etkinKuralMetni(d: DocumentSnapshot): String {
        val a = Yardim.ayarlar(d)
        val cal = java.util.Calendar.getInstance()
        val simdi = cal.get(java.util.Calendar.HOUR_OF_DAY) * 60 + cal.get(java.util.Calendar.MINUTE)
        val ys = (a["yatisBas"] as? Number)?.toInt() ?: -1
        val yb = (a["yatisBit"] as? Number)?.toInt() ?: -1
        if (ys >= 0 && yb >= 0 && ys != yb) {
            val uyku = if (ys < yb) simdi in ys until yb else (simdi >= ys || simdi < yb)
            if (uyku) return "🌙 Şu an uyku saati (" + Yardim.dkYaz(yb) + "'e kadar)"
        }
        val gun = cal.get(java.util.Calendar.DAY_OF_WEEK)
        if (gun != java.util.Calendar.SATURDAY && gun != java.util.Calendar.SUNDAY) {
            val ders = dersListesi(a).firstOrNull { simdi >= it.first && simdi < it.second }
            if (ders != null) return "🏫 Şu an derste (" + Yardim.dkYaz(ders.second) + "'de teneffüs)"
            val ob = (a["okulBas"] as? Number)?.toInt() ?: -1
            val obt = (a["okulBit"] as? Number)?.toInt() ?: -1
            if (dersListesi(a).isEmpty() && ob >= 0 && obt > ob && simdi >= ob && simdi < obt) return "🏫 Şu an okul saati (" + Yardim.dkYaz(obt) + "'e kadar)"
        }
        return ""
    }

    private fun dersListesi(a: Map<*, *>): List<Pair<Int, Int>> =
        ((a["okulDers"] as? List<*>)?.filterIsInstance<String>() ?: emptyList()).mapNotNull { p ->
            val x = p.split("-"); if (x.size == 2) (x[0].toIntOrNull() ?: -1) to (x[1].toIntOrNull() ?: -1) else null
        }.filter { it.first >= 0 && it.second > it.first }

    private fun dersOzet(d: List<Pair<Int, Int>>): String {
        val sb = StringBuilder("Pzt-Cuma, " + d.size + " ders:\n")
        d.forEachIndexed { i, b ->
            sb.append(i + 1).append(". ders  ").append(Yardim.dkYaz(b.first)).append(" - ").append(Yardim.dkYaz(b.second))
            if (i < d.size - 1) {
                val ara = d[i + 1].first - b.second
                sb.append(if (ara >= 30) "\n   🍽 Öğle arası " + ara + " dk (açık)" else "\n   ☕ Teneffüs " + ara + " dk (açık)")
            }
            sb.append("\n")
        }
        return sb.toString().trimEnd()
    }

    private fun dersProgramiAc() {
        val d = son ?: return
        val a = Yardim.ayarlar(d)
        val p = a["okulProg"] as? Map<*, *>
        fun deger(k: String, v: Int) = (p?.get(k) as? Number)?.toInt() ?: v
        var basDk = deger("bas", ((a["okulBas"] as? Number)?.toInt() ?: -1).let { if (it >= 0) it else 8 * 60 + 30 })
        val kutu = LinearLayout(this)
        kutu.orientation = LinearLayout.VERTICAL
        val pd = T.dp(this, 20)
        kutu.setPadding(pd, T.dp(this, 8), pd, 0)
        val basBtn = T.ikinci(this, "İlk ders başlangıcı  " + Yardim.dkYaz(basDk)) {}
        basBtn.setOnClickListener {
            TimePickerDialog(this, { _, s, m -> basDk = s * 60 + m; basBtn.text = "İlk ders başlangıcı  " + Yardim.dkYaz(basDk) }, basDk / 60, basDk % 60, true).show()
        }
        kutu.addView(basBtn, T.genis())
        fun alan(etiket: String, v: Int): EditText {
            kutu.addView(T.yazi(this, etiket, 13f, T.SOLUK).also { it.setPadding(0, T.dp(this, 10), 0, 0) })
            val e = EditText(this)
            e.inputType = InputType.TYPE_CLASS_NUMBER
            e.setText(v.toString())
            kutu.addView(e, T.genis())
            return e
        }
        val dersE = alan("Ders süresi (dk)", deger("ders", 40))
        val tenE = alan("Teneffüs (dk)", deger("ten", 10))
        val sayiE = alan("Günlük ders sayısı", deger("sayi", 7))
        val ogleSonraE = alan("Öğle arası kaçıncı dersten sonra (0 = yok)", deger("ogleSonra", 4))
        val ogleE = alan("Öğle arası süresi (dk)", deger("ogleDk", 45))
        AlertDialog.Builder(this)
            .setTitle("Ders Programı")
            .setView(android.widget.ScrollView(this).also { it.addView(kutu) })
            .setPositiveButton("Kaydet") { _, _ ->
                val ders = (dersE.text.toString().toIntOrNull() ?: 40).coerceIn(10, 120)
                val ten = (tenE.text.toString().toIntOrNull() ?: 10).coerceIn(0, 60)
                val sayi = (sayiE.text.toString().toIntOrNull() ?: 7).coerceIn(1, 12)
                val ogleSonra = (ogleSonraE.text.toString().toIntOrNull() ?: 0).coerceIn(0, sayi)
                val ogleDk = (ogleE.text.toString().toIntOrNull() ?: 45).coerceIn(0, 120)
                val bloklar = mutableListOf<String>()
                var t = basDk
                for (i in 1..sayi) {
                    bloklar.add(t.toString() + "-" + (t + ders))
                    t += ders
                    if (i < sayi) t += if (i == ogleSonra && ogleDk > 0) ogleDk else ten
                }
                if (t > 24 * 60) { mesaj("Program gece yarısını geçiyor, değerleri kontrol edin"); return@setPositiveButton }
                kaydet(hashMapOf<String, Any>(
                    "ayarlar.okulDers" to bloklar,
                    "ayarlar.okulBas" to basDk,
                    "ayarlar.okulBit" to t,
                    "ayarlar.okulProg" to hashMapOf("bas" to basDk, "ders" to ders, "ten" to ten, "sayi" to sayi, "ogleSonra" to ogleSonra, "ogleDk" to ogleDk)
                ), "Ders programı kaydedildi: " + sayi + " ders, " + Yardim.dkYaz(basDk) + " - " + Yardim.dkYaz(t))
            }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    private fun haritadaAc() {
        if (!konumVar) {
            mesaj("Henuz konum yok")
            return
        }
        val uri = Uri.parse("geo:" + sonLat + "," + sonLng + "?q=" + sonLat + "," + sonLng + "(" + Uri.encode(ad) + ")")
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (e: Exception) {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://maps.google.com/?q=" + sonLat + "," + sonLng)))
        }
    }

    private fun korumayiKaldir() {
        AlertDialog.Builder(this)
            .setTitle("Korumayı kaldır")
            .setMessage(ad + " cihazındaki silme koruması kaldırılacak. Çocuk cihazı internete bağlıyken birkaç saniye içinde uygulanır; sonra o cihazdan uygulamayı silebilirsiniz. Devam edilsin mi?")
            .setPositiveButton("Kaldır") { _, _ ->
                ref.update("korumaKaldir", System.currentTimeMillis())
                    .addOnSuccessListener { mesaj("Komut gönderildi. Çocuk cihazında koruma kaldırılıyor."); Yardim.ebeveynOlayYaz(this, ref, son, "silme korumasını kaldırdı") }
                    .addOnFailureListener { mesaj("Hata: " + it.message) }
            }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    private fun cihaziCikar() {
        AlertDialog.Builder(this)
            .setTitle("Emin misiniz?")
            .setMessage(ad + " listeden kaldırılır, verileri silinir ve aile erişimi kapatılır. Çocuk telefonundaki uygulama son kurallarla çalışmaya devam eder; tekrar eklemek için yeni kodla bağlanmalıdır.")
            .setPositiveButton("Çıkar") { _, _ ->
                // Cihazin aile uyeligini de sil: cikarilan telefon aile verisine bir daha erisemez
                val uid = son?.getString("uid")
                if (!uid.isNullOrEmpty()) ref.parent.parent?.collection("uyeler")?.document(uid)?.delete()
                ref.delete().addOnSuccessListener { finish() }
            }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    private fun mesaj(m: String) {
        Toast.makeText(this, m, Toast.LENGTH_SHORT).show()
    }

    companion object {
        private const val HARITA_HTML = """<!DOCTYPE html><html><head>
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css"/>
<script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script>
<style>html,body,#h{height:100%;margin:0;border-radius:14px}</style>
</head><body><div id="h"></div><script>
var h=L.map('h',{zoomControl:true,attributionControl:true}).setView([39.0,35.0],5);
L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png',{maxZoom:19,attribution:'© OpenStreetMap'}).addTo(h);
var m=null,c=null,ilk=true;
var bl=[];
function bolgeler(a){bl.forEach(function(x){h.removeLayer(x)});bl=[];
 a.forEach(function(b){bl.push(L.circle([b[0],b[1]],{radius:b[2],color:'#10B981',weight:2,fillOpacity:0.08}).addTo(h))});}
h.on('click', function(e){ if(window.Kopru && Kopru.secilen) Kopru.secilen(e.latlng.lat, e.latlng.lng); });
function konum(lat,lng,acc){
 if(m==null){m=L.circleMarker([lat,lng],{radius:9,color:'#fff',weight:3,fillColor:'#4F46E5',fillOpacity:1}).addTo(h);
  c=L.circle([lat,lng],{radius:acc,color:'#4F46E5',weight:1,fillOpacity:0.12}).addTo(h);}
 else{m.setLatLng([lat,lng]);c.setLatLng([lat,lng]);c.setRadius(acc);}
 if(ilk){h.setView([lat,lng],16);ilk=false;}else{h.panTo([lat,lng]);}
}
</script></body></html>"""
    }
}
