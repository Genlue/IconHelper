package com.iconhelper.app.data

/**
 * Built-in mapping dictionary for common HyperOS/Android system apps and China apps
 * whose iOS App Store name or region differs from the Android launcher label.
 */
data class SystemAliasRule(
    val searchTerm: String,
    val preferredCountry: String = "cn",
    val fallbackTerm: String? = null,
    val preferredTrackId: Long? = null,
    val disputedHint: String? = null,
    val suggestedTerms: List<String> = emptyList(),
)

object SystemAppAliases {

    /** Package-name exact rules (highest priority). */
    private val packageRules: Map<String, SystemAliasRule> = mapOf(
        // HyperOS / Android common desktop system apps -> Apple iOS counterparts
        "com.android.settings" to SystemAliasRule("设置", "us", "Apple Settings", preferredTrackId = null, suggestedTerms = listOf("Settings", "快捷指令")),
        "com.xiaomi.misettings" to SystemAliasRule("屏幕使用时间", "cn", "Settings", suggestedTerms = listOf("设置", "Apple Support")),
        "com.android.camera" to SystemAliasRule("相机", "us", "Camera", suggestedTerms = listOf("Halide", "ProCamera", "Blackmagic Camera")),
        "com.miui.gallery" to SystemAliasRule("Apple Photos", "us", "照片", suggestedTerms = listOf("Google Photos", "照片")),
        "com.android.calendar" to SystemAliasRule("Calendar", "us", "日历", preferredTrackId = 1108185179, suggestedTerms = listOf("Calendar", "Fantastical")),
        "com.android.deskclock" to SystemAliasRule("Clock", "us", "时钟", preferredTrackId = 1584215688, suggestedTerms = listOf("Clock", "番茄钟")),
        "com.miui.weather2" to SystemAliasRule("Weather", "us", "天气", preferredTrackId = 1069513131, suggestedTerms = listOf("彩云天气", "墨迹天气")),
        "com.miui.calculator" to SystemAliasRule("Calculator", "us", "计算器", preferredTrackId = 1069511488, suggestedTerms = listOf("Calculator", "PCalc")),
        "com.android.contacts" to SystemAliasRule("Contacts", "us", "通讯录", preferredTrackId = 1069512615, suggestedTerms = listOf("电话", "通讯录")),
        "com.android.contacts.activities.TwelveKeyDialer" to SystemAliasRule("FaceTime", "us", "电话", preferredTrackId = 1110145091, suggestedTerms = listOf("电话", "FaceTime")),
        "com.android.dialer" to SystemAliasRule("FaceTime", "us", "电话", preferredTrackId = 1110145091, suggestedTerms = listOf("FaceTime")),
        "com.android.phone" to SystemAliasRule("FaceTime", "us", "电话", preferredTrackId = 1110145091, suggestedTerms = listOf("电话", "Contacts")),
        "com.android.incallui" to SystemAliasRule("FaceTime", "us", "电话", preferredTrackId = 1110145091, suggestedTerms = listOf("FaceTime", "电话")),
        "com.android.server.telecom" to SystemAliasRule("FaceTime", "us", "电话", preferredTrackId = 1110145091, suggestedTerms = listOf("FaceTime", "电话")),
        "com.android.mms" to SystemAliasRule("Apple Messages", "us", "信息", suggestedTerms = listOf("短信", "iMessage")),
        "com.android.browser" to SystemAliasRule("Safari", "us", "浏览器", suggestedTerms = listOf("Microsoft Edge", "Chrome", "夸克")),
        "com.android.fileexplorer" to SystemAliasRule("Files", "us", "文件", preferredTrackId = 1232058109, suggestedTerms = listOf("Documents", "FE File Explorer")),
        "com.android.documentsui" to SystemAliasRule("Files", "us", "文件", preferredTrackId = 1232058109, suggestedTerms = listOf("Documents", "FE File Explorer")),
        "com.google.android.documentsui" to SystemAliasRule("Files", "us", "文件", preferredTrackId = 1232058109, suggestedTerms = listOf("Documents", "FE File Explorer")),
        "com.miui.notes" to SystemAliasRule("Notes", "us", "备忘录", preferredTrackId = 1110145109, suggestedTerms = listOf("Notion", "Bear")),
        "com.android.soundrecorder" to SystemAliasRule("Voice Memos", "us", "语音备忘录", preferredTrackId = 1069512134, suggestedTerms = listOf("录音机")),
        "com.miui.screenrecorder" to SystemAliasRule("Screen Recorder", "us", "录屏", suggestedTerms = listOf("录屏")),
        "com.miui.compass" to SystemAliasRule("Compass", "us", "指南针", preferredTrackId = 1067456176, suggestedTerms = listOf("指南针")),
        "com.xiaomi.market" to SystemAliasRule("Apple Store", "us", "App Store", preferredTrackId = 375380948, suggestedTerms = listOf("TestFlight", "Apple Support")),
        "com.android.thememanager" to SystemAliasRule("App Store", "us", "壁纸", preferredTrackId = 375380948, suggestedTerms = listOf("Vellum", "Widgetsmith", "Wallpaper")),
        "com.miui.securitycenter" to SystemAliasRule("Apple Support", "us", "支持", preferredTrackId = 1130498044, suggestedTerms = listOf("Apple Support", "Shortcuts")),
        "com.miui.cleanmaster" to SystemAliasRule("Files", "us", "清理", preferredTrackId = 1232058109, suggestedTerms = listOf("清理", "Files")),
        "com.xiaomi.scanner" to SystemAliasRule("Magnifier", "us", "扫一扫", suggestedTerms = listOf("扫描全能王", "QR")),
        "com.duokan.phone.remotecontroller" to SystemAliasRule("Apple TV Remote", "us", "米家", suggestedTerms = listOf("米家", "Apple TV")),
        "com.miui.fm" to SystemAliasRule("Apple Podcasts", "us", "播客", preferredTrackId = 525463029, suggestedTerms = listOf("小宇宙", "喜马拉雅")),
        "com.miui.video" to SystemAliasRule("Apple TV", "us", "视频", preferredTrackId = 1174078549, suggestedTerms = listOf("爱奇艺", "腾讯视频", "哔哩哔哩")),
        "com.miui.player" to SystemAliasRule("Apple Music", "us", "音乐", preferredTrackId = 1108187390, suggestedTerms = listOf("QQ音乐", "网易云音乐")),
        "com.miui.voiceassist" to SystemAliasRule("Shortcuts", "us", "快捷指令", preferredTrackId = 1462947752, suggestedTerms = listOf("ChatGPT", "豆包", "Siri")),
        "com.miui.passwords" to SystemAliasRule("Apple Passwords", "us", "密码", suggestedTerms = listOf("1Password", "Bitwarden")),
        "com.mi.health" to SystemAliasRule("Apple Fitness", "us", "小米运动健康", suggestedTerms = listOf("Health", "小米运动健康")),
        "com.miui.home" to SystemAliasRule("Home", "us", "家庭", preferredTrackId = 1462947752, suggestedTerms = listOf("Shortcuts")),
        "com.xiaomi.smarthome" to SystemAliasRule("米家", "cn", "Home"),
        "com.xiaomi.shop" to SystemAliasRule("小米商城", "cn"),
        "com.xiaomi.youpin" to SystemAliasRule("小米有品", "cn"),
        "com.xiaomi.vipaccount" to SystemAliasRule("小米社区", "cn", disputedHint = "iOS 端无官方完整对应版，可选择小米商城或米家替代"),
        "com.xiaomi.finddevice" to SystemAliasRule("Find My", "us", "查找", preferredTrackId = 1514844621),
        "com.android.vending" to SystemAliasRule("App Store", "us", "TestFlight", disputedHint = "Google Play 为安卓独有商店，建议使用 App Store 或 TestFlight"),
        "com.android.email" to SystemAliasRule("Mail", "us", "邮件", preferredTrackId = 1108187098, suggestedTerms = listOf("Spark", "QQ邮箱", "Outlook")),
        "com.miui.bugreport" to SystemAliasRule("Feedback", "us", "Apple Support", disputedHint = "系统反馈应用无 iOS 同名版"),
        "com.miui.huanji" to SystemAliasRule("Move to iOS", "us", "转移到 iOS", suggestedTerms = listOf("隔空投送", "AirDrop")),
        "com.android.stk" to SystemAliasRule("Cellular", "us", "SIM", disputedHint = "SIM 卡工具为安卓系统组件"),
        "com.android.providers.downloads.ui" to SystemAliasRule("Files", "us", "下载", preferredTrackId = 1232058109, suggestedTerms = listOf("Files", "Documents")),

        // Popular CN apps where exact search term boosts accuracy
        "com.tencent.mm" to SystemAliasRule("微信", "cn", "WeChat", preferredTrackId = 414478124),
        "com.tencent.mobileqq" to SystemAliasRule("QQ", "cn", preferredTrackId = 444934666),
        "com.eg.android.AlipayGphone" to SystemAliasRule("支付宝", "cn", "Alipay", preferredTrackId = 333206289),
        "com.taobao.taobao" to SystemAliasRule("淘宝", "cn", "Taobao", preferredTrackId = 387682726),
        "com.jingdong.app.mall" to SystemAliasRule("京东", "cn", "JD", preferredTrackId = 414245413),
        "com.xunmeng.pinduoduo" to SystemAliasRule("拼多多", "cn"),
        "com.xingin.xhs" to SystemAliasRule("小红书", "cn", "REDnote"),
        "com.ss.android.ugc.aweme" to SystemAliasRule("抖音", "cn", preferredTrackId = 1142110895),
        "tv.danmaku.bili" to SystemAliasRule("哔哩哔哩", "cn", "bilibili", preferredTrackId = 736536022),
        "com.netease.cloudmusic" to SystemAliasRule("网易云音乐", "cn", preferredTrackId = 590338362),
        "com.tencent.qqmusic" to SystemAliasRule("QQ音乐", "cn", preferredTrackId = 414603431),
        "com.autonavi.minimap" to SystemAliasRule("高德地图", "cn", preferredTrackId = 461703208),
        "com.baidu.BaiduMap" to SystemAliasRule("百度地图", "cn"),
        "com.sankuai.meituan" to SystemAliasRule("美团", "cn"),
        "me.ele" to SystemAliasRule("饿了么", "cn"),
        "com.sina.weibo" to SystemAliasRule("微博", "cn"),
        "com.zhihu.android" to SystemAliasRule("知乎", "cn"),
        "com.douban.frodo" to SystemAliasRule("豆瓣", "cn"),
        "com.dianping.v1" to SystemAliasRule("大众点评", "cn"),
        "ctrip.android.view" to SystemAliasRule("携程旅行", "cn"),
        "com.Qunar" to SystemAliasRule("去哪儿旅行", "cn"),
        "com.MobileTicket" to SystemAliasRule("铁路12306", "cn"),
        "com.dragon.read" to SystemAliasRule("番茄免费小说", "cn"),
        "com.tencent.weread" to SystemAliasRule("微信读书", "cn"),
        "com.snda.wifilocating" to SystemAliasRule("WiFi万能钥匙", "cn"),
        "com.quark.browser" to SystemAliasRule("夸克", "cn"),
        "com.UCMobile" to SystemAliasRule("UC浏览器", "cn"),
        "com.microsoft.emmx" to SystemAliasRule("Microsoft Edge", "cn", "Edge"),
        "com.android.chrome" to SystemAliasRule("Google Chrome", "us", "Chrome"),
        "org.telegram.messenger" to SystemAliasRule("Telegram", "us"),
        "com.twitter.android" to SystemAliasRule("X", "us", "Twitter"),
        "com.google.android.youtube" to SystemAliasRule("YouTube", "us"),
        "com.spotify.music" to SystemAliasRule("Spotify", "us"),
        "com.instagram.android" to SystemAliasRule("Instagram", "us"),
        "com.openai.chatgpt" to SystemAliasRule("ChatGPT", "us"),
        "com.larus.nova" to SystemAliasRule("豆包", "cn"),
        "com.deepseek.chat" to SystemAliasRule("DeepSeek", "cn"),

        // Famous Android-only / disputed apps
        "com.coolapk.market" to SystemAliasRule(
            searchTerm = "酷安",
            preferredCountry = "cn",
            disputedHint = "酷安无官方 iOS 客户端（建议手动选择相似社区图标或本地替换）",
            suggestedTerms = listOf("少数派", "V2EX", "App Store", "GitHub"),
        ),
        "bin.mt.plus" to SystemAliasRule(
            searchTerm = "Files",
            preferredCountry = "us",
            disputedHint = "MT管理器为安卓独有工具",
            suggestedTerms = listOf("Apple Files", "Documents", "Working Copy", "Termius"),
        ),
        "bin.mt.plus.canary" to SystemAliasRule(
            searchTerm = "Files",
            preferredCountry = "us",
            disputedHint = "MT管理器测试版为安卓独有工具",
            suggestedTerms = listOf("Apple Files", "Documents", "Termius"),
        ),
        "moe.shizuku.privileged.api" to SystemAliasRule(
            searchTerm = "Shortcuts",
            preferredCountry = "us",
            disputedHint = "Shizuku 为安卓权限框架，无 iOS 版本",
            suggestedTerms = listOf("Shortcuts", "TestFlight", "Developer"),
        ),
        "com.topjohnwu.magisk" to SystemAliasRule(
            searchTerm = "Developer",
            preferredCountry = "us",
            disputedHint = "Magisk 为安卓 Root 工具，无 iOS 版本",
            suggestedTerms = listOf("Developer", "TestFlight", "Shortcuts"),
        ),
        "com.github.kr328.clash" to SystemAliasRule(
            searchTerm = "Shadowrocket",
            preferredCountry = "us",
            disputedHint = "Clash for Android 无官方 iOS 同名包，可选择同类代理工具图标",
            suggestedTerms = listOf("Shadowrocket", "Stash", "Surge", "Quantumult X"),
        ),
        "com.follow.clash" to SystemAliasRule(
            searchTerm = "Stash",
            preferredCountry = "us",
            disputedHint = "FlClash 为跨平台代理客户端，iOS 可选同类图标",
            suggestedTerms = listOf("Stash", "Shadowrocket", "Surge"),
        ),
        "io.github.vvb2060.mahoshojo" to SystemAliasRule(
            searchTerm = "Developer",
            preferredCountry = "us",
            disputedHint = "安卓检测工具，无 iOS 对应版本",
            suggestedTerms = listOf("Developer", "Apple Support"),
        ),
    )

    /** Label-based rules for generic system apps when OEM package name varies. */
    private val labelRules: Map<String, SystemAliasRule> = mapOf(
        "设置" to SystemAliasRule("Settings", "us"),
        "相机" to SystemAliasRule("Camera", "us"),
        "相册" to SystemAliasRule("Apple Photos", "us"),
        "图库" to SystemAliasRule("Apple Photos", "us"),
        "照片" to SystemAliasRule("Apple Photos", "us"),
        "日历" to SystemAliasRule("Calendar", "us", preferredTrackId = 1108185179),
        "时钟" to SystemAliasRule("Clock", "us", preferredTrackId = 1584215688),
        "天气" to SystemAliasRule("Weather", "us", preferredTrackId = 1069513131),
        "计算器" to SystemAliasRule("Calculator", "us", preferredTrackId = 1069511488),
        "电话" to SystemAliasRule("FaceTime", "us", preferredTrackId = 1110145091),
        "拨号" to SystemAliasRule("FaceTime", "us", preferredTrackId = 1110145091),
        "联系人" to SystemAliasRule("Contacts", "us", preferredTrackId = 1069512615),
        "通讯录" to SystemAliasRule("Contacts", "us", preferredTrackId = 1069512615),
        "短信" to SystemAliasRule("Apple Messages", "us"),
        "信息" to SystemAliasRule("Apple Messages", "us"),
        "浏览器" to SystemAliasRule("Safari", "us"),
        "文件管理" to SystemAliasRule("Files", "us", preferredTrackId = 1232058109),
        "文件" to SystemAliasRule("Files", "us", preferredTrackId = 1232058109),
        "笔记" to SystemAliasRule("Notes", "us", preferredTrackId = 1110145109),
        "备忘录" to SystemAliasRule("Notes", "us", preferredTrackId = 1110145109),
        "便签" to SystemAliasRule("Notes", "us", preferredTrackId = 1110145109),
        "录音机" to SystemAliasRule("Voice Memos", "us", preferredTrackId = 1069512134),
        "指南针" to SystemAliasRule("Compass", "us", preferredTrackId = 1067456176),
        "音乐" to SystemAliasRule("Apple Music", "us", preferredTrackId = 1108187390),
        "视频" to SystemAliasRule("Apple TV", "us", preferredTrackId = 1174078549),
        "电子邮件" to SystemAliasRule("Mail", "us", preferredTrackId = 1108187098),
        "邮件" to SystemAliasRule("Mail", "us", preferredTrackId = 1108187098),
        "应用商店" to SystemAliasRule("Apple Store", "us", preferredTrackId = 375380948),
        "主题壁纸" to SystemAliasRule("Wallpaper", "us"),
        "主题商店" to SystemAliasRule("Apple Store", "us", preferredTrackId = 375380948),
        "手机管家" to SystemAliasRule("Apple Support", "us", preferredTrackId = 1130498044),
        "安全中心" to SystemAliasRule("Apple Support", "us", preferredTrackId = 1130498044),
        "下载管理" to SystemAliasRule("Files", "us", preferredTrackId = 1232058109),
    )

    fun ruleFor(packageName: String, appName: String): SystemAliasRule? {
        packageRules[packageName]?.let { return it }
        val normalized = appName.trim()
        return labelRules[normalized]
    }

    fun resolveSearchTerm(packageName: String, appName: String): String {
        return ruleFor(packageName, appName)?.searchTerm ?: appName.trim()
    }

    fun presetAliasFor(packageName: String, appName: String): String? {
        val rule = ruleFor(packageName, appName) ?: return null
        return if (rule.searchTerm.equals(appName.trim(), ignoreCase = true)) null else rule.searchTerm
    }

    fun isKnownDisputed(packageName: String, appName: String): Boolean {
        return ruleFor(packageName, appName)?.disputedHint != null
    }

    fun allBuiltInEntries(): List<Pair<String, SystemAliasRule>> {
        return packageRules.entries.map { it.key to it.value }
    }

    /**
     * Default theme export aliases matching the reference MTZ (`遇见ios27Genlue自改10.9/icons`).
     * E.g. HyperOS Dialer (`TwelveKeyDialer`) also mirrors its icon to `incallui`, `phone`, `telecom`.
     */
    val defaultExportAliases: Map<String, List<String>> = mapOf(
        "com.android.contacts.activities.TwelveKeyDialer" to listOf(
            "com.android.incallui",
            "com.android.phone",
            "com.android.server.telecom",
        ),
    )

    private val builtinFallbackMap: Map<String, List<String>> = mapOf(
        "com.android.contacts.activities.TwelveKeyDialer" to listOf(
            "com.android.phone",
            "com.android.incallui",
            "com.android.server.telecom",
        ),
        "com.android.dialer" to listOf(
            "com.android.contacts.activities.TwelveKeyDialer",
            "com.android.phone",
        ),
        "com.android.phone" to listOf(
            "com.android.contacts.activities.TwelveKeyDialer",
            "com.android.incallui",
        ),
        "com.android.incallui" to listOf(
            "com.android.contacts.activities.TwelveKeyDialer",
            "com.android.phone",
        ),
        "com.android.server.telecom" to listOf(
            "com.android.contacts.activities.TwelveKeyDialer",
            "com.android.phone",
        ),
        "com.xiaomi.market" to listOf("com.xiaomi.market.ui.DefaultLauncherIcon"),
    )

    fun builtinFallbackKeysFor(key: String): List<String> = builtinFallbackMap[key].orEmpty()

    private val friendlyNames: Map<String, String> = mapOf(
        "com.android.contacts.activities.TwelveKeyDialer" to "拨号 / 电话",
        "com.android.contacts" to "通讯录 / 联系人",
        "com.android.incallui" to "通话界面",
        "com.android.phone" to "电话服务",
        "com.android.server.telecom" to "电信服务",
        "com.android.settings" to "设置",
        "com.xiaomi.misettings" to "屏幕时间 / 设置",
        "com.android.camera" to "相机",
        "com.miui.gallery" to "相册 / 图库",
        "com.android.calendar" to "日历",
        "com.android.deskclock" to "时钟",
        "com.miui.weather2" to "天气",
        "com.miui.calculator" to "计算器",
        "com.android.mms" to "短信 / 信息",
        "com.android.browser" to "浏览器",
        "com.android.fileexplorer" to "文件管理",
        "com.miui.notes" to "笔记",
        "com.android.soundrecorder" to "录音机",
        "com.miui.screenrecorder" to "屏幕录制",
        "com.miui.securitycenter" to "手机管家",
        "com.miui.cleanmaster" to "垃圾清理",
        "com.android.thememanager" to "主题壁纸",
        "com.xiaomi.market" to "应用商店",
        "com.xiaomi.market.ui.DefaultLauncherIcon" to "应用商店",
        "com.miui.home" to "桌面",
        "com.miui.voiceassist" to "小爱同学",
        "com.miui.video" to "小米视频",
        "com.miui.player" to "小米音乐",
        "com.miui.fm" to "收音机",
        "com.miui.passwords" to "密码",
        "com.mi.health" to "小米运动健康",
        "com.xiaomi.smarthome" to "米家",
        "com.xiaomi.scanner" to "扫一扫",
        "com.xiaomi.finddevice" to "查找设备",
        "com.duokan.phone.remotecontroller" to "万能遥控",
        "com.tencent.mm" to "微信",
        "com.tencent.mobileqq" to "QQ",
        "com.eg.android.AlipayGphone" to "支付宝",
        "com.taobao.taobao" to "淘宝",
        "com.jingdong.app.mall" to "京东",
        "com.xunmeng.pinduoduo" to "拼多多",
        "com.xingin.xhs" to "小红书",
        "com.ss.android.ugc.aweme" to "抖音",
        "tv.danmaku.bili" to "哔哩哔哩",
        "com.netease.cloudmusic" to "网易云音乐",
        "com.tencent.qqmusic" to "QQ音乐",
        "com.autonavi.minimap" to "高德地图",
        "com.baidu.BaiduMap" to "百度地图",
        "com.sankuai.meituan" to "美团",
        "com.sina.weibo" to "微博",
        "com.zhihu.android" to "知乎",
        "com.coolapk.market" to "酷安",
    )

    fun friendlyLabelFor(key: String): String? {
        friendlyNames[key]?.let { return it }
        return packageRules[key]?.searchTerm
    }
}
