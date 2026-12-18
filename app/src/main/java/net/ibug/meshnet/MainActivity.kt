package net.ibug.meshnet

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.os.PowerManager
import android.provider.Settings
import androidx.core.net.toUri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import net.ibug.meshnet.core.DemoFactory
import net.ibug.meshnet.core.DemoMode
import net.ibug.meshnet.core.MeshCore
import net.ibug.meshnet.ui.MainViewModel
import net.ibug.meshnet.ui.MainViewModel.UiEvent
import net.ibug.meshnet.ui.MeshNetApp
import net.ibug.meshnet.vpn.MeshVpnService

class MainActivity : ComponentActivity() {

    private val vm: MainViewModel by viewModels()

    private val vpnPermission = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == RESULT_OK) startVpn() else vm.connectFailed(getString(R.string.vpn_permission_denied))
    }

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        // README 截图用的演示模式（只有 debug 包有数据）：--es demo home / login
        if (BuildConfig.DEBUG) DemoMode.data = DemoFactory.create(intent.getStringExtra("demo"))
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { MeshNetApp(vm) }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                vm.events.collect(::handle)
            }
        }
    }

    private fun handle(e: UiEvent) {
        when (e) {
            is UiEvent.OpenAuth -> openUrl(e.prompt.url)
            is UiEvent.OpenUrl -> openUrl(e.url)
            UiEvent.RequestVpnPermission -> {
                val intent = VpnService.prepare(this)
                if (intent == null) startVpn() else vpnPermission.launch(intent)
            }
            UiEvent.StartVpn -> startVpn()
            UiEvent.StopVpn -> MeshVpnService.stop(this)
            is UiEvent.Message -> Toast.makeText(this, e.text, Toast.LENGTH_LONG).show()
            UiEvent.RequestBatteryUnrestricted -> requestBatteryUnrestricted()
            UiEvent.OpenVpnSettings -> openSettings(Intent(Settings.ACTION_VPN_SETTINGS))
        }
    }

    override fun onResume() {
        super.onResume()
        // 用户可能刚在系统设置里改过
        vm.setBatteryUnrestricted(
            DemoMode.data != null || getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        )
    }

    // VPN 需要在锁屏后保持连接，属于允许直接请求豁免的用途（应用通过官网分发）
    @SuppressLint("BatteryLife")
    private fun requestBatteryUnrestricted() {
        val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, "package:$packageName".toUri())
        if (!openSettings(direct, quiet = true)) {
            openSettings(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }

    private fun openSettings(intent: Intent, quiet: Boolean = false): Boolean = try {
        startActivity(intent)
        true
    } catch (ex: Exception) {
        if (!quiet) Toast.makeText(this, getString(R.string.settings_unavailable), Toast.LENGTH_LONG).show()
        false
    }

    private fun startVpn() {
        try {
            MeshVpnService.start(this)
            // VPN 授权之后再请求通知权限，避免两个系统对话框同时弹出
            askNotificationPermission()
        } catch (ex: Exception) {
            MeshCore.log("启动 VPN 服务失败: ${ex.message}")
            vm.connectFailed(ex.message ?: getString(R.string.connect_failed))
        }
    }

    private fun openUrl(url: String) {
        try {
            CustomTabsIntent.Builder().build().launchUrl(this, url.toUri())
        } catch (ex: Exception) {
            Toast.makeText(this, url, Toast.LENGTH_LONG).show()
        }
    }

    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
