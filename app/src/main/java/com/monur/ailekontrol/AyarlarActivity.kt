// surum: 1.1.0 - M-ONUR Aile Cocuk Kontrol - cocuk ayar/durum ekrani (modern, kural duzenleme yok)
package com.monur.ailekontrol

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class AyarlarActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val sayfa = T.sayfa(this, "Ayarlar", "Bu cihaz")
        val kok = sayfa.icerik
        setContentView(sayfa.kok)

        // Durum karti
        val d = T.kart(this)
        d.addView(T.bolumBaslik(this, "Durum"))
        d.addView(durumSatiri("Aileye bağlı", Ayarlar.bagli(this)))
        d.addView(durumSatiri("Kullanım erişimi", Izinler.kullanim(this)))
        d.addView(durumSatiri("Üstte gösterme", Izinler.ustte(this)))
        d.addView(durumSatiri("Konum (her zaman)", Izinler.konum(this) && Izinler.arkaPlanKonum(this)))
        d.addView(durumSatiri("Silme koruması", Izinler.koruma(this)))
        kok.addView(d, T.genis(T.dp(this, 14)))

        // Bilgi
        val b = T.kart(this)
        b.addView(T.bolumBaslik(this, "Kurallar"))
        b.addView(T.yazi(this, "Süre limiti, uyku saati, engellenen uygulamalar ve diğer kurallar ebeveyn telefonundan belirlenir. Bu cihazdan değiştirilemez.", 14f, T.SOLUK))
        kok.addView(b, T.genis(T.dp(this, 14)))

        // Guvenlik
        val g = T.kart(this)
        g.addView(T.bolumBaslik(this, "Güvenlik"))
        g.addView(T.buton(this, "PIN Değiştir") { pinBelirle(this) { Senkron.pinGonder(this) } }, T.genis())
        kok.addView(g, T.genis(T.dp(this, 14)))

        kok.addView(T.buton(this, "Uygulamadan Çık", T.KIRMIZI_ACIK, T.KIRMIZI) {
            Toast.makeText(this, "Koruma arka planda çalışmaya devam eder", Toast.LENGTH_SHORT).show()
            finishAffinity()
        }, T.genis())
    }

    private fun durumSatiri(ad: String, tamam: Boolean): TextView {
        val tv = T.yazi(this, (if (tamam) "✓  " else "✗  ") + ad, 15f, if (tamam) T.YESIL else T.KIRMIZI)
        tv.setPadding(0, T.dp(this, 6), 0, T.dp(this, 6))
        return tv
    }
}
