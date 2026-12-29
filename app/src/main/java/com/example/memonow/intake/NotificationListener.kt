package com.example.memonow.intake

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.provider.Telephony
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.example.memonow.data.PrivacyPrefs
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/**
 * 通知监听服务。
 * 用户在系统「设置→通知使用权」手动开启后，本服务拿到来源 App 与通知标题/正文。
 *
 * 现在的链路：自动捕获 → 本机自动识别成草稿（不写卡片表） → 一条提示 → 用户在收件箱点「确认入库」。
 * 不读取短信库（无 READ_SMS），短信只取通知栏里显示的那段摘要；文字全程不出本机。
 *
 * 2026-11-12 修订（修复「快递短信来了，收件箱却只有系统占位文字」）：
 *  - 短信 / IM 通知普遍用 MessagingStyle，正文在 EXTRA_MESSAGES / EXTRA_HISTORIC_MESSAGES，
 *    或 InboxStyle 的 EXTRA_TEXT_LINES；旧版只读 TITLE / BIG_TEXT / TEXT，常常一句正文都拿不到。
 *  - 锁屏「隐藏敏感通知内容」时系统把 EXTRA_TEXT 换成占位文字，旧版会把占位文字
 *    当成正文塞进收件箱刷屏。现在统一交给 [NotificationText] 过滤与合并。
 *  - 前台服务常驻通知（「短信 正在运行 点按即可了解详情或停止应用」）与分组摘要一并忽略。
 *
 * 2026-11-15 修订（轻量补抓，解决小米上权限已开却偶发漏抓）：
 *  - 重写 onListenerConnected：服务重连/系统重启时把通知栏里仍亮着的通知补抓一遍，
 *    救回「服务断开期间漏掉、但通知未划掉」的条目；正文级查重避免重复入库。
 *  - 通知与正文处理统一抽到 [handleNotification]，实时与补抓共用同一套过滤/解析规则。
 *
 * 2026-11-17 修订（根治覆盖安装后「开关开着但服务假死」，对齐 parcel 的保活策略）：
 *  - onListenerDisconnected 断线即自愈：开关仍开时立刻 requestRebind，用户主动关闭时不重连。
 *  - 新增 ListenerRebindReceiver，监听开机 / 解锁 / 本 App 升级完成广播主动重绑，
 *    覆盖安装 v0.8→v0.9 后自动恢复，不再需要手动关开通知使用权。
 */
class NotificationListener : NotificationListenerService() {

    /**
     * 服务连上系统通知服务时回调：首次授权开启、系统重启、服务被杀后重连都会触发。
     *
     * 轻量补抓：把此刻仍亮在通知栏里的通知逐条走一遍正常解析链路，救回「服务断开期间
     * 漏掉、但通知还没被划掉」的快递通知。按正文查重，重连不会把已入库条目重复塞进收件箱。
     * 注意：通知一旦被划掉 / 被系统清除就再也读不到——这是系统机制，代码无法绕过。
     */
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        // START_STICKY：进程被系统回收后由系统尝试重建服务，parcel 同款。
        return START_STICKY
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        connected = true // 真实连接状态：系统回调确认服务已绑定（区别于「设置里开关是开的」）
        // 不挂前台服务通知（通知栏彻底干净）；保活靠 START_STICKY + 断线重绑 + 组件翻转 + 15 分钟心跳。
        // 连上即排一个 15 分钟周期的健康自检，进程被杀后冷启动会重新排上。
        scheduleHealthCheck(this)
        // 【合规 · 勿回退】与 onNotificationPosted 同一道门禁：未同意隐私政策不读任何通知。
        if (!PrivacyPrefs.hasAgreed(this)) return
        val active = runCatching { activeNotifications }.getOrNull().orEmpty()
        for (sbn in active) handleNotification(sbn, dedupeAgainstInbox = true)
    }

    override fun onListenerDisconnected() {
        connected = false // 服务被解绑 / 系统回收：UI 自检据此提示用户重连
        super.onListenerDisconnected()
        // 断线即自愈（对齐 parcel 的核心招）：系统回收 / 覆盖安装导致服务被解绑时，
        // 立刻请求系统重绑，多数情况下用户无感。仅当「设置里开关仍开着」才重连——
        // 若用户主动关闭通知使用权，onListenerDisconnected 也会触发，此时不重连，尊重用户选择。
        if (isEnabled(this)) rebind(this)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        handleNotification(sbn, dedupeAgainstInbox = false)
    }

    /**
     * 通知统一处理：过滤 → 抽正文 → 去重 → 入收件箱 →（可选）自动识别成草稿。
     * [dedupeAgainstInbox] 仅供重连补抓使用：老通知可能已入库，按正文再查一次重避免刷屏；
     * 实时到达的通知传 false，保持原有行为不变。
     */
    private fun handleNotification(sbn: StatusBarNotification, dedupeAgainstInbox: Boolean) {
        // 【合规 · 勿回退】用户首次启动主动同意《隐私政策》之前，不读取任何通知文字。
        // 通知使用权是用户在系统设置里手动开启的长期授权，必须在入口显式拦截。
        if (!PrivacyPrefs.hasAgreed(this)) return
        val pkg = sbn.packageName ?: return
        if (pkg == packageName) return // 忽略本应用自身通知

        // 记录来源（包名->应用名），即使随后被入口过滤拦掉也登记，
        // 这样候选列表能列出所有出现过的来源供勾选，避免「没进来就没法放行」的死锁。
        // 只存应用标签、不存正文，无隐私数据落盘。
        val label = appLabel(pkg)
        AutoCapturePrefs.rememberSource(this, pkg, label)

        // 入口过滤：开启「只接收指定来源」后，非白名单来源在入库前直接丢弃，
        // 根本不进收件箱——省去逐条点忽略。pkg 为空（截屏/未知来源）始终放行。
        // 注意：快递取件码走 SmsReceiver 广播直接入库，不经过这里，故不受影响。
        if (AutoCapturePrefs.captureOnlyAllowed(this) && pkg.isNotBlank() && pkg !in AutoCapturePrefs.allowed(this)) {
            return
        }

        val notification = sbn.notification ?: return

        // 常驻 / 进度 / 前台服务 / 分组摘要 都不是待办，直接过滤
        if (notification.flags and Notification.FLAG_ONGOING_EVENT != 0) return
        if (notification.flags and Notification.FLAG_FOREGROUND_SERVICE != 0) return
        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        if (notification.category in setOf(
                Notification.CATEGORY_PROGRESS,
                Notification.CATEGORY_SERVICE,
                Notification.CATEGORY_TRANSPORT,
                Notification.CATEGORY_SYSTEM
            )
        ) return

        val extras = notification.extras ?: return
        val full = NotificationText.merge(collectText(notification, extras))
        // 全是系统占位文字 / 空内容 → 不入库，避免刷屏收件箱
        if (full.isBlank()) return
        // 这条短信正文已由 SmsReceiver 直接入库（同一条短信会同时触发广播与通知），
        // 不再生成重复草稿。用「完整正文 + 取件码」双键比对，容忍通知栏截断 / 加前缀。
        if (SmsIntake.isHandled(full)) return
        // 2026-12-29 兜底：部分国产 ROM 不向第三方 App 投递 SMS_RECEIVED 静态广播，
        // 仅让系统短信 App 弹出通知。对系统短信通知复用 SmsReceiver 同一套严格判定
        // （取件类 + 有取件码 + 不命中忽略词 + Room 去重）直接入库，不再生成草稿；
        // 拼多多等第三方快递推送仍走草稿确认，不受影响。
        if (isSystemSmsApp(this, pkg) && tryAutoAddSmsNotification(full, label)) return
        // 重连补抓专用：通知栏里仍亮着的老通知可能此前已入库，按正文查重避免重复。
        if (dedupeAgainstInbox && NotificationInbox.containsText(full)) return

        val item = CapturedItem(source = label, pkg = pkg, text = full)
        NotificationInbox.add(item)

        // 白名单关闭 / 自动草稿关闭时，条目仍进收件箱，可手动「识别为卡片」
        if (!AutoCapturePrefs.shouldAutoDraft(this)) return
        val result = DraftRecognizer.fromText(full)
        val draft = item.copy(
            state = if (result.usable) DraftState.READY else DraftState.SKIPPED,
            kind = result.kind,
            fields = result.fields,
            note = result.reason
        )
        NotificationInbox.update(draft)
        if (draft.state == DraftState.READY) DraftNotifier.notify(this, draft)
    }

    /** 常见系统短信 App 包名（默认短信包名查询失败时的兜底）。 */
    private val SYSTEM_SMS_PACKAGES = setOf(
        "com.android.mms", "com.android.messaging", "com.android.sms",
        "com.google.android.apps.messaging", "com.miui.mms", "com.miui.sms",
        "com.coloros.mms", "com.oppo.mms", "com.oneplus.mms",
        "com.vivo.mms", "com.huawei.mms", "com.honor.mms",
        "com.samsung.android.messaging", "com.meizu.mms"
    )

    /** 只对系统默认短信 App（或已知系统短信包名）开启通知直入库，第三方快递 App 一律不走。 */
    private fun isSystemSmsApp(context: Context, pkg: String): Boolean {
        if (pkg.isBlank()) return false
        val def = runCatching { Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull()
        return pkg == def || pkg in SYSTEM_SMS_PACKAGES
    }

    /**
     * 系统短信通知的严格自动入库：复用 [SmsIntake.parse]（与 SmsReceiver 同一判定），
     * 仅「取件类 + 识别出取件码 + 不命中忽略词」才接管，返回 true 表示不再生成草稿。
     * 去重由 [com.example.memonow.data.CardRepository.addFromSms] 的 Room 查重保证；
     * 入库成功后同样登记 [SmsIntake.markHandled]，防止广播正常投递的机型再重复处理。
     */
    private fun tryAutoAddSmsNotification(full: String, label: String): Boolean {
        if (SmsIntake.parse(full) == null) return false
        val app = applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = EntryPointAccessors
                    .fromApplication(app, SmsReceiverEntryPoint::class.java)
                    .cardRepository()
                val card = repo.addFromSms(full)
                if (card != null) {
                    SmsIntake.markHandled(full, card.fields["取件码"].orEmpty())
                    DraftNotifier.notifySmsAdded(app, card)
                }
            } catch (_: Throwable) {
                // 静默降级：写库异常时退回草稿，不打扰用户
                val result = DraftRecognizer.fromText(full)
                val draft = CapturedItem(source = label, pkg = "", text = full).copy(
                    state = if (result.usable) DraftState.READY else DraftState.SKIPPED,
                    kind = result.kind, fields = result.fields, note = result.reason
                )
                NotificationInbox.add(draft)
                if (draft.state == DraftState.READY) DraftNotifier.notify(app, draft)
            }
        }
        return true
    }

    /**
     * 把一条通知里所有可能承载正文的 extras 通道都读出来，交给 [NotificationText] 合并。
     * 顺序按「信息量从大到小」排，方便合并时保留最完整的那份。
     */
    @Suppress("DEPRECATION")
    private fun collectText(n: Notification, e: Bundle): List<String> {
        val parts = mutableListOf<String>()

        fun charSeq(key: String) = e.getCharSequence(key)?.toString().orEmpty()

        // 1) 常规单段正文（BigTextStyle 展开正文优先于折叠摘要）
        parts += charSeq(Notification.EXTRA_BIG_TEXT)
        parts += charSeq(Notification.EXTRA_TEXT)
        // 部分 ROM / 短信 App 直接用裸 key 而不是 Notification.EXTRA_* 常量，补一路兜底
        parts += charSeq("android.text")
        parts += charSeq(Notification.EXTRA_TITLE)
        parts += charSeq(Notification.EXTRA_SUB_TEXT)
        parts += charSeq(Notification.EXTRA_INFO_TEXT)
        parts += charSeq(Notification.EXTRA_SUMMARY_TEXT)
        n.tickerText?.toString()?.let { parts += it }

        // 2) InboxStyle：多行文本（很多通知把逐条内容放在这里）
        for (key in listOf(Notification.EXTRA_TEXT_LINES, "android.textLines")) {
            e.getCharSequenceArray(key)?.forEach { parts += it.toString() }
        }

        // 3) MessagingStyle：短信 / IM 通知的正文在 EXTRA_MESSAGES 的 Bundle 数组里，
        //    每个 Message 的正文 key 是 "text"（Notification.MessagingStyle.Message.KEY_TEXT）。
        //    API 33+ 用带类型重载，旧版沿用无类型重载；额外补裸 key "android.messages"。
        for (key in listOf(Notification.EXTRA_MESSAGES, Notification.EXTRA_HISTORIC_MESSAGES, "android.messages")) {
            val arr = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    e.getParcelableArray(key, Bundle::class.java)
                } else {
                    e.getParcelableArray(key)
                }
            }.getOrNull() ?: continue
            for (p in arr) {
                val b = p as? Bundle ?: continue
                // 只取正文 "text"；sender 是发件人号码，混进来只会干扰识别
                parts += b.getCharSequence("text")?.toString().orEmpty()
            }
        }
        return parts
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {}

    private fun appLabel(pkg: String): String = runCatching {
        val pm = packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)

    companion object {
        /**
         * 服务与系统的**真实连接状态**，由 onListenerConnected / onListenerDisconnected 维护。
         * 与 [isEnabled] 的区别：后者只读「设置里开关是否开着」，覆盖安装后常出现「开关开着
         * 但服务假死、实际没连上」——本字段才能反映服务是否真在接收通知。进程重启会归零，
         * 重新连上后由系统回调置 true，因此不会长期误报。
         */
        @Volatile
        var connected: Boolean = false
            private set

        /**
         * 请求系统重新绑定监听服务。用于修复「开关开着但服务假死」：覆盖安装 / 系统回收后，
         * 开关状态没变但服务连接已断，调这个让系统重连。部分国产 ROM 不保证成功，
         * 因此 UI 同时保留「前往通知使用权」让用户手动关开作为兜底。
         */
        fun rebind(ctx: Context) {
            runCatching {
                NotificationListenerService.requestRebind(
                    ComponentName(ctx.applicationContext, NotificationListener::class.java)
                )
            }
        }

        /**
         * 组件翻转（disable → enable）强制系统重新枚举并重绑监听服务——parcel 的「杀招」。
         *
         * 纯 requestRebind 在部分国产 ROM 上不生效；把组件短暂停用再启用（DONT_KILL_APP
         * 保证不杀进程），系统会重新走一遍监听器注册流程，可救回多数「开关开着却假死」。
         * 仅当通知使用权仍开启时调用，尊重用户主动关闭的选择。
         */
        fun toggleComponent(ctx: Context) {
            if (!isEnabled(ctx)) return
            runCatching {
                val cn = ComponentName(ctx.applicationContext, NotificationListener::class.java)
                val pm = ctx.applicationContext.packageManager
                pm.setComponentEnabledSetting(
                    cn, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP
                )
                pm.setComponentEnabledSetting(
                    cn, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP
                )
            }
        }

        /**
         * 排一个 15 分钟周期的健康自检（WorkManager），进程被杀、系统重启后仍会保留。
         * 任务体见 [ListenerHealthWorker]：检查开关开着却没连上时，翻转组件 + 重绑自救。
         * 用 KEEP：已排过就不重复排，避免每次连接都新建任务。
         */
        fun scheduleHealthCheck(ctx: Context) {
            runCatching {
                val req = PeriodicWorkRequestBuilder<ListenerHealthWorker>(15, TimeUnit.MINUTES).build()
                WorkManager.getInstance(ctx.applicationContext).enqueueUniquePeriodicWork(
                    "listener-health-check", ExistingPeriodicWorkPolicy.KEEP, req
                )
            }
        }

        /**
         * 用户是否已授予通知读取权限。
         * 直接读系统 enabled_notification_listeners（值为 "包名/组件名:包名/组件名"），
         * 不依赖各版本 androidx.core 中不一致的兼容方法。
         */
        fun isEnabled(ctx: Context): Boolean = runCatching {
            val flat = Settings.Secure.getString(
                ctx.contentResolver, "enabled_notification_listeners"
            ).orEmpty()
            flat.split(':').any { entry ->
                entry.substringBefore('/', entry).equals(ctx.packageName, ignoreCase = true)
            }
        }.getOrDefault(false)
    }
}
