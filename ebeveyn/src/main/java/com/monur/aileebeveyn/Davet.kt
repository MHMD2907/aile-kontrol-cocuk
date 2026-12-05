// surum: 1.0.0 - M-ONUR Aile Kontrol Ebeveyn - es daveti (15 dk gecerli tek kullanimlik kod)
package com.monur.aileebeveyn

import android.app.Activity
import android.content.Intent
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AlertDialog

object Davet {

    // Esin telefonu icin tek kullanimlik 6 haneli kod uretir ve gosterir
    fun esDavetEt(a: Activity) {
        val kod = (100000..999999).random().toString()
        Bulut.girisYap(a, {
            Bulut.db().collection("eslesme").document(kod)
                .set(hashMapOf("aileId" to Yardim.aileId(a), "olusturma" to System.currentTimeMillis(), "tur" to "ebeveyn"))
                .addOnSuccessListener {
                    val kap = LinearLayout(a)
                    kap.orientation = LinearLayout.VERTICAL
                    kap.gravity = Gravity.CENTER_HORIZONTAL
                    kap.setPadding(T.dp(a, 20), T.dp(a, 8), T.dp(a, 20), 0)
                    val kodYazi = T.yazi(a, kod.substring(0, 3) + " " + kod.substring(3), 40f, T.ANA, true)
                    kodYazi.gravity = Gravity.CENTER
                    kap.addView(kodYazi, T.genis(T.dp(a, 8)))
                    kap.addView(T.yazi(a, "Eşinizin telefonunda Aile Kontrol Ebeveyn uygulamasını açıp 'Mevcut Aileye Katıl'a bassın ve bu kodu girsin.\n\nKod 15 dakika geçerlidir ve tek kullanımlıktır.", 15f, T.SOLUK))
                    AlertDialog.Builder(a)
                        .setTitle("Eş Davet Kodu")
                        .setView(kap)
                        .setPositiveButton("Paylaş") { _, _ ->
                            val i = Intent(Intent.ACTION_SEND)
                            i.type = "text/plain"
                            i.putExtra(Intent.EXTRA_TEXT, "Aile Kontrol Ebeveyn uygulamasında 'Mevcut Aileye Katıl'a bas ve bu kodu gir: " + kod + " (15 dakika geçerli)")
                            a.startActivity(Intent.createChooser(i, "Kodu eşinize gönderin"))
                        }
                        .setNegativeButton("Kapat", null)
                        .show()
                }
                .addOnFailureListener { Toast.makeText(a, "Hata: " + it.message, Toast.LENGTH_LONG).show() }
        }, { Toast.makeText(a, it, Toast.LENGTH_LONG).show() })
    }
}
