package com.example.memonow.ui.screens

import com.example.memonow.R
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.memonow.theme.LocalTicketPalette

/**
 * 「请我喝杯咖啡」纯打赏页（用爱发电）。
 *
 * 【设计决定 · 勿回退】这是纯本地静态页：收款码是随包内置的 PNG
 * （R.drawable.sponsor_wechat_qr），不联网、不申请任何权限、不集成支付 SDK、
 * 不收集任何信息、不解锁任何功能，与「所有功能全部免费开放，打赏不获得任何特权」一致。
 * 因此本页无需改动《隐私政策》、无需 POLICY_VERSION +1、无需重新征求同意，
 * 也不影响 AndroidManifest 中已移除的 INTERNET 权限（纯单机声明）。
 *
 * 图片放在 drawable-nodpi 而非 drawable：原图 1490×2030，若按默认 mdpi 基准在高密度屏
 * 上被放大数倍解码，单张 bitmap 内存会暴涨；nodpi 保持原尺寸解码，避免大图 OOM 风险。
 * PNG 为无损格式，保证二维码可扫（已用 QR 解码验证为微信经营收款码）。
 */
@Composable
fun SponsorScreen(onBack: () -> Unit = {}) {
    val palette = LocalTicketPalette.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 96.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // 顶部返回 + 标题（与「关于 暂记」「隐私政策」等次级页保持一致）
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) { Text("‹ 返回", fontSize = 15.sp) }
            Text(
                "请我喝杯咖啡",
                style = MaterialTheme.typography.titleLarge,
                color = palette.ink,
                modifier = Modifier.padding(start = 4.dp)
            )
        }

        Spacer(Modifier.height(22.dp))

        // 圆形图标：呼应参考版「托举爱心」，这里用咖啡杯贴合「请我喝杯咖啡」文案
        Box(
            modifier = Modifier
                .size(76.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                .border(1.dp, palette.line, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text("☕", fontSize = 32.sp)
        }

        Spacer(Modifier.height(18.dp))

        Text(
            "如果觉得好用，可以请我喝杯咖啡，随缘打赏。",
            style = MaterialTheme.typography.bodyLarge,
            color = palette.ink,
            textAlign = TextAlign.Center,
            lineHeight = 24.sp
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "所有功能全部免费开放，打赏不获得任何特权。",
            style = MaterialTheme.typography.bodySmall,
            color = palette.soft,
            textAlign = TextAlign.Center,
            lineHeight = 21.sp
        )

        Spacer(Modifier.height(22.dp))

        // 收款码卡片：整张图二海报作为本地静态图片展示，无任何网络加载
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(palette.paper)
                .border(1.dp, palette.line, RoundedCornerShape(20.dp))
                .padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(R.drawable.sponsor_wechat_qr),
                contentDescription = "微信收款二维码，可用微信扫一扫打赏",
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp)),
                contentScale = ContentScale.FillWidth
            )
        }

        Spacer(Modifier.height(22.dp))

        Text(
            "感谢每一位的支持♥️",
            style = MaterialTheme.typography.bodySmall,
            color = palette.soft,
            textAlign = TextAlign.Center
        )
    }
}
