package net.ibug.meshnet.core

/**
 * README 截图用的演示数据（只在 debug 包里）。设备和网段和主仓库 README 的截图一致：
 * 账号 demo，网段 10.66.0.0/16，macbook / home-nas / office-pc / iphone。
 */
object DemoFactory {
    fun create(kind: String?): DemoData? = when (kind) {
        "home" -> Demo(loggedIn = true)
        "login" -> Demo(loggedIn = false)
        else -> null
    }
}

private class Demo(private val loggedIn: Boolean) : DemoData {
    private val now = System.currentTimeMillis()
    private fun minutesAgo(m: Long) = now - m * 60_000

    private fun peer(
        name: String, ip: String, os: String, online: Boolean, path: String,
        lan: Boolean = false, idle: Boolean = false, addr: String = "", latency: Double? = null,
        rx: Long = 0, tx: Long = 0,
    ) = MeshStatus.Peer(
        name = name, ip = ip, dnsName = "$name.mesh", os = os, online = online, path = path, lan = lan, idle = idle,
        addr = addr, latencyMs = latency, lossPct = if (online && !idle) 0.0 else null, rxBytes = rx, txBytes = tx,
    )

    override fun status(): MeshStatus = if (!loggedIn) MeshStatus(state = "needs_login", server = SERVER) else MeshStatus(
        state = "running",
        server = SERVER,
        user = "demo",
        self = MeshStatus.Node(name = "pixel", ip = "10.66.0.5", dnsName = "pixel.mesh", os = "android"),
        prefix = "10.66.0.0/16",
        relayConnected = true,
        dnsName = "pixel.mesh",
        peers = listOf(
            peer("home-nas", "10.66.0.2", "fnos", true, "direct", lan = true, addr = "192.168.1.20:41700",
                latency = 1.8, rx = 123_400_000, tx = 2_300_000),
            peer("macbook", "10.66.0.1", "darwin", true, "direct", addr = "[2001:db8::1a]:41700",
                latency = 24.6, rx = 18_200_000, tx = 3_100_000),
            peer("office-pc", "10.66.0.3", "windows", true, "relay", rx = 5_400, tx = 8_700),
            peer("iphone", "10.66.0.4", "ios", false, "offline"),
        ),
        unread = 2,
        feedbackUrl = "https://github.com/5ibug/meshnet/issues",
    )

    override fun messages() = MessageList(
        listOf(
            Message(3, "popup", "服务器维护通知",
                "本周六 02:00～02:30 服务器升级，期间新设备无法登录，已连接的设备不受影响。\n直连中的设备会继续通信。",
                minutesAgo(40), read = false),
            Message(2, "notice", "MeshNet 0.7.0 发布",
                "新增消息中心、延迟检测、问题反馈；可以在网页面板自定义虚拟网段、部署自己的中继节点。",
                minutesAgo(60 * 26), read = false),
            Message(1, "notice", "欢迎使用 MeshNet",
                "同一账号下的设备会自动组网，用 设备名.mesh 就能访问其他设备。",
                minutesAgo(60 * 24 * 9), read = true),
        ),
        unread = 2,
    )

    override fun ping(ip: String): PingResult {
        Thread.sleep(1_200)
        fun r(vararg rtts: Double, path: String, lan: Boolean = false, addr: String = "", relay: String = "") =
            PingResult(
                peer = "", ip = ip, sent = rtts.size, recv = rtts.count { it >= 0 }, rtts = rtts.toList(),
                minMs = rtts.filter { it >= 0 }.minOrNull(), avgMs = rtts.filter { it >= 0 }.average().takeIf { !it.isNaN() },
                maxMs = rtts.filter { it >= 0 }.maxOrNull(),
                lossPct = 100.0 * rtts.count { it < 0 } / rtts.size,
                path = path, addr = addr, lan = lan, relay = relay, error = "",
            )
        return when (ip) {
            "10.66.0.2" -> r(2.1, 1.7, 1.6, 1.9, 1.8, path = "direct", lan = true, addr = "192.168.1.20:41700")
            "10.66.0.1" -> r(25.3, 23.9, 24.4, 26.1, 24.0, path = "direct", addr = "[2001:db8::1a]:41700")
            "10.66.0.3" -> r(48.2, 51.0, -1.0, 47.6, 49.3, path = "relay", relay = "上海")
            else -> PingResult("", ip, 0, 0, emptyList(), null, null, null, 0.0, "offline", "", false, "", "设备不在线")
        }
    }

    override fun links(): Links {
        val d = listOf(
            Links.Device("d1", "macbook", "10.66.0.1", "darwin", true),
            Links.Device("d2", "home-nas", "10.66.0.2", "fnos", true),
            Links.Device("d3", "office-pc", "10.66.0.3", "windows", true),
            Links.Device("d5", "pixel", "10.66.0.5", "android", true),
        )
        return Links(
            d,
            listOf(
                Links.Link("d1", "d2", true, true, false, 1.4, 0.0, "", minutesAgo(1)),
                Links.Link("d2", "d3", true, false, false, 32.8, 0.0, "", minutesAgo(3)),
                Links.Link("d1", "d3", false, false, false, null, null, "上海", minutesAgo(2)),
            ),
        )
    }

    companion object {
        const val SERVER = "https://mesh.example.com"
    }
}
