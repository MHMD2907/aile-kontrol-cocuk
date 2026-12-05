// surum: 1.0.0 - M-ONUR Aile Cocuk Kontrol - engel ekrani (modern, ek sure iste)
package com.monur.ailekontrol

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

class EngelActivity : AppCompatActivity() {

    private lateinit var mesaj: TextView
    private lateinit var istekBtn: TextView
    private lateinit var istekDurum: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val kok = LinearLayout(this)
        kok.orientation = LinearLayout.VERTICAL
        kok.gravity = Gravity.CENTER
        val p = T.dp(this, 32)
        kok.setPadding(p, p, p, p)
        kok.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(T.ANA_KOYU, Color.parseColor("#1E1B4B")))

        val ikon = T.yazi(this, "🔒", 64f, Color.WHITE)
        ikon.gravity = Gravity.CENTER
        kok.addView(ikon, T.genis(T.dp(this, 12)))

        val baslik = T.yazi(this, "Mola zamanı", 26f, Color.WHITE, true)
        baslik.gravity = Gravity.CENTER
        kok.addView(baslik, T.genis(T.dp(this, 10)))

        mesaj = T.yazi(this, "", 17f, Color.parseColor("#C7D2FE"))
        mesaj.gravity = Gravity.CENTER
        kok.addView(mesaj, T.genis(T.dp(this, 36)))

        kok.addView(T.buton(this, "Ana Ekrana Dön", Color.WHITE, T.ANA_KOYU) { eveDon() }, T.genis(T.dp(this, 12)))

        istekBtn = T.buton(this, "Ek Süre İste", T.ANA) { ekSureIste(this) { durumYaz() } }
        kok.addView(istekBtn, T.genis(T.dp(this, 12)))

        istekDurum = T.yazi(this, "", 14f, Color.parseColor("#FDE68A"), true)
        istekDurum.gravity = Gravity.CENTER
        kok.addView(istekDurum, T.genis(T.dp(this, 24)))

        val ebeveyn = T.yazi(this, "Ebeveyn: PIN ile 15 dk izin ver", 14f, Color.parseColor("#A5B4FC"))
        ebeveyn.gravity = Gravity.CENTER
        ebeveyn.setPadding(0, T.dp(this, 8), 0, T.dp(this, 8))
        ebeveyn.setOnClickListener {
            if (!Ayarlar.pinVar(this)) return@setOnClickListener
            pinSor(this) {
                Ayarlar.geciciIzinVer(this, 15)
                finish()
            }
        }
        kok.addView(ebeveyn, T.genis())

        ViewCompat.setOnApplyWindowInsetsListener(kok) { v, insets ->
            val sb = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(p, p + sb.top, p, p + sb.bottom)
            insets
        }
        setContentView(kok)
        window.statusBarColor = T.ANA_KOYU
        sebepYaz()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                eveDon()
            }
        })
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        sebepYaz()
    }

    override fun onResume() {
        super.onResume()
        durumYaz()
    }

    private fun sebepYaz() {
        val sebep = intent.getStringExtra("sebep") ?: "Bu uygulama şu an kullanılamaz."
        mesaj.text = sebep
        // Ek sure sadece telefon genel olarak kapaliyken (kilit, uyku, ders, sure bitti) ve istek kurallari uygunsa
        val sureEngeli = intent.getBooleanExtra("sure", false)
        istekBtn.visibility = if (sureEngeli && Senkron.istekEngeli(this) == null) View.VISIBLE else View.GONE
    }

    private fun durumYaz() {
        if (::istekBtn.isInitialized && intent.getBooleanExtra("sure", false))
            istekBtn.visibility = if (Senkron.istekEngeli(this) == null) View.VISIBLE else View.GONE
        val t = Ayarlar.istekZamani(this)
        istekDurum.text = if (t > 0 && System.currentTimeMillis() - t < 60 * 60000L)
            "İsteğin ebeveynine iletildi, cevap bekleniyor."
        else
            ""
    }

    private fun eveDon() {
        val i = Intent(Intent.ACTION_MAIN)
        i.addCategory(Intent.CATEGORY_HOME)
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(i)
        finish()
    }
}
