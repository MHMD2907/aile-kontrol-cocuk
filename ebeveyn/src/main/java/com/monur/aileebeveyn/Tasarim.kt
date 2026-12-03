// surum: 0.2.0 - M-ONUR Aile Kontrol Ebeveyn - modern tasarim yardimcilari
package com.monur.aileebeveyn

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

class Sayfa(val kok: LinearLayout, val icerik: LinearLayout, val baslik: TextView, val altBaslik: TextView, val sag: TextView)

object T {
    val ANA = Color.parseColor("#F97316")
    val ANA_KOYU = Color.parseColor("#C2410C")
    val ANA_ACIK = Color.parseColor("#FFF3E6")
    val BASLIK = Color.parseColor("#0E7490")
    val BASLIK2 = Color.parseColor("#0891B2")
    val BASLIK_ACIK = Color.parseColor("#ECFEFF")
    val ARKA = Color.parseColor("#F4F6FB")
    val YAZI = Color.parseColor("#1F2937")
    val SOLUK = Color.parseColor("#6B7280")
    val CIZGI = Color.parseColor("#E5E7EB")
    val YESIL = Color.parseColor("#10B981")
    val YESIL_ACIK = Color.parseColor("#D1FAE5")
    val KIRMIZI = Color.parseColor("#EF4444")
    val KIRMIZI_ACIK = Color.parseColor("#FEE2E2")
    val TURUNCU = Color.parseColor("#F59E0B")
    val TURUNCU_ACIK = Color.parseColor("#FEF3C7")
    val TURUNCU_KOYU = Color.parseColor("#B45309")

    fun dp(c: Context, v: Int): Int = (v * c.resources.displayMetrics.density + 0.5f).toInt()

    fun sekil(renk: Int, yaricap: Float, cizgi: Int = 0, cizgiRenk: Int = 0): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(renk)
        g.cornerRadius = yaricap
        if (cizgi > 0) g.setStroke(cizgi, cizgiRenk)
        return g
    }

    fun genis(alt: Int = 0): LinearLayout.LayoutParams {
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.bottomMargin = alt
        return lp
    }

    fun agirlik(sol: Int = 0, sag: Int = 0): LinearLayout.LayoutParams {
        val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        lp.leftMargin = sol
        lp.rightMargin = sag
        return lp
    }

    fun yazi(c: Context, metin: String, boy: Float, renk: Int = YAZI, kalin: Boolean = false): TextView {
        val tv = TextView(c)
        tv.text = metin
        tv.textSize = boy
        tv.setTextColor(renk)
        if (kalin) tv.setTypeface(Typeface.DEFAULT, Typeface.BOLD)
        return tv
    }

    fun kart(c: Context, arka: Int = Color.WHITE): LinearLayout {
        val k = LinearLayout(c)
        k.orientation = LinearLayout.VERTICAL
        val p = dp(c, 16)
        k.setPadding(p, p, p, p)
        k.background = sekil(arka, dp(c, 20).toFloat())
        k.elevation = dp(c, 2).toFloat()
        return k
    }

    fun buton(c: Context, metin: String, arka: Int = ANA, yaziRenk: Int = Color.WHITE, tik: () -> Unit): TextView {
        val b = TextView(c)
        b.text = metin
        b.textSize = 16f
        b.setTextColor(yaziRenk)
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD)
        b.gravity = Gravity.CENTER
        val p = dp(c, 14)
        b.setPadding(p, p, p, p)
        val sekil = sekil(arka, dp(c, 14).toFloat())
        b.background = RippleDrawable(ColorStateList.valueOf(Color.parseColor("#33000000")), sekil, null)
        b.isClickable = true
        b.isFocusable = true
        b.setOnClickListener { tik() }
        return b
    }

    fun ikinci(c: Context, metin: String, tik: () -> Unit): TextView = buton(c, metin, ANA_ACIK, ANA, tik)

    fun bolumBaslik(c: Context, metin: String): TextView {
        val tv = yazi(c, metin, 17f, BASLIK, true)
        tv.setPadding(0, 0, 0, dp(c, 10))
        return tv
    }

    fun rozet(c: Context, metin: String, arka: Int, yaziRenk: Int): TextView {
        val tv = yazi(c, metin, 12f, yaziRenk, true)
        val y = dp(c, 4)
        val x = dp(c, 10)
        tv.setPadding(x, y, x, y)
        tv.background = sekil(arka, dp(c, 12).toFloat())
        return tv
    }

    fun sayfa(a: Activity, baslik: String, alt: String, bas: Int = BASLIK, bit: Int = BASLIK2): Sayfa {
        val kok = LinearLayout(a)
        kok.orientation = LinearLayout.VERTICAL
        kok.setBackgroundColor(bas)

        val ust = LinearLayout(a)
        ust.orientation = LinearLayout.HORIZONTAL
        ust.gravity = Gravity.CENTER_VERTICAL
        val gr = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(bas, bit))
        ust.background = gr
        ust.setPadding(dp(a, 16), dp(a, 14), dp(a, 16), dp(a, 18))

        val logo = android.widget.ImageView(a)
        logo.setImageResource(R.mipmap.ic_launcher)
        logo.scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
        logo.clipToOutline = true
        logo.outlineProvider = object : android.view.ViewOutlineProvider() {
            override fun getOutline(v: android.view.View, o: android.graphics.Outline) {
                o.setOval(0, 0, v.width, v.height)
            }
        }
        val logoLp = LinearLayout.LayoutParams(dp(a, 46), dp(a, 46))
        logoLp.rightMargin = dp(a, 12)
        ust.addView(logo, logoLp)

        val metinler = LinearLayout(a)
        metinler.orientation = LinearLayout.VERTICAL
        val b = yazi(a, baslik, 22f, Color.WHITE, true)
        val s = yazi(a, alt, 14f, Color.parseColor("#CFFAFE"))
        metinler.addView(b)
        metinler.addView(s)
        ust.addView(metinler, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val sag = yazi(a, "", 24f, Color.WHITE, true)
        sag.setPadding(dp(a, 12), dp(a, 4), dp(a, 4), dp(a, 4))
        sag.visibility = View.GONE
        ust.addView(sag)
        kok.addView(ust)

        val kaydirma = ScrollView(a)
        kaydirma.setBackgroundColor(ARKA)
        kaydirma.isFillViewport = true
        val icerik = LinearLayout(a)
        icerik.orientation = LinearLayout.VERTICAL
        val p = dp(a, 16)
        icerik.setPadding(p, p, p, dp(a, 32))
        kaydirma.addView(icerik)
        kok.addView(kaydirma, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        ViewCompat.setOnApplyWindowInsetsListener(kok) { v, insets ->
            val sb = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(0, sb.top, 0, 0)
            icerik.setPadding(p, p, p, dp(a, 32) + sb.bottom)
            insets
        }
        a.window.statusBarColor = bas
        return Sayfa(kok, icerik, b, s, sag)
    }
}

class Halka(c: Context, private val boyDp: Int) : View(c) {
    var oran = 0f
    var renk = T.ANA
    var ustYazi = ""
    var altYazi = ""
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()

    fun ayarla(oran: Float, renk: Int, ust: String, alt: String) {
        this.oran = oran
        this.renk = renk
        ustYazi = ust
        altYazi = alt
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val s = T.dp(context, boyDp)
        setMeasuredDimension(s, s)
    }

    override fun onDraw(cv: Canvas) {
        super.onDraw(cv)
        val w = width.toFloat()
        val kal = w * 0.09f
        r.set(kal / 2, kal / 2, w - kal / 2, height - kal / 2)
        p.style = Paint.Style.STROKE
        p.strokeWidth = kal
        p.strokeCap = Paint.Cap.ROUND
        p.color = T.CIZGI
        cv.drawArc(r, 0f, 360f, false, p)
        val o = oran.coerceIn(0f, 1f)
        if (o > 0f) {
            p.color = renk
            cv.drawArc(r, -90f, 360f * o, false, p)
        }
        p.style = Paint.Style.FILL
        p.textAlign = Paint.Align.CENTER
        p.color = T.YAZI
        p.isFakeBoldText = true
        p.textSize = w * 0.22f
        while (p.measureText(ustYazi) > w * 0.68f && p.textSize > 8f) p.textSize -= 1f
        cv.drawText(ustYazi, w / 2f, height / 2f + p.textSize * 0.3f, p)
        p.isFakeBoldText = false
        p.color = T.SOLUK
        p.textSize = w * 0.1f
        while (p.measureText(altYazi) > w * 0.7f && p.textSize > 8f) p.textSize -= 1f
        cv.drawText(altYazi, w / 2f, height / 2f + w * 0.22f, p)
    }
}
