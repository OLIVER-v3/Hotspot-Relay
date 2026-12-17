package com.hotspotrelay.app

import android.content.Context

/** Listen ports are offset from V2Box ports so they never clash with V2Box's own 127.0.0.1 listeners. */
class Config(ctx: Context) {
    private val sp = ctx.getSharedPreferences("relay", Context.MODE_PRIVATE)
    var listenSocks: Int get() = sp.getInt("ls", 20808); set(v) = sp.edit().putInt("ls", v).apply()
    var targetSocks: Int get() = sp.getInt("ts", 10808); set(v) = sp.edit().putInt("ts", v).apply()
    var listenHttp: Int get() = sp.getInt("lh", 20809); set(v) = sp.edit().putInt("lh", v).apply()
    var targetHttp: Int get() = sp.getInt("th", 10809); set(v) = sp.edit().putInt("th", v).apply()
}
