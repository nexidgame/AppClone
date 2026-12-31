package com.app.clone

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.widget.Toast

class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)?.let {
                context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            return
        }
        val msg = if (status == PackageInstaller.STATUS_SUCCESS) "Aplikasi berhasil diinstal"
        else "Gagal: " + intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
    }
}
