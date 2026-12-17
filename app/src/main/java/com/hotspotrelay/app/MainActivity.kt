package com.hotspotrelay.app

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.color.MaterialColors
import com.hotspotrelay.app.databinding.ActivityMainBinding
import java.net.Inet4Address
import java.net.NetworkInterface

class MainActivity : AppCompatActivity() {

    private lateinit var b: ActivityMainBinding
    private lateinit var cfg: Config

    private val notifPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { launchService() }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) = render()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)
        cfg = Config(this)
        b.listenSocks.setText(cfg.listenSocks.toString())
        b.targetSocks.setText(cfg.targetSocks.toString())
        b.listenHttp.setText(cfg.listenHttp.toString())
        b.targetHttp.setText(cfg.targetHttp.toString())
        b.btnPower.setOnClickListener { onPower() }
        b.btnDetect.setOnClickListener { detect() }
    }

    private fun detect() {
        b.btnDetect.isEnabled = false
        b.detectResult.text = getString(R.string.scanning)
        val exclude = setOf(cfg.listenSocks, cfg.listenHttp)
        Thread {
            val found = Detector.scan(exclude)
            runOnUiThread {
                b.btnDetect.isEnabled = !RelayService.running
                if (found.isEmpty()) {
                    b.detectResult.text = getString(R.string.found_none)
                    return@runOnUiThread
                }
                Detector.pick(found.filter { it.socks })?.let { b.targetSocks.setText(it.port.toString()) }
                Detector.pick(found.filter { it.http })?.let { b.targetHttp.setText(it.port.toString()) }
                val desc = found.joinToString(", ") {
                    "${it.port} (" + listOfNotNull(if (it.socks) "SOCKS5" else null, if (it.http) "HTTP" else null).joinToString("+") + ")"
                }
                b.detectResult.text = getString(R.string.found_fmt, desc)
            }
        }.start()
    }

    override fun onStart() {
        super.onStart()
        ContextCompat.registerReceiver(
            this, receiver, IntentFilter(RelayService.ACTION_STATE), ContextCompat.RECEIVER_NOT_EXPORTED
        )
        render()
    }

    override fun onStop() {
        unregisterReceiver(receiver)
        super.onStop()
    }

    private fun port(s: CharSequence?): Int? = s?.toString()?.trim()?.toIntOrNull()?.takeIf { it in 1024..65535 }

    private fun onPower() {
        if (RelayService.running) {
            startService(Intent(this, RelayService::class.java).setAction(RelayService.ACTION_STOP))
            return
        }
        val ls = port(b.listenSocks.text); val ts = port(b.targetSocks.text)
        val lh = port(b.listenHttp.text); val th = port(b.targetHttp.text)
        if (ls == null || ts == null || lh == null || th == null || ls == lh) {
            Toast.makeText(this, R.string.bad_port, Toast.LENGTH_LONG).show(); return
        }
        cfg.listenSocks = ls; cfg.targetSocks = ts; cfg.listenHttp = lh; cfg.targetHttp = th
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS) else launchService()
    }

    private fun launchService() {
        ContextCompat.startForegroundService(
            this, Intent(this, RelayService::class.java).setAction(RelayService.ACTION_START)
        )
    }

    private fun render() {
        val on = RelayService.running
        b.btnPower.text = getString(if (on) R.string.stop else R.string.start)
        b.btnPower.setBackgroundResource(if (on) R.drawable.bg_power_on else R.drawable.bg_power_off)
        b.btnPower.setTextColor(
            if (on) Color.WHITE
            else MaterialColors.getColor(b.btnPower, com.google.android.material.R.attr.colorOnSurface)
        )
        b.status.text = if (on) getString(R.string.running)
        else RelayService.error?.let { "⚠ $it" } ?: getString(R.string.stopped)
        b.listenSocks.isEnabled = !on; b.targetSocks.isEnabled = !on
        b.listenHttp.isEnabled = !on; b.targetHttp.isEnabled = !on
        b.btnDetect.isEnabled = !on
        b.info.text = if (on) infoText() else getString(R.string.hint)
    }

    private fun infoText(): String {
        val prefixes = listOf("wlan", "ap", "swlan", "rndis", "eth", "bt-pan", "p2p")
        val ips = try {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback && prefixes.any { p -> it.name.startsWith(p) } }
                .flatMap { ni ->
                    ni.inetAddresses.toList().filterIsInstance<Inet4Address>()
                        .mapNotNull { a -> a.hostAddress?.let { "${ni.name}: $it" } }
                }
        } catch (_: Exception) { emptyList() }
        return getString(R.string.use_ip) + "\n" +
            (if (ips.isEmpty()) "?" else ips.joinToString("\n")) + "\n\n" +
            "HTTP  → ${cfg.listenHttp}\nSOCKS5 → ${cfg.listenSocks}"
    }
}
