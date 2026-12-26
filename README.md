# IconHelper（图标助手）

面向 **HyperOS 4** 的安卓端 iOS 图标管理与 MTZ 主题打包助手，界面基于 [compose-miuix-ui/miuix](https://github.com/compose-miuix-ui/miuix) Liquid Glass 液态玻璃组件库构建。

## 主要功能

- **自动识别本机应用与系统映射**
  - 自动扫描桌面可见的第三方应用与常见系统应用（含 HyperOS 常见系统包名）。
  - 内置常见系统应用与热门应用的 App Store 映射规则，并核验写入 18 个官方 Apple 系统应用 `trackId`。
- **icon.yukonga.top 同源图标获取**
  - 复刻 [HQ-ICON](https://github.com/YuKongA/HQ-ICON) 机制：仅限 iOS、**CN 国区优先**（无匹配或低置信度时自动回退 US/HK/TW/JP），直取 **1024px 官方圆角 PNG** 并自动重命名为包名。
  - 扫描后自动补齐明显匹配（可在「主题 → 抓取与识别策略」关闭），低置信度或安卓独有软件自动归入「争议」页。
- **特殊系统图标适配工作室（4 项）**
  - 内置参考主题原版浅/深色素材：动态**日历**（`fancy_icons` 实时星期与数字 + `BackEaseOut` 回弹）、动态**时钟**（原版全出血表盘 + 独立指针层 60fps 实时旋转）、**应用商店**（`App Store` 图标）与**设置**（`iOS 齿轮` 图标），均支持 `#__darkmode` 深浅色自动切换。
- **真 CN 优先与本地视觉图标相似度重排**
  - 独立 `/cn/search` 路径 + `Accept-Language: zh-CN` 与 403/429 重试回退，防止静默滑向港区；跨区排序 CN 优先加权。
  - 括号去噪（如 `中国移动（手机营业厅）` 准确识别为 `中国移动`）与子产品后缀降权；并行对比本机图标 **HSV 直方图 + 16×16 结构亮度 + 边缘主色**，按 `文本 65% + 视觉 35%` 重排。
- **本地图标「macOS27 风格」高光 + 无缝底板兜底**
  - 对于无对应 iOS 版的应用，支持一键提取本机原图标（自适应图标全出血提取 + 边缘众数色压平），套用 **HQ-ICON 同款官方 squircle 圆角** 与 [Genlue/IconForge](https://github.com/Genlue/IconForge) 默认 **`macOS27 风格`** 线性空间边缘柔光算法（`rim=1.0`, `top=0.8`, `bottom=0.6`, `top_decay=25.0`, `bottom_decay=10.0`），输出 1024×1024 PNG。
- **本地像素级牛皮藓识别 + 手动标注持久化**
  - 离线分析图标四角贴纸、营销色块、底部活动横幅与边缘密度异常。
  - 支持在详情页或审查页手动标注「牛皮藓 / 干净 / 自动判断」并记录备注，持久化保留。
- **争议软件管理、本地图片替换与应用名/包名别名**
  - 集中展示无直接对应或低置信度的应用，提供替代候选（点即应用）、关键词/链接/ID 搜索、本地图片替换（可选官方圆角裁切）和本机高光圆角处理。
  - 支持自定义 **App Store 搜索别名** 与 **MTZ 多包名别名**（逗号分隔，导出时同步生成对应 `<pkg>.png`）。
- **HyperOS 4 `.mtz` 导入 / 管理 / 锁定保留 / 导出**
  - 支持导入已有 `.mtz`、单图标替换与移除、**「锁定为不动」**（导入或批量更新时严格保留不被覆盖）。
  - 导出符合 HyperOS 4 结构的纯图标包 `.mtz`（`description.xml` `uiVersion=120` / `miuiAdapterVersion=18.0`、`plugin_config.xml`、内层 `icons` ZIP 含 `transform_config.xml` 与 `res/drawable-xxhdpi/<pkg>.png`，以及自动生成的预览图）。

## 界面特性

- **Miuix Liquid Glass (`0.9.5-rc03`)**：悬浮液态玻璃底栏（`GlassNavigationBar`）、渐进毛玻璃顶栏（`GlassTopAppBar`）、`GlassSegmentedTabRow`、`GlassCard`、`GlassTextField`、`GlassBottomSheet`、`GlassDialog`。
- 支持跟随系统、浅色、深色与 Monet 动态取色。
- 自定义自适应矢量应用图标。

## 环境要求与构建

- **Android**：`minSdk 33`（Android 13+，用于 `miuix-blur` / `miuix-glass` 实时 AGSL 玻璃着色器；适配 HyperOS 4 与 Android 15 模拟器）。
- **构建**：JDK 17、Gradle 9.9.4、Android SDK (`android-37.2` / `build-tools 37.0.0`)。

```bash
gradle :app:assembleDebug
```

## 致谢

- [compose-miuix-ui/miuix](https://github.com/compose-miuix-ui/miuix)
- [YuKongA/HQ-ICON](https://github.com/YuKongA/HQ-ICON)（`icon.yukonga.top`）
- [Genlue/IconForge](https://github.com/Genlue/IconForge)（`macOS27 风格` 边缘柔光算法）
