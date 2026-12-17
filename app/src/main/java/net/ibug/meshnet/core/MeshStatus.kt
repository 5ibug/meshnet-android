package net.ibug.meshnet.core

import org.json.JSONObject

/**
 * Go 核心 Engine.status() 的 JSON（client.Status），只取界面需要的字段。
 * 字段说明见 meshnet-ai:android/HANDOFF.md 5.3。
 */
data class MeshStatus(
    /** needs_login / logging_in / stopped / starting / running；空串表示还没读到 */
    val state: String = "",
    val error: String = "",
    val authUrl: String = "",
    val authCode: String = "",
    val version: String = "",
    val server: String = "",
    val user: String = "",
    val self: Node? = null,
    val prefix: String = "",
    val relayConnected: Boolean = false,
    val dnsName: String = "",
    val peers: List<Peer> = emptyList(),
    /** 消息中心未读数（核心连接期间每 15 分钟刷新的缓存） */
    val unread: Int = 0,
    /** 还没确认的强制公告，界面逐条弹窗，确认后 MarkRead */
    val popups: List<Message> = emptyList(),
    val feedbackUrl: String = "",
) {
    val loggedIn: Boolean get() = state != "" && state != "needs_login" && state != "logging_in"

    data class Node(
        val name: String,
        val ip: String,
        val dnsName: String,
        val os: String,
    )

    data class Peer(
        val name: String,
        val ip: String,
        val dnsName: String,
        val os: String,
        val online: Boolean,
        /** direct / relay / offline */
        val path: String,
        val lan: Boolean,
        val idle: Boolean,
        val addr: String,
        val latencyMs: Double?,
        val lossPct: Double?,
        val rxBytes: Long,
        val txBytes: Long,
    ) {
        /** 连接方式，统一说法见 meshnet-ai:PROJECT.md「连接状态的统一说法」 */
        val connection: Connection
            get() = when {
                path == "offline" || !online -> Connection.OFFLINE
                idle -> Connection.IDLE // 包括没直连过的空闲（path = relay），见 meshnet@420e6dd
                path == "direct" && lan -> Connection.LAN_DIRECT
                path == "direct" -> Connection.DIRECT
                path == "relay" -> Connection.RELAY
                else -> Connection.OFFLINE
            }

        /** 空闲时的副标题：上次局域网直连 / 上次直连；没直连过的空闲（path = relay）没有 */
        val idleSubtitle: String? get() = if (path != "direct") null else if (lan) "上次局域网直连" else "上次直连"

        val osName: String get() = osDisplayName(os)
    }

    enum class Connection(val label: String) {
        LAN_DIRECT("局域网直连"),
        DIRECT("直连"),
        RELAY("中继"),
        IDLE("空闲"),
        OFFLINE("离线"),
    }

    companion object {
        fun parse(json: String): MeshStatus {
            if (json.isBlank()) return MeshStatus()
            val o = JSONObject(json)
            val self = o.optJSONObject("self")?.let {
                Node(
                    name = it.optString("name"),
                    ip = it.optString("ip"),
                    dnsName = o.optString("dns_name"), // 本机的 .mesh 域名在顶层
                    os = it.optString("os"),
                )
            }
            val peers = o.optJSONArray("peers")?.let { arr ->
                (0 until arr.length()).map { i ->
                    val p = arr.getJSONObject(i)
                    Peer(
                        name = p.optString("name"),
                        ip = p.optString("ip"),
                        dnsName = p.optString("dns_name"),
                        os = p.optString("os"),
                        online = p.optBoolean("online"),
                        path = p.optString("path"),
                        lan = p.optBoolean("lan"),
                        idle = p.optBoolean("idle"),
                        addr = p.optString("addr"),
                        latencyMs = p.optDoubleOrNull("latency_ms"),
                        lossPct = p.optDoubleOrNull("loss_pct"),
                        rxBytes = p.optLong("rx_bytes"),
                        txBytes = p.optLong("tx_bytes"),
                    )
                }
            } ?: emptyList()
            return MeshStatus(
                state = o.optString("state"),
                error = o.optString("error"),
                authUrl = o.optString("auth_url"),
                authCode = o.optString("auth_code"),
                version = o.optString("version"),
                server = o.optString("server"),
                user = o.optString("user"),
                self = self,
                prefix = o.optString("prefix"),
                relayConnected = o.optBoolean("relay_connected"),
                dnsName = o.optString("dns_name"),
                peers = peers,
                unread = o.optInt("unread"),
                popups = Message.parseList(o.optJSONArray("popups")),
                feedbackUrl = o.optString("feedback_url"),
            )
        }

        fun osDisplayName(os: String): String = when (os) {
            "darwin" -> "macOS"
            "windows" -> "Windows"
            "linux" -> "Linux"
            "ios" -> "iOS"
            "android" -> "Android"
            "fnos" -> "飞牛 fnOS"
            else -> os
        }

        private fun JSONObject.optDoubleOrNull(name: String): Double? =
            if (has(name) && !isNull(name)) optDouble(name).takeUnless { it.isNaN() } else null
    }
}
