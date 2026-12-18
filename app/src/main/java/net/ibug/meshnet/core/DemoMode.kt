package net.ibug.meshnet.core

/**
 * README 截图用的演示数据：界面不连服务器，显示固定的演示账号和设备（不出现真实账号、IP）。
 *
 * 只有 debug 包能打开（`app/src/debug/` 提供数据，release 包里 [DemoFactory] 永远返回 null）：
 * `adb shell am start -n net.ibug.meshnet/.MainActivity --es demo home`（或 `login`）。
 */
interface DemoData {
    fun status(): MeshStatus
    fun messages(): MessageList
    /** 模拟检测（会阻塞一会儿，像真的在测） */
    fun ping(ip: String): PingResult
    fun links(): Links
}

object DemoMode {
    @Volatile
    var data: DemoData? = null
}
