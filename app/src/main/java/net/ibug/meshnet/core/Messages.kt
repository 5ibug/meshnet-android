package net.ibug.meshnet.core

import org.json.JSONArray
import org.json.JSONObject
import java.time.OffsetDateTime

/** 解析 Go 的 time.Time（RFC 3339），失败或零值时为 null */
internal fun parseTime(s: String?): Long? {
    if (s.isNullOrEmpty() || s.startsWith("0001-")) return null
    return try {
        OffsetDateTime.parse(s).toInstant().toEpochMilli()
    } catch (_: Exception) {
        null
    }
}

/** 消息中心的公告（protocol.Message）。正文是纯文本，可以换行，不要当 HTML / Markdown 渲染 */
data class Message(
    val id: Long,
    /** popup（强制公告，每台设备弹一次）/ notice（普通消息） */
    val kind: String,
    val title: String,
    val body: String,
    /** 发布时间（毫秒），解析失败时为 null */
    val time: Long?,
    val read: Boolean,
) {
    val isPopup: Boolean get() = kind == "popup"

    companion object {
        fun parse(o: JSONObject) = Message(
            id = o.optLong("id"),
            kind = o.optString("kind"),
            title = o.optString("title"),
            body = o.optString("body"),
            time = parseTime(o.optString("time")),
            read = o.optBoolean("read"),
        )

        fun parseList(arr: JSONArray?): List<Message> =
            if (arr == null) emptyList() else (0 until arr.length()).map { parse(arr.getJSONObject(it)) }
    }
}

/** Engine.messages() / markRead() 的结果：新的在前 */
data class MessageList(val messages: List<Message>, val unread: Int) {
    companion object {
        fun parse(json: String): MessageList {
            val o = JSONObject(json)
            return MessageList(Message.parseList(o.optJSONArray("messages")), o.optInt("unread"))
        }
    }
}

/** Engine.ping() 的结果（client.PingResult） */
data class PingResult(
    val peer: String,
    val ip: String,
    val sent: Int,
    val recv: Int,
    /** 每个探测包的往返毫秒数，超时为 -1 */
    val rtts: List<Double>,
    val minMs: Double?,
    val avgMs: Double?,
    val maxMs: Double?,
    val lossPct: Double,
    /** 检测结束时的连接方式：direct / relay / offline */
    val path: String,
    val addr: String,
    val lan: Boolean,
    /** 走中继时经过的中继名称（只有一个中继时为空） */
    val relay: String,
    /** 无法检测的原因（对端离线等），正常时为空 */
    val error: String,
) {
    companion object {
        fun parse(json: String): PingResult {
            val o = JSONObject(json)
            val rtts = o.optJSONArray("rtts")
            fun d(name: String) = if (o.has(name) && !o.isNull(name)) o.optDouble(name).takeUnless { it.isNaN() } else null
            return PingResult(
                peer = o.optString("peer"),
                ip = o.optString("ip"),
                sent = o.optInt("sent"),
                recv = o.optInt("recv"),
                rtts = if (rtts == null) emptyList() else (0 until rtts.length()).map { rtts.optDouble(it, -1.0) },
                minMs = d("min_ms"),
                avgMs = d("avg_ms"),
                maxMs = d("max_ms"),
                lossPct = o.optDouble("loss_pct", 0.0),
                path = o.optString("path"),
                addr = o.optString("addr"),
                lan = o.optBoolean("lan"),
                relay = o.optString("relay"),
                error = o.optString("error"),
            )
        }
    }
}

/** Engine.links() 的结果：同账号设备之间的连接情况（来自各设备最近一次上报） */
data class Links(val devices: List<Device>, val links: List<Link>) {
    data class Device(val id: String, val name: String, val ip: String, val os: String, val online: Boolean)

    data class Link(
        val from: String,
        val to: String,
        val direct: Boolean,
        val lan: Boolean,
        /** 一段时间没有流量，延迟是上一次测得的 */
        val idle: Boolean,
        val latencyMs: Double?,
        val lossPct: Double?,
        val relay: String,
        /** 测量方上报的时间（毫秒） */
        val updated: Long?,
    )

    fun device(id: String): Device? = devices.firstOrNull { it.id == id }

    /**
     * 其他设备之间的连接（过滤掉一端是本机的条目，本机的用 Ping 实时测）。
     * selfIp 是本机虚拟 IP，用来在 devices 里认出本机。
     */
    fun between(selfIp: String): List<Link> {
        val selfIds = devices.filter { it.ip == selfIp }.map { it.id }.toSet()
        return links.filter { it.from !in selfIds && it.to !in selfIds }
    }

    companion object {
        fun parse(json: String): Links {
            val o = JSONObject(json)
            val devices = o.optJSONArray("devices")?.let { arr ->
                (0 until arr.length()).map { i ->
                    val d = arr.getJSONObject(i)
                    Device(d.optString("id"), d.optString("name"), d.optString("ip"), d.optString("os"), d.optBoolean("online"))
                }
            } ?: emptyList()
            val links = o.optJSONArray("links")?.let { arr ->
                (0 until arr.length()).map { i ->
                    val l = arr.getJSONObject(i)
                    fun d(name: String) = if (l.has(name) && !l.isNull(name)) l.optDouble(name).takeUnless { it.isNaN() } else null
                    Link(
                        from = l.optString("from"),
                        to = l.optString("to"),
                        direct = l.optBoolean("direct"),
                        lan = l.optBoolean("lan"),
                        idle = l.optBoolean("idle"),
                        latencyMs = d("latency_ms"),
                        lossPct = d("loss_pct"),
                        relay = l.optString("relay"),
                        updated = parseTime(l.optString("updated")),
                    )
                }
            } ?: emptyList()
            return Links(devices, links)
        }
    }
}
