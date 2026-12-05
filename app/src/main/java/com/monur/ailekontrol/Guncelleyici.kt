// surum: 1.0.0 - M-ONUR Aile Kontrol - uygulama ici guncelleme (dogru surumu indirir, eski APK karismaz)
package com.monur.ailekontrol

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.FileProvider
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

object Guncelleyici {

    // kod: GitHub surum numarasi (v54 -> 54), apk: app-debug.apk / ebeveyn-debug.apk
    fun indirVeKur(a: Activity, kod: Int, apk: String) {
        if (Build.VERSION.SDK_INT >= 26 && !a.packageManager.canRequestPackageInstalls()) {
            AlertDialog.Builder(a)
                .setTitle("Bir kerelik izin")
                .setMessage("Güncellemeyi kurabilmek için açılan ekranda 'Bu kaynaktan izin ver' seçeneğini açın, sonra geri dönüp tekrar Güncelle'ye basın.")
                .setPositiveButton("İzni aç") { _, _ ->
                    try {
                        a.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.packageName)))
                    } catch (e: Exception) {
                    }
                }
                .setNegativeButton("Vazgeç", null)
                .show()
            return
        }
        val yazi = TextView(a)
        val p = (a.resources.displayMetrics.density * 24).toInt()
        yazi.setPadding(p, p, p, p)
        yazi.textSize = 16f
        yazi.text = "v" + kod + " indiriliyor..."
        val dlg = AlertDialog.Builder(a).setTitle("Güncelleme").setView(yazi).setCancelable(false).show()
        thread {
            try {
                val klasor = File(a.cacheDir, "guncelleme")
                klasor.mkdirs()
                klasor.listFiles()?.forEach { it.delete() }   // eski indirmeler silinir
                val dosya = File(klasor, "v" + kod + "-" + apk)
                var adres = "https://github.com/MHMD2907/aile-kontrol-cocuk/releases/download/v" + kod + "/" + apk
                var bag: HttpURLConnection
                var yonlendirme = 0
                while (true) {
                    bag = URL(adres).openConnection() as HttpURLConnection
                    bag.instanceFollowRedirects = false
                    bag.connectTimeout = 20000
                    bag.readTimeout = 60000
                    val c = bag.responseCode
                    if (c in 300..399 && yonlendirme < 5) {
                        adres = bag.getHeaderField("Location") ?: break
                        bag.disconnect()
                        yonlendirme++
                        continue
                    }
                    break
                }
                if (bag.responseCode != 200) throw Exception("Sunucu cevabı " + bag.responseCode)
                val toplam = bag.contentLength.toLong()
                var inen = 0L
                var sonYuzde = -1
                bag.inputStream.use { gir ->
                    dosya.outputStream().use { cik ->
                        val tampon = ByteArray(64 * 1024)
                        while (true) {
                            val n = gir.read(tampon)
                            if (n < 0) break
                            cik.write(tampon, 0, n)
                            inen += n
                            if (toplam > 0) {
                                val y = (inen * 100 / toplam).toInt()
                                if (y != sonYuzde) {
                                    sonYuzde = y
                                    a.runOnUiThread { yazi.text = "v" + kod + " indiriliyor... %" + y }
                                }
                            }
                        }
                    }
                }
                a.runOnUiThread {
                    dlg.dismiss()
                    val uri = FileProvider.getUriForFile(a, a.packageName + ".dosya", dosya)
                    val i = Intent(Intent.ACTION_VIEW)
                    i.setDataAndType(uri, "application/vnd.android.package-archive")
                    i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    a.startActivity(i)
                }
            } catch (e: Exception) {
                a.runOnUiThread {
                    dlg.dismiss()
                    AlertDialog.Builder(a).setTitle("İndirilemedi").setMessage("İnternet bağlantısını kontrol edip tekrar deneyin.\n(" + e.message + ")").setPositiveButton("Tamam", null).show()
                }
            }
        }
    }
}
