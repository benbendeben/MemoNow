package com.example.memonow.intake

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.example.memonow.data.CardRepository
import com.example.memonow.data.PrivacyPrefs
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Hilt 在 BroadcastReceiver 里不走 @AndroidEntryPoint 注入，用应用级 EntryPoint 取仓库。 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface SmsReceiverEntryPoint {
    fun cardRepository(): CardRepository
}

/**
 * 短信实时识别（新短信到达即在本机解析入库）。
 *
 * 设计要点：
 *  - 只申请 RECEIVE_SMS，**不读历史短信库**（无 READ_SMS），广播的 pdus 里就是完整正文；
 *  - 不启常驻前台服务：用 [goAsync] 在 IO 协程里解析并直接写 Room，后台被杀时更稳；
 *  - 解析统一走现有 [TextParser]（16 类语义引擎 + 假码防护），不引入第二套宽松正则；
 *  - 只有取件类直接入库，通知栏 / OCR 仍走草稿确认；
 *  - 权限被拒、数据库异常、解析失败一律静默退回现有通知栏链路，不打扰用户。
 */
class SmsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        // 【合规 · 勿回退】用户首次启动主动同意《隐私政策》之前，不读取、不解析任何短信正文。
        // SmsReceiver 是静态注册广播，权限一旦授予系统会自动投递，必须在入口显式拦截。
        if (!PrivacyPrefs.hasAgreed(context)) return
        val messages = runCatching { Telephony.Sms.Intents.getMessagesFromIntent(intent) }
            .getOrNull()?.filterNotNull().orEmpty()
        if (messages.isEmpty()) return

        // 长短信会被拆成多条 pdu：按发件人分组、按到达顺序拼成完整正文
        val bodies = LinkedHashMap<String, StringBuilder>()
        for (m in messages) {
            val body = m.messageBody.orEmpty()
            if (body.isBlank()) continue
            bodies.getOrPut(m.originatingAddress.orEmpty()) { StringBuilder() }.append(body)
        }
        if (bodies.isEmpty()) return

        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = EntryPointAccessors
                    .fromApplication(app, SmsReceiverEntryPoint::class.java)
                    .cardRepository()
                for (body in bodies.values) {
                    val text = body.toString()
                    val card = repo.addFromSms(text) ?: continue
                    // 同一条短信的通知栏副本不必再生成草稿
                    SmsIntake.markHandled(text, card.fields["取件码"].orEmpty())
                    DraftNotifier.notifySmsAdded(app, card)
                }
            } catch (_: Throwable) {
                // 静默降级：权限/数据库/解析异常都不影响用户，通知栏链路仍在
            } finally {
                pending.finish()
            }
        }
    }
}
