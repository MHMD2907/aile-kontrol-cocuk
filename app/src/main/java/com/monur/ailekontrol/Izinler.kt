// surum: 0.10.0 - M-ONUR Aile Cocuk Kontrol - izin ve koruma kontrolleri
package com.monur.ailekontrol

import android.Manifest
import android.app.AppOpsManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.provider.Settings
import androidx.core.content.ContextCompat

object Izinler {

    @Suppress("DEPRECATION")
    fun kullanim(c: Context): Boolean {
        val ops = c.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mod = ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName)
        return mod == AppOpsManager.MODE_ALLOWED
    }

    fun ustte(c: Context): Boolean = Settings.canDrawOverlays(c)

    fun konum(c: Context): Boolean =
        ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun arkaPlanKonum(c: Context): Boolean =
        Build.VERSION.SDK_INT < 29 ||
            ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun koruma(c: Context): Boolean {
        val dpm = c.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        return dpm.isAdminActive(ComponentName(c, AdminReceiver::class.java))
    }

    // Pil kisitlamasi yok mu (arka planda kapanmamak icin)
    fun pilMuaf(c: Context): Boolean = try {
        (c.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager).isIgnoringBatteryOptimizations(c.packageName)
    } catch (e: Exception) {
        true
    }

    // Gelismis koruma (erisilebilirlik servisi) acik mi
    fun erisim(c: Context): Boolean = try {
        (Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: "")
            .split(":").any { it.startsWith(c.packageName + "/") }
    } catch (e: Exception) {
        false
    }

    // Engelleme icin sart olanlar
    fun servisHazir(c: Context): Boolean = kullanim(c) && ustte(c)

    // Kurulum sihirbazinin bitmesi icin sart olanlar
    fun kurulumTamam(c: Context): Boolean = Ayarlar.bagli(c) && servisHazir(c) && koruma(c) && konum(c) && pilMuaf(c)

    fun ozet(c: Context): HashMap<String, Any> = hashMapOf(
        "kullanim" to kullanim(c),
        "ustte" to ustte(c),
        "konum" to (konum(c) && arkaPlanKonum(c)),
        "koruma" to koruma(c),
        "pil" to pilMuaf(c),
        "erisim" to erisim(c)
    )
}
