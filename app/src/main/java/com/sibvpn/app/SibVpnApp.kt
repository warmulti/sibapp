package com.sibvpn.app

import android.app.Application
import com.sibvpn.app.vpn.VpnStateStore

class SibVpnApp : Application() {
    override fun onCreate() {
        super.onCreate()
        VpnStateStore.log("APP", "SibVPN Multi-Protocol VPN آماده است")
    }
}
