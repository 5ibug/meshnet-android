// Package mesh 是 MeshNet Android 客户端的 Go 核心门面，供 gomobile bind 使用
// （Java 包 net.ibug.meshnet.core.mesh）。
//
// 由 meshnet-ios:go/ 的原型改写：模块路径取 github.com/5ibug/meshnet/mobile，
// 因而可以导入 github.com/5ibug/meshnet/internal/...（internal 按导入路径前缀判断）。
// 以后 iOS 和 Android 共用的门面会搬进 Go 仓库的 mobile/ 目录。
//
// 和 iOS 版的区别：
//   - 应用是单进程的，界面和 VpnService 共用同一个 Engine：登录、读状态都直接调用 Go。
//   - 登录用 Engine.Login，直接返回授权网址和授权码（不需要 ShowAuth 回调）。
//   - Android 改不了已建立的 VPN 接口，路由变化时 UpdateRoutes 返回新的 TUN fd，门面换用新 fd。
//   - 不需要限制内存（没有 iOS 扩展的 50MB 上限）。
//
// 只使用 gomobile 支持的类型；复杂数据一律传 JSON 字符串。
package mesh

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"net/netip"
	"runtime"
	"runtime/debug"
	"slices"
	"sync"
	"sync/atomic"
	"time"

	"golang.zx2c4.com/wireguard/tun"

	"github.com/5ibug/meshnet/internal/client"
	"github.com/5ibug/meshnet/internal/protocol"
)

// Host 由宿主实现（MeshVpnService）。在 Go 的线程上调用，可以阻塞。
type Host interface {
	// OpenTUN 按 cfgJSON 建立系统 VPN（VpnService.Builder.establish），
	// 返回 detachFd() 得到的文件描述符，所有权交给 Go。
	// cfgJSON: {"ip":"10.88.0.7","prefix":"10.88.0.0/16","mtu":1280,"dns":"10.88.255.254","dns_suffix":"mesh","routes":[...]}
	OpenTUN(cfgJSON string) (int32, error)
	// UpdateRoutes 在对端子网路由变化时调用（cfgJSON 与 OpenTUN 相同，routes 已更新）。
	// 宿主用新配置重新 establish，返回新的 fd（所有权交给 Go，旧 fd 由 Go 关闭）。
	UpdateRoutes(cfgJSON string) (int32, error)
	// ProtectFD 让套接字绕过 VPN（VpnService.protect）。
	// 目前核心还不会回调（见 meshnet-ai:android/HANDOFF.md 4.3），先保留接口。
	ProtectFD(fd int32) bool
	// OnStatus 推送 Status() 的 JSON（目前只在虚拟网卡建立时推送一次，界面应定时调用 Status）。
	OnStatus(statusJSON string)
	// Log 输出一行日志。
	Log(msg string)
}

// Config 是创建引擎的参数。
type Config struct {
	StatePath string // state.json 路径：context.filesDir/state.json
	Hostname  string // 设备名
	Version   string // 客户端版本（与主版本一致）
	MTU       int    // 0 表示默认 1280
	Verbose   bool
}

// Engine 包装 client.Backend。
type Engine struct {
	cfg  Config
	host Host
	b    *client.Backend
	tun  *tunHolder

	mu      sync.Mutex
	cancel  context.CancelFunc
	done    chan struct{}
	routes  []netip.Prefix
	lastCfg tunConfig

	netTimer     *time.Timer // 合并网络变化通知
	reconnecting atomic.Bool
}

type tunConfig struct {
	IP        string   `json:"ip"`
	Prefix    string   `json:"prefix"`
	MTU       int      `json:"mtu"`
	DNS       string   `json:"dns"`
	DNSSuffix string   `json:"dns_suffix"`
	Routes    []string `json:"routes"`
}

// NewEngine 创建引擎（不连接）。整个应用只创建一个。
func NewEngine(cfg *Config, host Host) (e *Engine, err error) {
	defer recoverErr(&err)
	if cfg == nil || cfg.StatePath == "" {
		return nil, errors.New("缺少 StatePath")
	}
	if host == nil {
		return nil, errors.New("缺少 Host")
	}
	e = &Engine{cfg: *cfg, host: host}
	e.tun = &tunHolder{logf: e.logf}
	o := client.Options{
		StatePath: cfg.StatePath,
		Hostname:  cfg.Hostname,
		Version:   cfg.Version,
		MTU:       cfg.MTU,
		Verbose:   cfg.Verbose,
		// 指定监听端口时不做端口映射（Android 读不到默认网关）
		ListenAddr: ":41700",
		MakeTUN:    e.makeTUN,
		OnNetMap:   e.onNetMap,
		Logf:       e.logf,
	}
	e.b = client.NewBackend(o)
	return e, nil
}

// Login 发起浏览器授权登录，返回 {"url":"…","code":"…"}：界面打开 url 并显示 code。
// 用户在网页上批准后 Go 自动保存 state.json，Status() 的 state 从 logging_in 变为已登录。
// server 为空时用已保存的服务器（没有则用默认服务器）。不需要先 Start。
func (e *Engine) Login(server string) (_ string, err error) {
	defer recoverErr(&err)
	ap, err := e.b.Login(server)
	if err != nil {
		return "", err
	}
	b, _ := json.Marshal(ap)
	return string(b), nil
}

// Start 在后台运行连接循环（断线自动重连），立即返回。由 VpnService 启动时调用。
func (e *Engine) Start() (err error) {
	defer recoverErr(&err)
	e.mu.Lock()
	defer e.mu.Unlock()
	if e.cancel != nil {
		return nil
	}
	// 连接开关由系统 VPN 决定：启动时清除"已断开"标记
	st, err := client.LoadState(e.cfg.StatePath)
	if err != nil {
		return err
	}
	if st.Token == "" {
		return errors.New("尚未登录")
	}
	if st.Disconnected {
		st.Disconnected = false
		if err := st.Save(e.cfg.StatePath); err != nil {
			return err
		}
	}
	ctx, cancel := context.WithCancel(context.Background())
	e.cancel, e.done = cancel, make(chan struct{})
	go func(done chan struct{}) {
		defer close(done)
		defer func() {
			if r := recover(); r != nil {
				e.logf("引擎异常退出: %v\n%s", r, debug.Stack())
			}
		}()
		if err := e.b.Run(ctx); err != nil {
			e.logf("引擎退出: %v", err)
		}
	}(e.done)
	return nil
}

// Stop 停止连接并等待退出（最多 10 秒），关闭虚拟网卡（系统 VPN 随之断开）。
func (e *Engine) Stop() {
	defer recoverLog(e)
	e.mu.Lock()
	cancel, done := e.cancel, e.done
	e.cancel, e.done = nil, nil
	if e.netTimer != nil {
		e.netTimer.Stop()
	}
	e.mu.Unlock()
	if cancel == nil {
		return
	}
	cancel()
	select {
	case <-done:
	case <-time.After(10 * time.Second):
		e.logf("等待引擎退出超时")
	}
	e.tun.close()
	e.mu.Lock()
	e.lastCfg = tunConfig{}
	e.mu.Unlock()
}

// Running 报告连接循环是否在运行（VPN 是否打开）。
func (e *Engine) Running() bool {
	e.mu.Lock()
	defer e.mu.Unlock()
	return e.cancel != nil
}

// Status 返回 client.Status 的 JSON（字段见 meshnet-ai:android/HANDOFF.md 5.3）。
// state：needs_login、logging_in（带 auth_url、auth_code）、stopped（VPN 未打开）、starting、running。
func (e *Engine) Status() (s string) {
	defer recoverLog(e)
	st := e.b.Status()
	// 核心按 state.json 判断；在手机上 VPN 没打开就是已断开
	if !e.Running() && (st.State == "starting" || st.State == "running") {
		st.State = "stopped"
	}
	// 网络切换后重建连接时，核心短暂处于"已断开"，对界面显示为连接中
	if e.reconnecting.Load() && e.Running() && st.State == "stopped" {
		st.State = "starting"
	}
	b, _ := json.Marshal(st)
	return string(b)
}

// Logout 注销本设备（断开、通知服务器并清除令牌）。
func (e *Engine) Logout() (err error) {
	defer recoverErr(&err)
	ctx, cancel := context.WithTimeout(context.Background(), 20*time.Second)
	defer cancel()
	return e.b.Logout(ctx)
}

// NetworkChanged 由宿主在默认网络切换（或其地址变化）时调用。
//
// 核心靠每 5 秒比较网卡地址发现网络变化，而 Android 11 起应用读不到网卡地址，发现不了切换。
// 在 Go 仓库提供 Backend.NetworkChanged 之前，这里临时用"断开再立即连接"重建连接：
// 虚拟网卡由门面持有、不会关闭，系统 VPN 不中断，只是 P2P 和中继重新建立（约 1～2 秒）。
// 1 秒内的多次通知合并为一次。
func (e *Engine) NetworkChanged() {
	defer recoverLog(e)
	if !e.Running() {
		return
	}
	e.mu.Lock()
	defer e.mu.Unlock()
	if e.netTimer != nil {
		e.netTimer.Stop()
	}
	e.netTimer = time.AfterFunc(time.Second, e.reconnect)
}

func (e *Engine) reconnect() {
	defer recoverLog(e)
	if !e.Running() || !e.reconnecting.CompareAndSwap(false, true) {
		return
	}
	defer e.reconnecting.Store(false)
	e.logf("系统报告网络已切换，重新建立连接")
	if err := e.b.Down(); err != nil {
		e.logf("重建连接失败: %v", err)
		return
	}
	if !e.Running() {
		return // 重建期间 VPN 被关闭了
	}
	if err := e.b.Up(); err != nil {
		e.logf("重建连接失败: %v", err)
	}
}

// TrimMemory 把空闲内存还给系统（onTrimMemory 时调用）。
func (e *Engine) TrimMemory() { debug.FreeOSMemory() }

// Version 返回 Go 运行时版本，用于日志。
func Version() string { return runtime.Version() }

func (e *Engine) logf(format string, args ...any) {
	e.host.Log(fmt.Sprintf(format, args...))
}

// tunCfgLocked 生成当前的系统 VPN 配置。调用者持有 e.mu。
func (e *Engine) tunCfgLocked(self netip.Addr, prefix netip.Prefix, mtu int) tunConfig {
	cfg := tunConfig{
		IP: self.String(), Prefix: prefix.String(), MTU: mtu,
		DNS: protocol.MagicDNSIP(prefix).String(), DNSSuffix: protocol.MagicDNSSuffix,
		Routes: []string{},
	}
	for _, r := range e.routes {
		cfg.Routes = append(cfg.Routes, r.String())
	}
	return cfg
}

// makeTUN 是 client.Options.MakeTUN：第一次由宿主建立系统 VPN，之后断线重连复用同一个网卡。
func (e *Engine) makeTUN(self netip.Addr, prefix netip.Prefix, mtu int) (tun.Device, error) {
	e.mu.Lock()
	cfg := e.tunCfgLocked(self, prefix, mtu)
	same := e.tun.opened() && e.lastCfg.IP == cfg.IP && e.lastCfg.Prefix == cfg.Prefix && e.lastCfg.MTU == cfg.MTU
	e.mu.Unlock()
	if same {
		return e.tun.view(), nil
	}
	b, _ := json.Marshal(cfg)
	fd, err := e.host.OpenTUN(string(b))
	if err != nil {
		return nil, err
	}
	if err := e.tun.attach(int(fd)); err != nil {
		return nil, err
	}
	e.mu.Lock()
	e.lastCfg = cfg
	e.mu.Unlock()
	go e.host.OnStatus(e.Status())
	return e.tun.view(), nil
}

// onNetMap 收集对端的子网路由，变化时让宿主用新路由重新建立系统 VPN，并换用新的 fd。
func (e *Engine) onNetMap(nm *protocol.NetMap) {
	st, _ := client.LoadState(e.cfg.StatePath)
	var routes []netip.Prefix
	if st == nil || !st.NoAcceptRoutes {
		for _, p := range nm.Peers {
			routes = append(routes, p.Routes...)
		}
	}
	slices.SortFunc(routes, func(a, b netip.Prefix) int {
		if c := a.Addr().Compare(b.Addr()); c != 0 {
			return c
		}
		return a.Bits() - b.Bits()
	})
	routes = slices.Compact(routes)
	e.mu.Lock()
	changed := !slices.Equal(routes, e.routes)
	e.routes = routes
	last := e.lastCfg
	e.mu.Unlock()
	if !changed || !e.tun.opened() || last.IP == "" {
		return // 还没有网卡时，路由在 OpenTUN 时一并设置
	}
	go func() {
		e.mu.Lock()
		self, err1 := netip.ParseAddr(last.IP)
		prefix, err2 := netip.ParsePrefix(last.Prefix)
		if err1 != nil || err2 != nil {
			e.mu.Unlock()
			return
		}
		cfg := e.tunCfgLocked(self, prefix, last.MTU)
		e.mu.Unlock()
		b, _ := json.Marshal(cfg)
		fd, err := e.host.UpdateRoutes(string(b))
		if err != nil {
			e.logf("更新子网路由失败: %v", err)
			return
		}
		if err := e.tun.attach(int(fd)); err != nil {
			e.logf("换用新的虚拟网卡失败: %v", err)
			return
		}
		e.logf("子网路由已更新：%v", cfg.Routes)
	}()
}

func recoverErr(err *error) {
	if r := recover(); r != nil {
		*err = fmt.Errorf("内部错误: %v", r)
	}
}

func recoverLog(e *Engine) {
	if r := recover(); r != nil {
		e.logf("内部错误: %v\n%s", r, debug.Stack())
	}
}
