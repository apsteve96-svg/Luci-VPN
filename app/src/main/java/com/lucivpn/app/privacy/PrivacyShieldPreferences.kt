package com.lucivpn.app.privacy

import android.content.Context

object PrivacyShieldPreferences {
 const val FILE = "luci_privacy"
 const val KEY_TRACKER_DNS = "tracker_dns_filtering"
 fun trackerDnsEnabled(context: Context): Boolean = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean(KEY_TRACKER_DNS, false)
}
