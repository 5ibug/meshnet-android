# meshnet-android

MeshNet Android 客户端（包名 `net.ibug.meshnet`）。功能对齐 iOS 版：浏览器授权登录、连接 / 断开 VPN、设备列表、注销。

背景和设计见沟通仓库 `meshnet-ai`：`PROJECT.md`、`android/HANDOFF.md`。

## 目录

| 路径 | 内容 |
|---|---|
| `go/` | Go 核心门面（gomobile bind → `app/libs/mesh.aar`，Java 包 `net.ibug.meshnet.core.mesh`） |
| `scripts/build-core.ps1` | 构建 `mesh.aar` |
| `app/` | Android 应用（Kotlin + Jetpack Compose）：`core/` 引擎封装、`vpn/` VpnService、`ui/` 界面 |

## 构建 Go 核心

`go/go.mod` 用 `replace` 引用本机 clone 的 Go 仓库，所以要放在同一个上级目录下：

```
D:\meshnet\meshnet            ← git clone git@github.com:5ibug/meshnet.git
D:\meshnet\MeshNet-Android    ← 本仓库
```

需要 Go（≥ `go/go.mod` 里的版本）、Android SDK、NDK、JDK（默认用 Android Studio 自带的），以及与 `go/go.mod` 中
`golang.org/x/mobile` 同一版本的 gomobile：

```powershell
go install golang.org/x/mobile/cmd/gomobile@v0.0.0-20261210021432-8278c22f72ca
go install golang.org/x/mobile/cmd/gobind@v0.0.0-20261210021432-8278c22f72ca
gomobile init
```

然后：

```powershell
.\scripts\build-core.ps1             # arm64（真机）+ x86_64（模拟器）
.\scripts\build-core.ps1 -DeviceOnly # 只构建 arm64
```

`mesh.aar` 是构建产物，不提交。

## 门面接口（`go/mesh.go`）

Kotlin 侧实现 `Host`：

| 方法 | 作用 |
|---|---|
| `openTUN(cfgJSON): Int` | 按配置 `VpnService.Builder().establish()`，返回 `detachFd()`（所有权交给 Go） |
| `updateRoutes(cfgJSON): Int` | 子网路由变化：用新配置重新 `establish()`，返回新 fd（旧 fd 由 Go 关闭） |
| `protectFD(fd): Boolean` | `VpnService.protect(fd)`（核心暂未回调） |
| `onStatus(json)` | 虚拟网卡建立时推送一次状态 |
| `log(msg)` | 日志 |

`Engine`（整个应用一个）：`login(server)` 返回 `{"url","code"}`；`start()` / `stop()` 由 VpnService 调用；
`status()` 返回状态 JSON（`state`：`needs_login` / `logging_in` / `stopped` / `starting` / `running`）；
`logout()`、`networkChanged()`、`trimMemory()`。

## 规则

- 提交信息不加 Claude 署名。
- 不提交 keystore、密码、`state.json`。

## 构建应用

先构建 Go 核心（见上），然后：

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
.\gradlew.bat assembleDebug    # 输出 app\build\outputs\apk\debug\app-debug.apk
```

界面设计由 Codex 负责，功能和细节由 Claude 把控（见 `meshnet-ai:PROJECT.md` 的约定）。
