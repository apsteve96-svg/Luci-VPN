package com.lucivpn.app

import android.app.Application
import com.lucivpn.app.vpn.LuciVpnController

class LuciVpnApplication : Application() {
    val vpnController: LuciVpnController by lazy {
        LuciVpnController(applicationContext)
    }
}
