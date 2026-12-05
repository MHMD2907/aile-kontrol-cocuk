// surum: 0.6.0 - M-ONUR Aile Kontrol Ebeveyn - uygulama ayarlari (ekleme, bildirim, cikis)
package com.monur.aileebeveyn

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat

class AyarlarEbeveyn : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val sayfa = T.sayfa(this, "Ayarlar", "Uygulama tercihleri")
        val kok = sayfa.icerik
        setContentView(sayfa.kok)

        // --- Ekleme ---
        val e = T.kart(this)
        e.addView(T.bolumBaslik(this, "Ekleme"))
        e.addView(T.buton(this, "+ Çocuk Cihazı Ekle") { cihazEkle() }, T.genis(T.dp(this, 8)))
        e.addView(T.ikinci(this, "Ebeveyn Davet Et") { esEkle() }, T.genis(T.dp(this, 8)))
        val adBtn = T.ikinci(this, "Adım: " + Yardim.ebeveynAdi(this).ifEmpty { "belirtilmedi" }) {}
        adBtn.setOnClickListener {
            val alan = android.widget.EditText(this)
            alan.setText(Yardim.ebeveynAdi(this))
            alan.hint = "Örn. Onur, Anne, Baba"
            val kap = LinearLayout(this)
            kap.setPadding(T.dp(this, 20), 0, T.dp(this, 20), 0)
            kap.addView(alan, T.genis())
            AlertDialog.Builder(this)
                .setTitle("Adınız")
                .setMessage("Yapılan işlemlerde kimin yaptığı bu adla görünür.")
                .setView(kap)
                .setPositiveButton("Kaydet") { _, _ ->
                    Yardim.ebeveynAdiKaydet(this, alan.text.toString())
                    adBtn.text = "Adım: " + Yardim.ebeveynAdi(this).ifEmpty { "belirtilmedi" }
                }
                .setNegativeButton("İptal", null)
                .show()
        }
        e.addView(adBtn, T.genis())
        kok.addView(e, T.genis(T.dp(this, 14)))

        // --- Bildirimler ---
        val k = T.kart(this)
        k.addView(T.bolumBaslik(this, "Bildirimler"))
        val satir = LinearLayout(this)
        satir.orientation = LinearLayout.HORIZONTAL
        satir.gravity = Gravity.CENTER_VERTICAL
        satir.setPadding(0, T.dp(this, 6), 0, T.dp(this, 6))
        val metin = LinearLayout(this)
        metin.orientation = LinearLayout.VERTICAL
        metin.addView(T.yazi(this, "Yeni uygulama penceresi", 16f, T.YAZI, true))
        metin.addView(T.yazi(this, "Çocuk yeni uygulama yükleyince ekranda 'Aç / Engelli kalsın' penceresi açılsın.", 13f, T.SOLUK))
        satir.addView(metin, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val sw = SwitchCompat(this)
        sw.isChecked = Yardim.yeniPopup(this)
        sw.setOnCheckedChangeListener { _, acik -> Yardim.yeniPopupKaydet(this, acik) }
        satir.addView(sw)
        k.addView(satir, T.genis())
        k.addView(
            T.yazi(this, "Pencere kapalıyken yeni uygulamalar yine de bildirim olarak gelir ve cihaz kartındaki listede 'YENİ' etiketiyle görünür.", 13f, T.SOLUK),
            T.genis()
        )
        kok.addView(k, T.genis(T.dp(this, 14)))

        // --- Gelismis ---
        val g = T.kart(this)
        g.addView(T.bolumBaslik(this, "Gelişmiş"))
        g.addView(T.yazi(this, "Bir cihazdaki silme korumasını kaldırıp o cihazda uygulamayı silmek için.", 13f, T.SOLUK), T.genis(T.dp(this, 8)))
        g.addView(T.ikinci(this, "Cihaz korumasını kaldır") { korumaKaldirSec() }, T.genis())
        kok.addView(g, T.genis(T.dp(this, 14)))

        // --- Hakkinda ---
        val b = T.kart(this)
        b.addView(T.bolumBaslik(this, "Hakkında"))
        b.addView(T.yazi(this, "M-ONUR Aile Kontrol - Ebeveyn\nSürüm: v" + BuildConfig.VERSION_CODE + " (" + BuildConfig.VERSION_NAME + ")\nTüm kurallar her cihazın kartından ayarlanır.", 14f, T.SOLUK))
        kok.addView(b, T.genis(T.dp(this, 14)))

        kok.addView(T.buton(this, "Uygulamadan Çık", T.KIRMIZI_ACIK, T.KIRMIZI) { finishAffinity() }, T.genis())
    }

    private fun cihazEkle() {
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
                    kap.addView(T.yazi(this, "Çocuğun cihazında Aile Çocuk Kontrol'ü açın, 'Aileye Bağlan'a basın ve bu kodu girin.\n\nKod 15 dakika geçerlidir.", 15f, T.SOLUK))
                    AlertDialog.Builder(this).setTitle("Eşleştirme Kodu").setView(kap).setPositiveButton("Tamam", null).show()
                }
                .addOnFailureListener { uyari("Hata: " + it.message) }
        }, { uyari(it) })
    }

    private fun korumaKaldirSec() {
        Bulut.girisYap(this, {
            Bulut.db().collection("aileler").document(Yardim.aileId(this)).collection("cihazlar").get()
                .addOnSuccessListener { qs ->
                    val cihazlar = qs.documents
                    if (cihazlar.isEmpty()) {
                        uyari("Kayıtlı cihaz yok")
                        return@addOnSuccessListener
                    }
                    val adlar = cihazlar.map {
                        val k = (it.get("izinler") as? Map<*, *>)?.get("koruma") as? Boolean ?: true
                        (it.getString("ad") ?: "Cihaz") + "  —  " + (if (k) "koruma açık" else "koruma kapalı")
                    }.toTypedArray()
                    AlertDialog.Builder(this)
                        .setTitle("Hangi cihaz?")
                        .setItems(adlar) { _, i ->
                            AlertDialog.Builder(this)
                                .setTitle("Korumayı kaldır")
                                .setMessage(adlar[i] + " cihazındaki silme koruması kaldırılacak. Emin misiniz?")
                                .setPositiveButton("Kaldır") { _, _ ->
                                    cihazlar[i].reference.update("korumaKaldir", System.currentTimeMillis())
                                        .addOnSuccessListener { uyari("Komut gönderildi: " + adlar[i]) }
                                        .addOnFailureListener { uyari("Hata: " + it.message) }
                                }
                                .setNegativeButton("Vazgeç", null)
                                .show()
                        }
                        .show()
                }
                .addOnFailureListener { uyari("Hata: " + it.message) }
        }, { uyari(it) })
    }

    private fun esEkle() = Davet.esDavetEt(this)

    private fun uyari(m: String) = android.widget.Toast.makeText(this, m, android.widget.Toast.LENGTH_LONG).show()
}
