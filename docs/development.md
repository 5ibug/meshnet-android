# 开发说明

面向想从源码构建或修改 MeshNet Android 的开发者。使用说明见 [README](../README.md)。

## 目录结构

| 路径 | 内容 |
|---|---|
| `../meshnet/mobile`（Go 仓库） | Go 核心门面，iOS 和 Android 共用（gomobile bind → `app/libs/mesh.aar`，Java 包 `net.ibug.meshnet.core.mesh`） |
| `scripts/build-core.ps1` | 构建 `mesh.aar`（Windows PowerShell / pwsh） |
| `MESHNET_COMMIT` | 本仓库对应的 Go 仓库提交，CI 按它检出 |
| `.github/workflows/build.yml` | CI：构建 APK，自动打 tag、发 Release |
| `app/` | Android 应用（Kotlin + Jetpack Compose）：`core/` 引擎封装、`vpn/` VpnService、`ui/` 界面 |

## 构建 Go 核心

手机核心在 Go 仓库的 `mobile/`（iOS 和 Android 共用，本仓库不再有 `go/`），构建脚本在那里执行 `gomobile bind ./mobile`，所以要放在同一个上级目录下：

```
D:\meshnet\meshnet            ← git clone git@github.com:5ibug/meshnet.git，检出 MESHNET_COMMIT 里的提交
D:\meshnet\MeshNet-Android    ← 本仓库
```

需要 Go（≥ `../meshnet/go.mod` 里的版本）、Android SDK、NDK、JDK（默认用 Android Studio 自带的），以及与 `../meshnet/go.mod` 中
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

## 门面接口（`meshnet:mobile/`，Android 用 `host_other.go`）

接口定义在 Go 仓库的 `mobile/`（iOS 和 Android 共用），这里只列 Android 用到的部分。

Kotlin 侧实现 `Host`：

| 方法 | 作用 |
|---|---|
| `openTUN(cfgJSON): Int` | 按配置 `VpnService.Builder().establish()`，返回 `detachFd()`（所有权交给 Go） |
| `updateRoutes(cfgJSON): Int` | 子网路由变化：用新配置重新 `establish()`，返回新 fd（旧 fd 由 Go 关闭） |
| `protectFD(fd): Boolean` | `VpnService.protect(fd)`（核心对 MagicDNS 转发上游 DNS 的套接字调用） |
| `onStatus(json)` | 虚拟网卡建立时推送一次状态 |
| `log(msg)` | 日志 |

`Engine`（整个应用一个）：`login(server)` 返回 `{"url","code"}`；`start()` / `stop()` 由 VpnService 调用；
`status()` 返回状态 JSON（`state`：`needs_login` / `logging_in` / `stopped` / `starting` / `running`）；
`logout()`、`trimMemory()`；
`setNetwork(infoJSON)`：底层物理网络的地址和 DNS（`{"addrs":["192.168.1.5/24"],"dns":["192.168.1.1"]}`），网络出现或变化时调用，Go 缓存后供核心使用
（Android 11 起读不到网卡地址）；`networkChanged()`：底层网络切换时调用，核心立即重建连接。

DNS：VPN 把 `10.88.255.254`（MagicDNS）设为 DNS 服务器、搜索域 `mesh`；`.mesh` 在本机应答，其他域名转发给 `setNetwork` 提供的上游。
中文设备名的域名是 IDNA 编码（如 `xn--2vu077a.mesh`）。

## 构建应用

先构建 Go 核心（见上），然后：

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
.\gradlew.bat assembleDebug    # 输出 app\build\outputs\apk\debug\app-debug.apk
```


## CI 和发布

`.github/workflows/build.yml` 在每次推送和 PR 时构建 APK，产物挂在 Actions 的这次运行上：

- versionCode = 提交数（`git rev-list --count HEAD`），versionName 取 `app/build.gradle.kts`。
- 推送到 `main` 且 `v<versionName>` 还没发布过时，自动打 tag 并发 GitHub Release（附 APK）。
  发新版本：改 `versionName`，推到 `main`。
- 正式签名来自仓库 secrets，没有配置时只出 debug 密钥签名的包，不打 tag、不发 Release：

| Secret | 内容 |
|---|---|
| `MESHNET_KEYSTORE_BASE64` | keystore 文件的 base64 |
| `MESHNET_KEYSTORE_PASSWORD` | keystore 密码 |
| `MESHNET_KEY_ALIAS` | 密钥别名 |
| `MESHNET_KEY_PASSWORD` | 密钥密码 |

本地打正式包同样用环境变量 `MESHNET_KEYSTORE`（keystore 路径）加上面三个密码变量。keystore 丢了就无法给已安装的用户升级，务必另外备份。

## README 截图

截图用 debug 包的演示模式拍：界面显示固定的演示账号和设备（`app/src/debug/.../DemoFactory.kt`，网段 10.66.0.0/16），
不连服务器、不出现真实账号和 IP；release 包里没有演示数据。

```powershell
adb shell am start -n net.ibug.meshnet/.MainActivity --es demo home    # 已连接的主页（login：登录页）
adb shell cmd uimode night yes                                          # 深色模式
```

图片放在 `docs/images/`。

## 约定

- 依赖的 Go 提交变了，就同步更新 `MESHNET_COMMIT`，否则 CI 构建的还是旧核心。
- 不提交 keystore、密码、`state.json`。
