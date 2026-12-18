<div align="center">

<img src="docs/images/logo.svg" width="88" alt="MeshNet">

# MeshNet for Android

**MeshNet 的 Android 客户端：手机随时连回家里的 NAS、公司的电脑**

能直连就直连，连不上自动中继；基于 WireGuard 全程加密，服务端可以自己部署。

[![Release](https://img.shields.io/github/v/release/5ibug/meshnet-android?label=%E7%89%88%E6%9C%AC&color=2859ed)](https://github.com/5ibug/meshnet-android/releases/latest) [![Build](https://github.com/5ibug/meshnet-android/actions/workflows/build.yml/badge.svg)](https://github.com/5ibug/meshnet-android/actions/workflows/build.yml) [![License](https://img.shields.io/github/license/5ibug/meshnet-android?label=%E8%AE%B8%E5%8F%AF%E8%AF%81)](LICENSE) [![Android](https://img.shields.io/badge/Android-8.0%2B-3ddc84)](#安装)

[官网](https://mesh.5ibug.net) · [下载](https://github.com/5ibug/meshnet-android/releases/latest) · [主仓库](https://github.com/5ibug/meshnet) · [问题反馈](https://github.com/5ibug/meshnet/issues)

</div>

## 截图

<table>
  <tr>
    <td width="33%"><img src="docs/images/home.png" alt="已连接"></td>
    <td width="33%"><img src="docs/images/peer.png" alt="设备详情"></td>
    <td width="33%"><img src="docs/images/latency.png" alt="延迟检测"></td>
  </tr>
  <tr>
    <td align="center">已连接：本机地址和其他设备的连接方式</td>
    <td align="center">设备详情：直连地址、流量、测延迟</td>
    <td align="center">延迟检测：本机到各设备，以及其他设备之间</td>
  </tr>
  <tr>
    <td><img src="docs/images/messages.png" alt="消息中心"></td>
    <td><img src="docs/images/login.png" alt="登录"></td>
    <td><img src="docs/images/home-dark.png" alt="深色模式"></td>
  </tr>
  <tr>
    <td align="center">消息中心</td>
    <td align="center">登录：浏览器授权，可以用自建服务器</td>
    <td align="center">跟随系统的深色模式</td>
  </tr>
</table>

<sub>截图使用演示数据。</sub>

## 功能

| 特性 | 说明 |
|---|---|
| **一键连接** | 系统 VPN，打开开关即可访问同账号下的电脑、NAS、其他手机；支持"始终开启的 VPN" |
| **能直连就直连** | 同一局域网直接走内网，不在一起时 UDP 打洞，失败自动经中继，连接不断 |
| **MagicDNS** | 用 `nas.mesh`、`office-pc.mesh`（也可以只写 `nas`）访问其他设备，其他域名照常解析 |
| **子网路由** | 其他设备转发的局域网（如家里的 192.168.1.0/24）自动加入路由 |
| **换网自动恢复** | Wi-Fi 和移动网络切换、地址变化后立即重新连接；账号换了虚拟网段也会自动换用新地址 |
| **延迟检测** | 实时测量到任意设备的延迟、丢包和连接方式，也能看到其他设备之间的连接情况 |
| **消息中心** | 服务器公告集中显示，重要公告每台设备只弹出一次 |
| **浏览器授权登录** | 不在应用里输入密码；可以填自己部署的服务器地址 |
| **问题反馈** | 应用内一键打开问题反馈页 |

## 安装

- 从 [官网](https://mesh.5ibug.net) 或 [Releases](https://github.com/5ibug/meshnet-android/releases/latest) 下载 `MeshNet-<版本>.apk`。
  一个安装包同时支持 arm64 手机和 x86_64 模拟器。
- 需要 Android 8.0 及以上，首次安装时允许浏览器安装应用。
- 打开后点"登录"，在浏览器里确认；第一次连接时同意创建 VPN。
- 想在锁屏后保持连接，在应用的"账号"页允许后台运行；需要时可以在系统设置里开启"始终开启的 VPN"。

新版本直接覆盖安装即可，登录状态保留。

## 从源码编译

需要 Go、gomobile、Android SDK / NDK 和 JDK 17。Go 核心来自主仓库，要 clone 在本仓库的同级目录：

```
meshnet/            ← https://github.com/5ibug/meshnet，检出 MESHNET_COMMIT 里的提交
meshnet-android/    ← 本仓库
```

```powershell
.\scripts\build-core.ps1     # 编译 Go 核心 → app/libs/mesh.aar
.\gradlew.bat assembleDebug  # 输出 app/build/outputs/apk/debug/app-debug.apk
```

工具版本、核心接口、CI 与签名见 [开发说明](docs/development.md)。

## 与主仓库的关系

- [5ibug/meshnet](https://github.com/5ibug/meshnet)：Go 核心、服务端、桌面客户端、网页面板，以及 iOS / Android 共用的手机核心（`mobile/`）。
- 本仓库只有 Android 应用（Kotlin + Jetpack Compose）：系统 VPN、网络切换、界面。连接、打洞、中继、DNS 都由 Go 核心完成。
- 本仓库对应的主仓库提交写在 [`MESHNET_COMMIT`](MESHNET_COMMIT)，版本号跟主仓库一致。
- 问题请统一提到 [主仓库的 Issues](https://github.com/5ibug/meshnet/issues)。

## 许可证

[GPL-3.0](LICENSE)，与主仓库一致。
