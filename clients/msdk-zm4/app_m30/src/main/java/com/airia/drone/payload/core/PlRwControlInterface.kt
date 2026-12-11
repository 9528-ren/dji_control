package com.airia.drone.payload.core

import com.airia.drone.payload.data.AiriaCMDType
import com.airia.drone.payload.data.PlReqFileControl
import com.airia.drone.payload.core.PlManager.Companion.TAG
import com.airia.drone.payload.core.PlManager.PlConnectionCallback
import com.airia.drone.payload.data.PlError
import com.tencent.mars.xlog.Log
import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 读写控制层的公共基类。
 *
 * 这里除了定义连接/发送抽象能力，还维护了一套“请求入队 -> 响应匹配 -> 回调分发”的轻量路由逻辑。
 * 对于点记录下载类的 `CMD_201`：
 * 1. 发送请求时，从请求 JSON 中提取 `filename/type`，放入等待响应队列。
 * 2. 收到响应时，再从响应 JSON 中提取 `filename`，推导出响应文件类别（badge）。
 * 3. 使用 `badge + 文件名归一化匹配` 选中唯一等待项，避免多种下载同时进行时串回调。
 *
 * 当前危险点/标记点云下载的响应 `filename` 可能是 `/root/project/patrol/...` 路径；
 * 后续也可能直接返回 `xxx.json` / `xxx.html` 文件名，因此这里的 badge 判定和文件名归一化都需要兼容两种格式。
 */
abstract class PlRwControlInterface() {
    companion object {
        /**
         * 发送失败重试次数
         */
        private const val MAX_SEND_MSG_RETRY_COUNT = 3

        private val FILENAME_REGEX = Regex("\"filename\"\\s*:\\s*\"([^\"]+)\"")
        private val TYPE_REGEX = Regex("\"type\"\\s*:\\s*(\\d+)")
    }

    protected var mConnected = AtomicBoolean(false)
    protected var mop_bagid: Long = 0

    open fun init() {}
    open fun release() {
        mCallbackSet.clear()
        Log.i(TAG,"req mark, clear")
        mReqMap.clear()
        synchronized(mWaitRespMap) {
            mWaitRespMap.clear()
        }
    }

    abstract fun connect()
    abstract fun disconnect()

    fun connected() = mConnected.get()

    abstract fun write(doctypeMain: ByteArray, bagcontent: ByteArray? = null,
              reqCallback: ((PlError) -> Unit)? = null,
              respCallback: ((String?) -> Unit)? = null)

    abstract fun writeRaw(raw: ByteArray,
              reqCallback: ((PlError) -> Unit)? = null,
              respCallback: ((String?) -> Unit)? = null)

    abstract fun rtkConnected(): Boolean

    fun registerConnectionCallbackSticky(callback: PlConnectionCallback, register: Boolean) {
        if (register) {
            callback.onConnectChanged(connected(), null)
            mCallbackSet.add(callback)
        } else {
            mCallbackSet.remove(callback)
        }
    }

    protected val mCallbackSet = HashSet<PlConnectionCallback>()

    protected fun notifyConnectChanged(connected: Boolean, error: String?) {
        mCallbackSet.forEach {
            it.onConnectChanged(connected, error)
        }
    }

    protected data class WaitRespItem(
        val tag: String?,
        val requestType: Int?,
        val expectedBadge: FileRespBadge,
        val callback: ((String?) -> Unit)
    )

    private data class RespMatchMeta(
        val tag: String?,
        val badge: FileRespBadge
    )

    protected enum class FileRespBadge {
        POINT_CLOUD,
        REPORT,
        PATROL_PATH,
        UNKNOWN
    }

    protected val mWaitRespMap = HashMap<Int, ArrayDeque<WaitRespItem>>()

    /**
     * 将请求放入等待响应队列。
     *
     * 数据流：
     * - 上层 `write/writeRaw` 发包前调用这里；
     * - 从请求 JSON 中提取 `filename/type`；
     * - 对 `CMD_201` 预先计算期望的响应类别，后续收到响应时据此做精确匹配。
     */
    protected fun putWaitResp(code: Int, requestContent: String?, callback: ((String?) -> Unit)) {
        synchronized(mWaitRespMap) {
            val queue = mWaitRespMap.getOrPut(code) { ArrayDeque() }
            if (code != AiriaCMDType.CMD_201.CMDId) {
                queue.clear()
            }
            val tag = extractFilenameFromJson(requestContent)
            val requestType = extractRequestTypeFromJson(requestContent)
            queue.addLast(
                WaitRespItem(
                    tag = tag,
                    requestType = requestType,
                    expectedBadge = resolveExpectedBadge(code, requestType, tag),
                    callback = callback
                )
            )
        }
    }

    /**
     * 响应分发入口。
     *
     * 普通指令优先按 filename 命中，命不中则退化为队首；
     * 文件控制指令 `CMD_201` 会额外结合 `badge` 做筛选，避免
     * `点云/.mcp`、`报告/.pdf`、`巡检附属文件(.json/.html)` 相互串包。
     */
    fun notifyResp(code: Int, content: String?) {
        val selected = synchronized(mWaitRespMap) {
            val queue = mWaitRespMap[code] ?: return@synchronized null
            if (queue.isEmpty()) {
                mWaitRespMap.remove(code)
                Log.w(TAG, "[$code]pl resp drop, no waiter")
                return@synchronized null
            }
            val respMeta = buildRespMatchMeta(content)
            val item = if (code == AiriaCMDType.CMD_201.CMDId) {
                selectFileControlResp(queue, respMeta, content)
            } else if (respMeta.tag.isNullOrEmpty()) {
                queue.removeFirst()
            } else {
                var hit: WaitRespItem? = null
                val it = queue.iterator()
                while (it.hasNext()) {
                    val next = it.next()
                    if (tagMatch(next.tag, respMeta.tag)) {
                        it.remove()
                        hit = next
                        break
                    }
                }
                hit ?: queue.removeFirst()
            }
            if (queue.isEmpty()) {
                mWaitRespMap.remove(code)
            }
            item
        }
        selected?.callback?.invoke(content)
        if (selected != null) {
            Log.i(TAG,"[$code]pl send data, resp notify")
        }
    }

    protected fun extractFilenameFromJson(content: String?): String? {
        if (content.isNullOrEmpty()) {
            return null
        }
        val match = FILENAME_REGEX.find(content) ?: return null
        return match.groupValues.getOrNull(1)
    }

    protected fun extractRequestTypeFromJson(content: String?): Int? {
        if (content.isNullOrEmpty()) {
            return null
        }
        val match = TYPE_REGEX.find(content) ?: return null
        return match.groupValues.getOrNull(1)?.toIntOrNull()
    }

    private fun buildRespMatchMeta(content: String?): RespMatchMeta {
        val tag = extractFilenameFromJson(content)
        return RespMatchMeta(
            tag = tag,
            badge = resolveRespBadge(tag)
        )
    }

    /**
     * `CMD_201` 的响应选择策略：
     * - 先通过响应 filename 推导出实际文件类别；
     * - 再用 `expectedBadge + tagMatch` 过滤等待项；
     * - 只有唯一命中才分发，避免错误串到其他下载请求。
     */
    private fun selectFileControlResp(
        queue: ArrayDeque<WaitRespItem>,
        respMeta: RespMatchMeta,
        content: String?
    ): WaitRespItem? {
        if (respMeta.tag.isNullOrEmpty()) {
            Log.w(TAG, "[%s]pl send data, resp ignore, empty filename, content=%s", AiriaCMDType.CMD_201.CMDId, content)
            return null
        }
        if (respMeta.badge == FileRespBadge.UNKNOWN) {
            val exactMatched = queue.firstOrNull { waitItem ->
                !waitItem.tag.isNullOrEmpty() && waitItem.tag == respMeta.tag
            }
            if (exactMatched != null) {
                queue.remove(exactMatched)
                return exactMatched
            }

            val fuzzyMatched = queue.firstOrNull { waitItem ->
                tagMatch(waitItem.tag, respMeta.tag)
            }
            if (fuzzyMatched != null) {
                val candidates = queue.filter { waitItem -> tagMatch(waitItem.tag, respMeta.tag) }
                if (candidates.size > 1) {
                    Log.w(
                        TAG,
                        "[%s]pl send data, resp uncertain badge, fallback by queue order, respTag=%s, candidates=%s",
                        AiriaCMDType.CMD_201.CMDId,
                        respMeta.tag,
                        candidates.map { "${it.requestType}:${it.expectedBadge}:${it.tag}" }
                    )
                }
                queue.remove(fuzzyMatched)
                return fuzzyMatched
            }
        }
        val matchedItems = queue.filter { waitItem ->
            waitItem.expectedBadge == respMeta.badge && tagMatch(waitItem.tag, respMeta.tag)
        }
        return when (matchedItems.size) {
            1 -> {
                val hit = matchedItems.first()
                queue.remove(hit)
                hit
            }
            0 -> {
                Log.w(
                    TAG,
                    "[%s]pl send data, resp ignore, no match, respTag=%s, respBadge=%s, queue=%s",
                    AiriaCMDType.CMD_201.CMDId,
                    respMeta.tag,
                    respMeta.badge,
                    queue.map { "${it.requestType}:${it.expectedBadge}:${it.tag}" }
                )
                null
            }
            else -> {
                Log.w(
                    TAG,
                    "[%s]pl send data, resp ignore, ambiguous match, respTag=%s, respBadge=%s, candidates=%s",
                    AiriaCMDType.CMD_201.CMDId,
                    respMeta.tag,
                    respMeta.badge,
                    matchedItems.map { "${it.requestType}:${it.expectedBadge}:${it.tag}" }
                )
                null
            }
        }
    }

    /**
     * 兼容“请求里是塔名，响应里是路径或具体文件名”的场景。
     *
     * 例子：
     * - 请求：`10kV创研路27线_#008`
     * - 当前响应：`/root/project/patrol/10kV创研路27线_#008.json`
     * - 后续响应：`10kV创研路27线_#008.html`
     *
     * 归一化后都会落到相同的基准名，再做匹配。
     */
    private fun tagMatch(waitTag: String?, respTag: String): Boolean {
        if (waitTag.isNullOrEmpty()) {
            return false
        }
        val waitNorm = normalizeFilename(waitTag)
        val respNorm = normalizeFilename(respTag)
        if (waitNorm == respNorm) {
            return true
        }
        return respNorm.endsWith(waitNorm) || respNorm.contains(waitNorm)
    }

    /**
     * 只保留文件主体名，屏蔽路径、扩展名和历史逗号差异，尽量提高响应匹配鲁棒性。
     */
    private fun normalizeFilename(name: String): String {
        val lastPart = name.substringAfterLast('/').substringAfterLast('\\')
        return lastPart
            .substringBeforeLast('.', lastPart)
            .replace(',', '_')
    }

    /**
     * 发送请求时推导“期望响应类别”。
     *
     * 这里的 requestType 是最稳定的信号：
     * - 点云下载 -> `.mcp`
     * - 报告下载 -> `.pdf`
     * - 危险点/标记点云下载 -> 巡检附属文件（当前常见为 patrol 路径，后续可能直接返回 `.json/.html` 文件名）
     */
    private fun resolveExpectedBadge(code: Int, requestType: Int?, tag: String?): FileRespBadge {
        if (code != AiriaCMDType.CMD_201.CMDId) {
            return FileRespBadge.UNKNOWN
        }
        return when (requestType) {
            PlReqFileControl.FILE_TYPE_POINT_CLOUD -> FileRespBadge.POINT_CLOUD
            PlReqFileControl.FILE_TYPE_REPORT -> FileRespBadge.REPORT
            PlReqFileControl.FILE_TYPE_DANGER_POINT,
            PlReqFileControl.FILE_TYPE_MARK_POINT_CLOUD -> FileRespBadge.PATROL_PATH
            else -> resolveRespBadge(tag)
        }
    }

    /**
     * 根据响应 filename 推导文件类别。
     *
     * 兼容两类巡检附属文件响应：
     * - 当前格式：`/root/project/patrol/...`
     * - 后续格式：直接返回 `xxx.json` / `xxx_detail.json` / `xxx.html`
     */
    private fun resolveRespBadge(tag: String?): FileRespBadge {
        if (tag.isNullOrEmpty()) {
            return FileRespBadge.UNKNOWN
        }
        val lowerTag = tag.lowercase()
        return when {
            isPatrolAttachment(lowerTag) -> FileRespBadge.PATROL_PATH
            lowerTag.endsWith(".mcp") -> FileRespBadge.POINT_CLOUD
            lowerTag.endsWith(".pdf") -> FileRespBadge.REPORT
            else -> FileRespBadge.UNKNOWN
        }
    }

    private fun isPatrolAttachment(lowerTag: String): Boolean {
        return lowerTag.startsWith("/root/project/patrol/")
                || lowerTag.endsWith(".html")
                || lowerTag.endsWith(".json")
                || lowerTag.endsWith("_detail.json")
    }

    protected val mReqMap = HashMap<PlReqId, Int>()

    protected fun reqInProgress(docMainType: Int, packIndex: Int): Boolean {
        return mReqMap.containsKey(PlReqId.build(docMainType, packIndex))
    }

    protected fun markReq(docMainType: Int, packIndex: Int): Boolean {
        val reqId = PlReqId.build(docMainType, packIndex)
        if (!connected() && reqInProgress(docMainType, packIndex)) {
            Log.i(TAG,"[%s, %s]req mark, remove, not connected", docMainType, packIndex)
            mReqMap.remove(reqId)
            return false
        }
        var tryCount: Int = mReqMap[reqId] ?: 0
        tryCount++
        if (tryCount > MAX_SEND_MSG_RETRY_COUNT) {
            Log.i(TAG,"[%s, %s]req mark, remove, try count meet", docMainType, packIndex)
            mReqMap.remove(reqId)
            return false
        }
        Log.i(TAG,"[%s, %s]req mark, add, try count: %d", docMainType, packIndex, tryCount)
        mReqMap[reqId] = tryCount

        return true
    }

    protected fun removeReq(docMainType: Int, packIndex: Int) {
        Log.i(TAG,"[%s, %s]req mark, remove", docMainType, packIndex)
        val reqId = PlReqId.build(docMainType, packIndex)
        mReqMap.remove(reqId)
    }

    class PlReqId {
        private var docMainType: Int
        private var packIndex: Int

        private constructor(docMainType: Int, packIndex: Int) {
            this.docMainType = docMainType
            this.packIndex = packIndex
        }

        companion object {
            fun build(docMainType: Int, packIndex: Int): PlReqId {
                return PlReqId(docMainType, packIndex)
            }
        }

        fun getDocMainType() = docMainType

        fun getPackIndex() = packIndex

        override fun hashCode(): Int {
            var result = docMainType
            result = 31 * result + packIndex
            return result
        }

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (javaClass != other?.javaClass) return false

            other as PlReqId

            if (docMainType != other.docMainType) return false
            if (packIndex != other.packIndex) return false

            return true
        }

        override fun toString(): String {
            return "PlReqId(docMainType=$docMainType, packIndex=$packIndex)"
        }
    }
}
