package com.hotspotrelay.app

import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Finds local proxy ports (SOCKS5 / HTTP) opened by V2Box, Hiddify, etc. on 127.0.0.1. */
object Detector {

    data class Found(val port: Int, val socks: Boolean, val http: Boolean)

    // Common proxy ports, used to choose the best one when several are found.
    private val preferred = listOf(
        10808, 10809, 12334, 12335, 7890, 7891, 7897, 1080, 1087, 2080, 2081, 10810, 10811, 20170, 20171
    )

    fun scan(exclude: Set<Int>): List<Found> {
        val open = ConcurrentLinkedQueue<Int>()
        val pool = Executors.newFixedThreadPool(256)
        for (p in 1024..65535) {
            if (p in exclude) continue
            pool.execute {
                try {
                    Socket().use { it.connect(InetSocketAddress("127.0.0.1", p), 250); open.add(p) }
                } catch (_: Exception) {
                }
            }
        }
        pool.shutdown()
        pool.awaitTermination(40, TimeUnit.SECONDS)
        return open.sorted().mapNotNull { p ->
            val s = isSocks(p); val h = isHttp(p)
            if (s || h) Found(p, s, h) else null
        }
    }

    fun pick(list: List<Found>): Found? =
        list.minByOrNull { f -> preferred.indexOf(f.port).let { if (it < 0) 1000 + f.port else it } }

    private fun isSocks(port: Int): Boolean = try {
        Socket().use { s ->
            s.connect(InetSocketAddress("127.0.0.1", port), 300)
            s.soTimeout = 800
            s.getOutputStream().apply { write(byteArrayOf(5, 1, 0)); flush() }
            val r = ByteArray(2)
            s.getInputStream().read(r) == 2 && r[0].toInt() == 5
        }
    } catch (_: Exception) { false }

    private fun isHttp(port: Int): Boolean = try {
        Socket().use { s ->
            s.connect(InetSocketAddress("127.0.0.1", port), 300)
            s.soTimeout = 1500
            s.getOutputStream().apply {
                write("CONNECT 127.0.0.1:1 HTTP/1.1\r\nHost: 127.0.0.1:1\r\n\r\n".toByteArray()); flush()
            }
            val buf = ByteArray(8)
            val n = s.getInputStream().read(buf)
            n >= 6 && String(buf, 0, n).startsWith("HTTP/1")
        }
    } catch (_: Exception) { false }
}
