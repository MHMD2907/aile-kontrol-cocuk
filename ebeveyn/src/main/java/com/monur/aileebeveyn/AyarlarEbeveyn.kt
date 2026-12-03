// surum: 0.3.0 - M-ONUR Aile Kontrol Ebeveyn - uygulama ayarlari (bildirim/pencere tercihleri)
package com.monur.aileebeveyn

import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat

class AyarlarEbeveyn : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val sayfa = T.sayfa(this, "Ayarlar", "Uygulama tercihleri")
        val kok = sayfa.icerik
        setContentView(sayfa.kok)

        val k = T.kart(this)
        k.addView(T.bolumBaslik(this, "Bildirimler"))

        // Yeni uygulama acilir penceresi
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

        val a = T.yazi(
            this,
            "Pencere kapaliyken yeni uygulamalar yine de bildirim olarak gelir ve cihaz kartindaki uygulama listesinde 'YENI' etiketiyle gorunur.",
            13f, T.SOLUK
        )
        a.setPadding(0, T.dp(this, 8), 0, 0)
        k.addView(a)

        kok.addView(k, T.genis(T.dp(this, 14)))

        // Bilgi
        val b = T.kart(this)
        b.addView(T.bolumBaslik(this, "Hakkinda"))
        b.addView(T.yazi(this, "M-ONUR Aile Kontrol - Ebeveyn\nSürüm: v" + BuildConfig.VERSION_CODE + " (" + BuildConfig.VERSION_NAME + ")\nTüm kurallar her cihazın kartından ayarlanır.", 14f, T.SOLUK))
        kok.addView(b, T.genis(T.dp(this, 14)))

        kok.addView(T.buton(this, "Uygulamadan Çık", T.KIRMIZI_ACIK, T.KIRMIZI) {
            finishAffinity()
        }, T.genis())
    }
}
