package com.hotspotrelay.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors

/**
 * TCP relay: listens on 0.0.0.0:<listenPort> (reachable from hotspot clients)
 * and forwards every connection to 127.0.0.1:<targetPort> (V2Box local proxy).
 * Works for both HTTP and SOCKS5 because it only copies bytes.
 */
class RelayService : Service() {

    companion object {
        const val ACTION_START = "com.hotspotrelay.app.START"
        const val ACTION_STOP = "com.hotspotrelay.app.STOP"
        const val ACTION_STATE = "com.hotspotrelay.app.STATE"
        @Volatile var running = false
        @Volatile var error: String? = null
    }

    private val servers = mutableListOf<ServerSocket>()
    private val pool = Executors.newCachedThreadPool()
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> stopRelay()
            ACTION_START -> {
                goForeground()
                startRelay()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        closeAll()
        super.onDestroy()
    }

    private fun startRelay() {
        if (running) return
        val cfg = Config(this)
        try {
            listOf(cfg.listenSocks to cfg.targetSocks, cfg.listenHttp to cfg.targetHttp).forEach { (lp, tp) ->
                val ss = ServerSocket()
                ss.reuseAddress = true
                ss.bind(InetSocketAddress("0.0.0.0", lp))
                servers.add(ss)
                pool.execute {
                    while (!ss.isClosed) {
                        val c = try { ss.accept() } catch (_: Exception) { break }
                        pool.execute { handle(c, tp) }
                    }
                }
            }
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "HotspotRelay:relay").apply { acquire() }
            @Suppress("DEPRECATION")
            wifiLock = (applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager)
                .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "HotspotRelay:wifi").apply { acquire() }
            running = true
            error = null
        } catch (e: Exception) {
            closeAll()
            error = e.message ?: e.javaClass.simpleName
            running = false
            notifyState()
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }
        notifyState()
    }

    private fun stopRelay() {
        closeAll()
        running = false
        error = null
        notifyState()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun closeAll() {
        servers.forEach { try { it.close() } catch (_: Exception) {} }
        servers.clear()
        try { wakeLock?.takeIf { it.isHeld }?.release() } catch (_: Exception) {}
        try { wifiLock?.takeIf { it.isHeld }?.release() } catch (_: Exception) {}
        wakeLock = null
        wifiLock = null
    }

    private fun notifyState() {
        sendBroadcast(Intent(ACTION_STATE).setPackage(packageName))
    }

    private fun handle(client: Socket, targetPort: Int) {
        val target = Socket()
        try {
            target.connect(InetSocketAddress("127.0.0.1", targetPort), 5000)
            client.tcpNoDelay = true
            target.tcpNoDelay = true
            pool.execute { pipe(client.getInputStream(), target.getOutputStream(), client, target) }
            pipe(target.getInputStream(), client.getOutputStream(), client, target)
        } catch (_: Exception) {
            close(client, target)
        }
    }

    private fun pipe(i: InputStream, o: OutputStream, a: Socket, b: Socket) {
        val buf = ByteArray(16 * 1024)
        try {
            while (true) {
                val n = i.read(buf)
                if (n < 0) break
                o.write(buf, 0, n)
                o.flush()
            }
        } catch (_: Exception) {
        } finally {
            close(a, b)
        }
    }

    private fun close(vararg s: Socket) = s.forEach { try { it.close() } catch (_: Exception) {} }

    private fun goForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel("relay", "Relay", NotificationManager.IMPORTANCE_LOW))
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, RelayService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE
        )
        val n: Notification = NotificationCompat.Builder(this, "relay")
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.notif_running))
            .setContentIntent(open)
            .addAction(0, getString(R.string.stop), stop)
            .setOngoing(true)
            .build()
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, 1, n, type)
    }
}
