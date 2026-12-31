package com.app.clone

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.UserManager

class AdminReceiver : DeviceAdminReceiver() {
    override fun onProfileProvisioningComplete(context: Context, intent: Intent) {
        setup(context)
    }

    companion object {
        const val CLONE = "com.app.clone.CLONE"
        const val MANAGE = "com.app.clone.MANAGE"

        fun admin(c: Context) = ComponentName(c, AdminReceiver::class.java)

        /** Dipanggil di profil kerja. Tiap langkah berdiri sendiri; mengembalikan daftar yang gagal. */
        fun setup(c: Context): List<String> {
            val d = c.getSystemService(DevicePolicyManager::class.java)
            val a = admin(c)
            val errors = mutableListOf<String>()
            fun step(name: String, run: () -> Unit) {
                runCatching(run).onFailure { errors += "$name: ${it.message}" }
            }
            // Jembatan antarprofil didahulukan supaya tetap tersambung bila langkah lain ditolak ROM.
            step("Aktivitas kerja") {
                c.packageManager.setComponentEnabledSetting(
                    ComponentName(c, "com.app.clone.Work"),
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP
                )
            }
            step("Jembatan profil") {
                val f = IntentFilter(CLONE).apply {
                    addAction(MANAGE)
                    addCategory(Intent.CATEGORY_DEFAULT)
                }
                d.clearCrossProfileIntentFilters(a)
                d.addCrossProfileIntentFilter(a, f, DevicePolicyManager.FLAG_PARENT_CAN_ACCESS_MANAGED or
                        DevicePolicyManager.FLAG_MANAGED_CAN_ACCESS_PARENT)
            }
            step("Nama profil") { d.setProfileName(a, "App Clone") }
            step("Aktifkan profil") { d.setProfileEnabled(a) }
            step("Izin pasang") { d.clearUserRestriction(a, UserManager.DISALLOW_INSTALL_UNKNOWN_SOURCES) }
            // Layanan Google dasar (seperti NexClone); boleh gagal di perangkat tanpa GMS.
            for (p in listOf("com.google.android.gms", "com.google.android.gsf", "com.android.vending", "com.google.android.webview"))
                runCatching { d.enableSystemApp(a, p) }
            return errors
        }
    }
}
