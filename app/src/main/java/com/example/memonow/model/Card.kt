package com.example.memonow.model

/**
 * 时间类字段的精度。
 * - DATE：仅日期（到天），如还款日 / 日期。
 * - MINUTE：日期 + 时间，到分钟，如发车时间 / 起飞 / 场次 / 时间。
 * - SECONDS：日期 + 时间，到秒；保留该档位以兼容历史数据与格式化工具。
 */
enum class TimePrecision { DATE, MINUTE, SECONDS }

/**
 * 卡片类型：共 16 类，按「选择类型」页的 5 组顺序排列。
 * 顺序即分组顺序：取拿 / 出行 / 票务 / 约会 / 钱物，见 [Card.KIND_GROUPS]。
 */
enum class CardKind {
    PARCEL,      // 快递
    MEAL,        // 取餐
    QUEUE,       // 排队
    TRAIN,       // 乘车
    FLIGHT,      // 航班
    PARKING,     // 停车
    MOVIE,       // 电影
    CONCERT,     // 演唱会
    MATCH,       // 赛事
    REMINDER,    // 提醒
    CHECKIN,     // 签到
    DATE,        // 约会
    ANNIVERSARY, // 纪念日
    VACCINE,     // 疫苗
    SHOPPING,    // 购物
    CREDIT       // 信用卡还款
}

/** 卡片生命周期状态。 */
enum class CardStatus {
    PENDING,   // 待展示
    SHOWING,   // 正在展示
    DONE,      // 已完成
    SNOOZED    // 已延后
}

/** 展示模式：到点自动 / 现在就上 / 不上屏。 */
enum class ShowMode {
    AUTO,   // 到点自动
    NOW,    // 现在就上
    NONE    // 不上屏
}

/** 默认延后时长：15 分钟后重新上屏。 */
const val DEFAULT_SNOOZE_MS = 15 * 60 * 1000L

/**
 * 领域模型。各类型的专属字段放在 [fields] 里（键值对），
 * 便于用一张表容纳多种卡片，后续可平滑迁移为强类型子表。
 */
data class Card(
    val id: Long = 0,
    val kind: CardKind,
    val title: String,
    val fields: Map<String, String> = emptyMap(),
    val startAt: Long? = null,   // 开始/目标时间（毫秒）
    val endAt: Long? = null,     // 结束时间（毫秒，可空）
    val showMode: ShowMode = ShowMode.AUTO,
    // 字符串字面量与 theme 层默认主题 id 保持一致（model 层不依赖 Android/Compose，便于纯 JVM 回归）
    val themeId: String = "suzhi",
    val createdAt: Long = System.currentTimeMillis(),
    val done: Boolean = false,                    // 兼容旧字段，与 status == DONE 同步
    val status: CardStatus = CardStatus.PENDING,  // 生命周期状态
    val doneAt: Long? = null,                     // 完成时刻
    val snoozeUntil: Long? = null,                // 延后到何时重新上屏
    val today: Boolean = true,                    // 已废弃：三页归属改由 startAt 日期自动判断，见 CardScope.kt
    val pinned: Boolean = false                   // 是否上屏（锁屏/通知栏常驻），用户手动开关，持久化
) {
    companion object {
        // 各类型字段的中文标签，供 UI 与录入复用
        val FIELD_LABELS: Map<CardKind, List<String>> = mapOf(
            CardKind.PARCEL to listOf("取件码", "快递公司", "地址", "有效期"),
            CardKind.MEAL to listOf("店铺", "取餐号", "地址", "备注"),
            CardKind.QUEUE to listOf("事项", "当前号", "我的号", "等待"),
            CardKind.TRAIN to listOf("车次", "出发", "到达", "车厢", "座位", "发车时间", "检票口"),
            CardKind.FLIGHT to listOf("航班号", "出发", "到达", "起飞", "登机口", "座位"),
            CardKind.PARKING to listOf("车位/区域", "车牌", "入口", "出场时限"),
            CardKind.MOVIE to listOf("片名", "影院", "影厅", "场次", "座位"),
            CardKind.CONCERT to listOf("名称", "场馆", "时间", "座位", "票档"),
            CardKind.MATCH to listOf("对阵", "场馆", "时间", "座位"),
            CardKind.REMINDER to listOf("时间", "备注"),
            CardKind.CHECKIN to listOf("地点", "时间", "备注"),
            CardKind.DATE to listOf("对象", "地点", "时间", "备注"),
            CardKind.ANNIVERSARY to listOf("对象", "日期", "备注"),
            CardKind.VACCINE to listOf("剂次", "疫苗名", "接种点", "时间"),
            CardKind.SHOPPING to listOf("商品", "金额", "平台", "备注"),
            CardKind.CREDIT to listOf("银行", "金额", "还款日")
        )

        // 各类型的中文名，用于录入界面的类型选择
        val LABELS: Map<CardKind, String> = mapOf(
            CardKind.PARCEL to "快递",
            CardKind.MEAL to "取餐",
            CardKind.QUEUE to "排队",
            CardKind.TRAIN to "乘车",
            CardKind.FLIGHT to "航班",
            CardKind.PARKING to "停车",
            CardKind.MOVIE to "电影",
            CardKind.CONCERT to "演唱会",
            CardKind.MATCH to "赛事",
            CardKind.REMINDER to "提醒",
            CardKind.CHECKIN to "签到",
            CardKind.DATE to "约会",
            CardKind.ANNIVERSARY to "纪念日",
            CardKind.VACCINE to "疫苗",
            CardKind.SHOPPING to "购物",
            CardKind.CREDIT to "信用卡还款"
        )

        /** 右上角「待××」状态徽标。 */
        val PENDING_LABELS: Map<CardKind, String> = mapOf(
            CardKind.PARCEL to "待取件",
            CardKind.MEAL to "待取餐",
            CardKind.QUEUE to "待叫号",
            CardKind.TRAIN to "待上车",
            CardKind.FLIGHT to "待登机",
            CardKind.PARKING to "待取车",
            CardKind.MOVIE to "待入场",
            CardKind.CONCERT to "待入场",
            CardKind.MATCH to "待开赛",
            CardKind.REMINDER to "待提醒",
            CardKind.CHECKIN to "待签到",
            CardKind.DATE to "待赴约",
            CardKind.ANNIVERSARY to "待到来",
            CardKind.VACCINE to "待接种",
            CardKind.SHOPPING to "待收货",
            CardKind.CREDIT to "待还款"
        )

        /** 主按钮「完成」文案。 */
        val DONE_ACTIONS: Map<CardKind, String> = mapOf(
            CardKind.PARCEL to "已取这件",
            CardKind.MEAL to "已取餐",
            CardKind.QUEUE to "我已办理",
            CardKind.TRAIN to "我已上车",
            CardKind.FLIGHT to "我已登机",
            CardKind.PARKING to "我已取车",
            CardKind.MOVIE to "我已入场",
            CardKind.CONCERT to "我已入场",
            CardKind.MATCH to "我已入场",
            CardKind.REMINDER to "知道了",
            CardKind.CHECKIN to "我已签到",
            CardKind.DATE to "已完成",
            CardKind.ANNIVERSARY to "已度过",
            CardKind.VACCINE to "我已接种",
            CardKind.SHOPPING to "已收货",
            CardKind.CREDIT to "我已还款"
        )

        /** 完成后的状态词（左下角 / 已完成分区显示）。 */
        val DONE_STATES: Map<CardKind, String> = mapOf(
            CardKind.PARCEL to "已取件",
            CardKind.MEAL to "已取餐",
            CardKind.QUEUE to "已办理",
            CardKind.TRAIN to "已上车",
            CardKind.FLIGHT to "已登机",
            CardKind.PARKING to "已取车",
            CardKind.MOVIE to "已入场",
            CardKind.CONCERT to "已入场",
            CardKind.MATCH to "已入场",
            CardKind.REMINDER to "已处理",
            CardKind.CHECKIN to "已签到",
            CardKind.DATE to "已完成",
            CardKind.ANNIVERSARY to "已度过",
            CardKind.VACCINE to "已接种",
            CardKind.SHOPPING to "已收货",
            CardKind.CREDIT to "已还款"
        )

        /** 次要按钮「延后」文案。 */
        val SNOOZE_ACTIONS: Map<CardKind, String> = mapOf(
            CardKind.PARCEL to "延后展示",
            CardKind.MEAL to "稍后",
            CardKind.QUEUE to "稍后",
            CardKind.TRAIN to "延后展示",
            CardKind.FLIGHT to "稍后",
            CardKind.PARKING to "延后展示",
            CardKind.MOVIE to "延后展示",
            CardKind.CONCERT to "延后展示",
            CardKind.MATCH to "延后展示",
            CardKind.REMINDER to "稍后",
            CardKind.CHECKIN to "稍后",
            CardKind.DATE to "延后展示",
            CardKind.ANNIVERSARY to "延后展示",
            CardKind.VACCINE to "延后展示",
            CardKind.SHOPPING to "延后展示",
            CardKind.CREDIT to "延后展示"
        )

        /**
         * 「选择类型」页的 5 组分组与展示顺序。
         * 顺序：取拿 → 出行 → 票务 → 约会 → 钱物（用户指定）。
         * 新建页与关于页共用这一份定义，避免两处顺序漂移。
         */
        val KIND_GROUPS: List<Pair<String, List<CardKind>>> = listOf(
            "取拿" to listOf(CardKind.PARCEL, CardKind.MEAL, CardKind.QUEUE),
            "出行" to listOf(CardKind.TRAIN, CardKind.FLIGHT, CardKind.PARKING),
            "票务" to listOf(CardKind.MOVIE, CardKind.CONCERT, CardKind.MATCH),
            "约会" to listOf(CardKind.REMINDER, CardKind.CHECKIN, CardKind.DATE, CardKind.ANNIVERSARY, CardKind.VACCINE),
            "钱物" to listOf(CardKind.SHOPPING, CardKind.CREDIT)
        )

        /**
         * 安全解析历史 kind 名。旧版本库里可能存过已下线的类型名，
         * 直接 `CardKind.valueOf` 会抛异常导致整页读取失败；统一回落到「提醒」。
         */
        fun kindOf(name: String?): CardKind =
            runCatching { name?.let { CardKind.valueOf(it) } }.getOrNull() ?: CardKind.REMINDER

        fun pendingLabel(kind: CardKind) = PENDING_LABELS[kind] ?: "待展示"
        fun doneAction(kind: CardKind) = DONE_ACTIONS[kind] ?: "完成"
        fun doneState(kind: CardKind) = DONE_STATES[kind] ?: "已完成"
        fun snoozeAction(kind: CardKind) = SNOOZE_ACTIONS[kind] ?: "延后展示"

        /**
         * 哪些字段是「时间类」，以及精度。凡在此表中的字段，新建/修改页不再用纯文本输入，
         * 而是弹日期/时间选择器。注意：靠标签名匹配（同一标签如「时间」在多个类里都表示时间）。
         */
        val TIME_FIELD_PRECISION: Map<String, TimePrecision> = mapOf(
            "发车时间" to TimePrecision.MINUTE,
            "起飞" to TimePrecision.MINUTE,
            "有效期" to TimePrecision.MINUTE,
            "场次" to TimePrecision.MINUTE,
            "时间" to TimePrecision.MINUTE,
            "还款日" to TimePrecision.DATE,
            "日期" to TimePrecision.DATE
        )

        fun isTimeField(label: String): Boolean = label in TIME_FIELD_PRECISION
        fun timePrecision(label: String): TimePrecision? = TIME_FIELD_PRECISION[label]

        /**
         * 统一时间键清单（顺序即优先级），UI 展示 / 草稿确认 / 短信直入库共用同一套。
         * 覆盖「有效期 / 起飞 / 场次 / 发车时间」等此前漏掉的键，避免 startAt 为空。
         */
        val TIME_KEYS: List<String> = listOf(
            "发车时间", "起飞", "有效期", "场次", "时间", "还款日", "日期",
            "目标时间", "起始时间", "截止日", "出场时限"
        )

        /** 是否已在票券上作为时间字段展示（用于避免与 startAt 重复显示） */
        fun isDisplayTimeField(label: String): Boolean =
            label in TIME_KEYS || isTimeField(label)

        /** 按统一优先级取出第一个非空时间字段的键，无则返回 null */
        fun timeKeyOf(fields: Map<String, String>): String? =
            TIME_KEYS.firstOrNull { !fields[it].isNullOrBlank() }
                ?: fields.keys.firstOrNull { k ->
                    !fields[k].isNullOrBlank() && (
                        k.contains("时间") || k.contains("日期") || k.contains("日") ||
                            k.contains("限") || k.contains("起飞") || k.contains("场次")
                        )
                }

        /** 当前类型下第一个时间类字段（用于保存时推导 startAt），无则返回 null */
        fun timeFieldOf(kind: CardKind): String? =
            FIELD_LABELS[kind]?.firstOrNull { it in TIME_FIELD_PRECISION }

        /**
         * 16 类默认主题色：直接复用现有 18 套双字主题色 id，不新增主题、不改历史卡片已存 themeId。
         * 新建卡片按类别自动选色；编辑只改可编辑项，保留原主题，保证旧数据兼容。
         */
        val CATEGORY_THEME_IDS: Map<CardKind, String> = mapOf(
            CardKind.PARCEL to "yuebai",       // 秋色 · 牛皮纸包裹
            CardKind.MEAL to "maisui",         // 绯红 · 餐饮
            CardKind.QUEUE to "dingxiang",     // 宝蓝 · 叫号
            CardKind.TRAIN to "qingkong",      // 松绿 · 铁道
            CardKind.FLIGHT to "dianlan",      // 靛青 · 天空
            CardKind.PARKING to "suzhi",       // 墨色 · 停车
            CardKind.MOVIE to "yanhui",        // 黛紫 · 影院
            CardKind.CONCERT to "yama",        // 青莲 · 舞台
            CardKind.MATCH to "shizi",         // 绿沉 · 赛场
            CardKind.REMINDER to "zhuying",    // 棕绿 · 备忘
            CardKind.CHECKIN to "xinhuang",    // 樱红 · 签到
            CardKind.DATE to "ouhe",           // 绛紫 · 约会
            CardKind.ANNIVERSARY to "songyan", // 紫色 · 纪念日
            CardKind.VACCINE to "xuanye",      // 靛蓝 · 接种
            CardKind.SHOPPING to "hushi",      // 茶色 · 购物
            CardKind.CREDIT to "qiuxiang"      // 棕黑 · 还款
        )

        fun themeIdFor(kind: CardKind): String = CATEGORY_THEME_IDS[kind] ?: "suzhi"
    }
}
