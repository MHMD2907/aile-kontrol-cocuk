// surum: 1.0.0 - M-ONUR Aile Cocuk Kontrol - gelismis koruma (erisilebilirlik)
package com.monur.ailekontrol

import android.accessibilityservice.AccessibilityService
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

// Sadece pencere bilgisini kullanir: ekran icerigi, mesaj veya yazilanlar okunmaz.
// Gorevi: engellenen uygulama kucuk pencereye (resim icinde resim) gecerse o pencereyi kapatmak.
class ErisimServisi : AccessibilityService() {

    companion object {
        @Volatile var ornek: ErisimServisi? = null
    }

    private var sonKontrol = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        ornek = this
    }

    override fun onDestroy() {
        ornek = null
        super.onDestroy()
    }

    override fun onInterrupt() {}

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        val t = e?.eventType ?: return
        if (t == AccessibilityEvent.TYPE_WINDOWS_CHANGED || t == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val simdi = System.currentTimeMillis()
            if (simdi - sonKontrol < 500) return
            sonKontrol = simdi
            pipKontrol()
        }
    }

    fun pipKontrol() {
        if (Build.VERSION.SDK_INT < 26) return
        val k = KontrolServisi.ornek ?: return
        try {
            for (w in windows) {
                if (!w.isInPictureInPictureMode) continue
                val kok = w.root
                val pkg = kok?.packageName?.toString()
                if (!k.pipKapatilmali(pkg)) continue
                var kapandi = false
                if (kok != null) {
                    kapandi = kok.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_DISMISS.id)
                    if (!kapandi) {
                        // Bazi surumlerde kapatma eylemi alt dugumde olur
                        for (i in 0 until kok.childCount) {
                            val c = kok.getChild(i) ?: continue
                            if (c.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_DISMISS.id)) { kapandi = true; break }
                        }
                    }
                }
                if (!kapandi) k.sesiDurdurDisaridan()
            }
        } catch (e: Exception) {
        }
    }
}
