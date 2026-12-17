# 构建 Go 核心门面：../meshnet/mobile → app/libs/mesh.aar（Java 包 net.ibug.meshnet.core.mesh）
#
# 用法：.\scripts\build-core.ps1            （真机 arm64 + 模拟器 x86_64）
#       .\scripts\build-core.ps1 -DeviceOnly （只构建 arm64，快一些）
#
# 需要：Go、gomobile/gobind（go install golang.org/x/mobile/cmd/gomobile@<../meshnet/go.mod 里 golang.org/x/mobile 的版本>，再 gomobile init）、
#       Android SDK 和 NDK、JDK（默认用 Android Studio 自带的 jbr）。
# 手机核心在 Go 仓库的 mobile/（iOS 和 Android 共用），Go 仓库要 clone 在本仓库的上级目录：../meshnet，对应提交写在 MESHNET_COMMIT。
# Windows 用 PowerShell 5+ 或 pwsh，macOS / Linux 用 pwsh。
param([switch]$DeviceOnly)
$ErrorActionPreference = 'Stop'

$root = Split-Path -Parent $PSScriptRoot
$sep = [IO.Path]::PathSeparator

if (-not $env:ANDROID_HOME) { $env:ANDROID_HOME = $env:ANDROID_SDK_ROOT }
if (-not $env:ANDROID_HOME -and $env:LOCALAPPDATA) { $env:ANDROID_HOME = Join-Path $env:LOCALAPPDATA 'Android/Sdk' }
if (-not (Test-Path $env:ANDROID_HOME)) { throw "找不到 Android SDK：$env:ANDROID_HOME（可以设置 ANDROID_HOME）" }

if (-not $env:ANDROID_NDK_HOME) {
    $ndk = Get-ChildItem (Join-Path $env:ANDROID_HOME 'ndk') -Directory -ErrorAction SilentlyContinue |
        Sort-Object { [version]$_.Name } | Select-Object -Last 1
    if (-not $ndk) { throw '找不到 NDK：在 Android Studio 的 SDK Manager → SDK Tools 里安装 NDK (Side by side)' }
    $env:ANDROID_NDK_HOME = $ndk.FullName
}

# gomobile 要调用 javac
if (-not (Get-Command javac -ErrorAction SilentlyContinue)) {
    if (-not $env:JAVA_HOME) {
        $jbr = Join-Path "$env:ProgramFiles" 'Android/Android Studio/jbr'
        if (-not (Test-Path $jbr)) { throw '找不到 javac：安装 JDK 或设置 JAVA_HOME' }
        $env:JAVA_HOME = $jbr
    }
    $env:PATH = (Join-Path $env:JAVA_HOME 'bin') + $sep + $env:PATH
}

$gobin = Join-Path (go env GOPATH) 'bin'
$env:PATH = $env:PATH + $sep + $gobin
if (-not (Get-Command gomobile -ErrorAction SilentlyContinue)) {
    throw '找不到 gomobile：go install golang.org/x/mobile/cmd/gomobile@<版本> 和 gobind，然后 gomobile init'
}

$meshnet = Join-Path (Split-Path -Parent $root) 'meshnet'
if (-not (Test-Path (Join-Path $meshnet 'go.mod'))) {
    throw "找不到 Go 仓库：请把 https://github.com/5ibug/meshnet clone 到 $meshnet（版本见 MESHNET_COMMIT）"
}

$targets = if ($DeviceOnly) { 'android/arm64' } else { 'android/arm64,android/amd64' }
$libs = Join-Path (Join-Path $root 'app') 'libs'
New-Item -ItemType Directory -Force $libs | Out-Null
$out = Join-Path $libs 'mesh.aar'

Write-Host "NDK: $env:ANDROID_NDK_HOME"
Write-Host "构建 $targets → $out"
Push-Location $meshnet
try {
    gomobile bind -target="$targets" -androidapi 26 -javapkg net.ibug.meshnet.core -trimpath -ldflags '-s -w "-extldflags=-Wl,-z,max-page-size=16384"' -o $out ./mobile
    if ($LASTEXITCODE -ne 0) { throw "gomobile bind 失败（退出码 $LASTEXITCODE）" }
} finally {
    Pop-Location
}
$size = [math]::Round((Get-Item $out).Length / 1MB, 1)
Write-Host "完成：$out（$size MB）"
