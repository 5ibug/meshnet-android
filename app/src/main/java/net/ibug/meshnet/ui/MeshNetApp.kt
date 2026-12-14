package net.ibug.meshnet.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** 临时界面（只用于验证功能），正式界面由 Codex 设计后替换 */
@Composable
fun MeshNetApp(vm: MainViewModel) {
    val s by vm.status.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    MaterialTheme {
        Scaffold { pad ->
            Column(Modifier.fillMaxSize().padding(pad).padding(16.dp)) {
                Text("状态：${s.state} ${s.error}")
                Text("账号：${s.user}  本机：${s.self?.ip ?: ""}")
                if (s.state == "logging_in") Text("授权码：${s.authCode}")
                when (s.state) {
                    "needs_login", "logging_in" -> Button(onClick = { vm.login() }, enabled = busy == null) { Text("登录") }
                    "stopped" -> Button(onClick = vm::connect, enabled = busy == null) { Text("连接") }
                    else -> Button(onClick = vm::disconnect, enabled = busy == null) { Text("断开") }
                }
                if (s.loggedIn) Button(onClick = { vm.logout() }, enabled = busy == null) { Text("注销") }
                LazyColumn {
                    items(s.peers) { p ->
                        Text("${p.name}  ${p.ip}  ${p.connection.label}  ${p.latencyMs?.let { "%.0f ms".format(it) } ?: ""}")
                    }
                }
            }
        }
    }
}
