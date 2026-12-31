package com.app.clone

import android.app.PendingIntent
import android.app.admin.DevicePolicyManager
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.os.Process
import androidx.compose.runtime.saveable.rememberSaveable
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import java.io.File
import java.io.FileInputStream

private val Blue = Color(0xFF3B82F6)
private val Ink = Color(0xFF0F1B33)
private val Sub = Color(0xFF5B6B88)
private val Line = Color(0xFFD3E1F8)
private val Bg = Color(0xFFF4F8FF)
private val Red = Color(0xFFEF4444)

class MainActivity : ComponentActivity() {
    private val dpm by lazy { getSystemService(DevicePolicyManager::class.java) }
    private var work = false
    private var tick by mutableIntStateOf(0)
    private var errors by mutableStateOf(emptyList<String>())
    private var pending by mutableStateOf<ApplicationInfo?>(null)
    private var askRemove by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        work = dpm.isProfileOwnerApp(packageName)
        if (work) errors = AdminReceiver.setup(this)
        if (savedInstanceState == null) handle(intent)
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Blue, background = Bg, surface = Color.White,
                    onBackground = Ink, onSurface = Ink, onSurfaceVariant = Sub, outline = Line
                )
            ) { Screen() }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onResume() {
        super.onResume()
        tick++
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun Screen() {
        // Keyboard ditutup (mis. tombol Kembali): lepas fokus agar kursor berhenti berkedip.
        val focus = LocalFocusManager.current
        val keyboardOpen = WindowInsets.isImeVisible
        LaunchedEffect(keyboardOpen) { if (!keyboardOpen) focus.clearFocus() }
        val connected = remember(tick) {
            !work && packageManager.queryIntentActivities(
                Intent(AdminReceiver.MANAGE), PackageManager.MATCH_DEFAULT_ONLY
            ).isNotEmpty()
        }
        val hasProfile = remember(tick) {
            val la = getSystemService(LauncherApps::class.java)
            !work && runCatching {
                la.profiles.any { it != Process.myUserHandle() && la.isPackageEnabled(packageName, it) }
            }.getOrDefault(false)
        }
        val ready = work || connected || hasProfile
        val apps = remember(tick) {
            packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                .filter { it.activityInfo.packageName != packageName }
                .distinctBy { it.activityInfo.packageName }
                .map { it to it.loadLabel(packageManager).toString() }
                .sortedBy { it.second.lowercase() }
        }
        var query by rememberSaveable { mutableStateOf("") }
        val shown = apps.filter { it.second.contains(query.trim(), ignoreCase = true) }
        Scaffold(containerColor = Bg) { pad ->
            Column(
                Modifier.fillMaxSize().padding(pad).imePadding().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("App Clone", style = MaterialTheme.typography.headlineMedium, color = Ink)
                errors.forEach { Text(it, color = Red) }
                when {
                    work -> {
                        Action("Perbaiki profil kerja") { repair() }
                        Action("Hapus profil kerja", Red) { askRemove = true }
                    }
                    connected -> {
                        Action("Kelola profil kerja") { send(Intent(AdminReceiver.MANAGE)) }
                    }
                    !hasProfile -> Action("Buat profil kerja") { provision() }
                }
                if (ready) {
                    OutlinedTextField(
                        query, { query = it }, Modifier.fillMaxWidth(),
                        placeholder = { Text("Cari nama aplikasi") }, singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        trailingIcon = if (query.isEmpty()) null else {
                            { TextButton({ query = "" }) { Text("✕") } }
                        }
                    )
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(shown, key = { it.first.activityInfo.packageName }) { (app, name) ->
                            AppRow(app, name) {
                                val info = app.activityInfo
                                when {
                                    work -> packageManager.getLaunchIntentForPackage(info.packageName)?.let { send(it) }
                                    connected -> pending = info.applicationInfo
                                    else -> toast("Buka App Clone bertanda koper sekali, lalu coba lagi")
                                }
                            }
                        }
                    }
                    if (shown.isEmpty()) Text("Aplikasi tidak ditemukan", color = Sub)
                }
            }
        }
        pending?.let { a ->
            Confirm(a.loadLabel(packageManager).toString(), "Pasang salinan aplikasi ini di profil kerja.",
                "Install ke profil kerja", { pending = null }) { requestClone(a) }
        }
        if (askRemove) Confirm(
            "Hapus profil kerja?", "Semua aplikasi kloningan beserta datanya akan terhapus permanen.",
            "Hapus", { askRemove = false }
        ) { dpm.wipeData(0) }
    }

    @Composable
    private fun Action(text: String, color: Color = Blue, onClick: () -> Unit) {
        Button(
            onClick, Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = color)
        ) { Text(text) }
    }

    @Composable
    private fun AppRow(app: ResolveInfo, name: String, onClick: () -> Unit) {
        val icon = remember(app) {
            val b = Bitmap.createBitmap(120, 120, Bitmap.Config.ARGB_8888)
            app.loadIcon(packageManager).apply { setBounds(0, 0, 120, 120) }.draw(Canvas(b))
            b.asImageBitmap()
        }
        OutlinedCard(
            onClick, Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.outlinedCardColors(containerColor = Color.White),
            border = BorderStroke(1.dp, Line)
        ) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(icon, null, Modifier.size(40.dp))
                Spacer(Modifier.width(14.dp))
                Text(name, color = Ink)
            }
        }
    }

    @Composable
    private fun Confirm(title: String, body: String, ok: String, close: () -> Unit, run: () -> Unit) {
        AlertDialog(
            onDismissRequest = close,
            title = { Text(title) },
            text = { Text(body) },
            confirmButton = { TextButton({ close(); run() }) { Text(ok) } },
            dismissButton = { TextButton(close) { Text("Batal") } }
        )
    }

    private fun provision() {
        if (!dpm.isProvisioningAllowed(DevicePolicyManager.ACTION_PROVISION_MANAGED_PROFILE)) {
            toast("Tidak bisa membuat profil kerja. Jika sudah ada profil kerja lain, hapus dulu lewat Pengaturan")
            return
        }
        send(
            Intent(DevicePolicyManager.ACTION_PROVISION_MANAGED_PROFILE).putExtra(
                DevicePolicyManager.EXTRA_PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME, AdminReceiver.admin(this)
            )
        )
    }

    private fun send(i: Intent) {
        try { startActivityForResult(i, 1) } catch (e: Exception) { toast("Gagal: ${e.message}") }
    }

    /** Sisi pribadi: kirim lokasi APK ke profil kerja. */
    private fun requestClone(a: ApplicationInfo) {
        val paths = arrayListOf(a.sourceDir)
        a.splitSourceDirs?.let { paths.addAll(it) }
        send(
            Intent(AdminReceiver.CLONE)
                .putExtra("pkg", a.packageName)
                .putStringArrayListExtra("paths", paths)
        )
    }

    private fun handle(i: Intent) {
        if (!work) return
        if (i.action == AdminReceiver.CLONE) {
            val pkg = i.getStringExtra("pkg") ?: return
            val paths = i.getStringArrayListExtra("paths") ?: return
            installHere(pkg, paths)
        }
        intent = Intent()
    }

    private fun isInstalledHere(pkg: String) = runCatching {
        packageManager.getApplicationInfo(pkg, PackageManager.MATCH_UNINSTALLED_PACKAGES).flags and
            ApplicationInfo.FLAG_INSTALLED != 0
    }.getOrDefault(false)

    /** Bertingkat seperti NexClone: salin paket yang ada, aktifkan app sistem, lalu pasang dari APK. */
    private fun installHere(pkg: String, paths: List<String>) {
        val a = AdminReceiver.admin(this)
        if (!isInstalledHere(pkg)) runCatching { dpm.installExistingPackage(a, pkg) }
        if (!isInstalledHere(pkg)) runCatching { dpm.enableSystemApp(a, pkg) }
        if (isInstalledHere(pkg)) {
            runCatching { dpm.setApplicationHidden(a, pkg, false) }
            toast("Aplikasi terpasang di profil kerja")
            finish()
        } else {
            toast("Menyiapkan…")
            Thread { install(paths) }.start()
        }
    }

    private fun install(paths: List<String>) {
        val installer = packageManager.packageInstaller
        var id = -1
        try {
            id = installer.createSession(PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL))
            installer.openSession(id).use { session ->
                paths.forEachIndexed { n, path ->
                    val f = File(path).canonicalFile
                    require(f.path.startsWith("/data/app/")) { "Lokasi APK tidak valid" }
                    FileInputStream(f).use { input ->
                        session.openWrite("$n.apk", 0, f.length()).use { out ->
                            input.copyTo(out)
                            session.fsync(out)
                        }
                    }
                }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                        (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                session.commit(
                    PendingIntent.getBroadcast(this, id, Intent(this, InstallReceiver::class.java), flags).intentSender
                )
            }
        } catch (e: Exception) {
            if (id != -1) try { installer.abandonSession(id) } catch (ignored: Exception) { }
            runOnUiThread { toast("Gagal: ${e.message}") }
        }
    }

    private fun repair() {
        errors = AdminReceiver.setup(this)
        toast(if (errors.isEmpty()) "Profil kerja sudah diperbaiki" else "Sebagian langkah gagal")
        tick++
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}
