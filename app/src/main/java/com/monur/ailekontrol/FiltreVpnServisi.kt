// surum: 0.1.0 - M-ONUR Aile Cocuk Kontrol - icerik filtresi (DNS yonlendiren yerel VPN)
// Sadece DNS sorgularini suzen aile DNS'ine yonlendirir; diger trafik dogrudan gider.
package com.monur.ailekontrol

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

class FiltreVpnServisi : VpnService() {

    private var tun: ParcelFileDescriptor? = null
    private var calisiyor = false
    private var is_: Thread? = null

    companion object {
        // Sanal adresler (gercek ag ile cakismayan)
        const val YEREL = "10.111.222.3"
        const val DNS_SANAL = "10.111.222.4"
        // AdGuard Family DNS (yetiskin + zararli engelli)
        const val UST_DNS = "94.140.14.15"
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "dur") {
            durdur()
            stopSelf()
            return START_NOT_STICKY
        }
        if (!calisiyor) basla()
        return START_STICKY
    }

    override fun onDestroy() {
        durdur()
        super.onDestroy()
    }

    private fun onPlanBildirim() {
        val kanal = "aile_filtre"
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel(kanal, "Icerik filtresi", NotificationManager.IMPORTANCE_MIN))
        }
        val b = NotificationCompat.Builder(this, kanal)
            .setContentTitle("Icerik filtresi aktif")
            .setContentText("Zararli ve yetiskin siteler engelleniyor")
            .setSmallIcon(R.mipmap.ic_launcher)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(7, b, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(7, b)
        }
    }

    private fun basla() {
        try {
            onPlanBildirim()
            val b = Builder()
            b.setSession("Aile Icerik Filtresi")
            b.addAddress(YEREL, 32)
            b.addDnsServer(DNS_SANAL)
            b.addRoute(DNS_SANAL, 32)
            b.setMtu(1500)
            tun = b.establish() ?: return
            calisiyor = true
            is_ = Thread { dongu() }
            is_?.start()
        } catch (e: Exception) {
            durdur()
            stopSelf()
        }
    }

    private fun durdur() {
        calisiyor = false
        try {
            is_?.interrupt()
        } catch (e: Exception) {
        }
        is_ = null
        try {
            tun?.close()
        } catch (e: Exception) {
        }
        tun = null
    }

    private fun dongu() {
        val t = tun ?: return
        val giris = FileInputStream(t.fileDescriptor)
        val cikis = FileOutputStream(t.fileDescriptor)
        val tampon = ByteArray(32767)
        val soket = DatagramSocket()
        protect(soket)
        soket.soTimeout = 4000
        try {
            while (calisiyor) {
                val n = try {
                    giris.read(tampon)
                } catch (e: Exception) {
                    break
                }
                if (n <= 0) continue
                try {
                    dnsIsle(tampon, n, cikis, soket)
                } catch (e: Exception) {
                }
            }
        } finally {
            try {
                soket.close()
            } catch (e: Exception) {
            }
        }
    }

    // IPv4 + UDP(53) paketini al, DNS sorgusunu aile DNS'ine yolla, cevabi geri yaz
    private fun dnsIsle(paket: ByteArray, boy: Int, cikis: FileOutputStream, soket: DatagramSocket) {
        if (boy < 28) return
        val ihl = (paket[0].toInt() and 0x0F) * 4
        val protokol = paket[9].toInt() and 0xFF
        if (protokol != 17) return // sadece UDP
        val udp = ihl
        val hedefPort = ((paket[udp + 2].toInt() and 0xFF) shl 8) or (paket[udp + 3].toInt() and 0xFF)
        if (hedefPort != 53) return
        val udpBoyu = ((paket[udp + 4].toInt() and 0xFF) shl 8) or (paket[udp + 5].toInt() and 0xFF)
        val veriBas = udp + 8
        val veriBoy = udpBoyu - 8
        if (veriBoy <= 0 || veriBas + veriBoy > boy) return

        val sorgu = paket.copyOfRange(veriBas, veriBas + veriBoy)
        val cevap = ByteArray(2048)
        val dp = DatagramPacket(sorgu, sorgu.size, InetAddress.getByName(UST_DNS), 53)
        soket.send(dp)
        val alinan = DatagramPacket(cevap, cevap.size)
        soket.receive(alinan)
        val cevapBoy = alinan.length

        // Yeni IPv4+UDP paketi kur (kaynak<->hedef ters)
        val toplam = ihl + 8 + cevapBoy
        val out = ByteArray(toplam)
        // IP basligi kopyala
        System.arraycopy(paket, 0, out, 0, ihl)
        // toplam uzunluk
        out[2] = ((toplam shr 8) and 0xFF).toByte()
        out[3] = (toplam and 0xFF).toByte()
        // IP adreslerini ters cevir (src<->dst), ofset 12..15 src, 16..19 dst
        for (i in 0 until 4) {
            val s = paket[12 + i]
            out[12 + i] = paket[16 + i]
            out[16 + i] = s
        }
        // IP checksum sifirla ve hesapla
        out[10] = 0; out[11] = 0
        val ipCk = checksum(out, 0, ihl)
        out[10] = ((ipCk shr 8) and 0xFF).toByte()
        out[11] = (ipCk and 0xFF).toByte()
        // UDP basligi: portlari ters cevir
        out[ihl] = paket[udp + 2]; out[ihl + 1] = paket[udp + 3]       // src port = eski hedef (53)
        out[ihl + 2] = paket[udp]; out[ihl + 3] = paket[udp + 1]       // dst port = eski kaynak
        val udpLen = 8 + cevapBoy
        out[ihl + 4] = ((udpLen shr 8) and 0xFF).toByte()
        out[ihl + 5] = (udpLen and 0xFF).toByte()
        out[ihl + 6] = 0; out[ihl + 7] = 0 // UDP checksum 0 = IPv4'te gecerli
        System.arraycopy(cevap, 0, out, ihl + 8, cevapBoy)
        cikis.write(out, 0, toplam)
    }

    private fun checksum(b: ByteArray, bas: Int, boy: Int): Int {
        var toplam = 0L
        var i = bas
        val son = bas + boy
        while (i + 1 < son) {
            toplam += ((b[i].toInt() and 0xFF) shl 8) or (b[i + 1].toInt() and 0xFF)
            i += 2
        }
        if (i < son) toplam += (b[i].toInt() and 0xFF) shl 8
        while (toplam shr 16 != 0L) toplam = (toplam and 0xFFFF) + (toplam shr 16)
        return (toplam.inv() and 0xFFFF).toInt()
    }
}
