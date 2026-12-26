# IconHelper（图标助手）

面向 **HyperOS 4** 的安卓端 iOS 图标管理与 MTZ 主题打包助手，界面基于 [compose-miuix-ui/miuix](https://github.com/compose-miuix-ui/miuix) Liquid Glass 液态玻璃组件库构建。

## 主要功能

- **多线程并行处理**
  - 批量抓取 App Store 图标支持 **2–10 线程并行**（默认 6 线程，可在「主题」页调节）+ OkHttp 连接池加速。
  - 本机圆角裁切生成、离线角标像素检测、MTZ 导出图片缩放均多线程并行执行，工作区 JSON 批量合并写入。
- **内置主题源替换（2,114 图标）**
  - 直接内嵌参考主题源（去重 WebP 压缩打包，仅 ~28 MB），当前版本统一采用 **浅色单色图标**（暂不启用深浅色双模切换）。
  - 在编辑器新增 **「内置源」** 页签，支持按包名、活动名、中文名检索并一键替换；在「处理」与「主题」页支持一键从内置源补齐缺失图标。
- **HyperOS 拨号与通讯录拆分适配**
  - 针对 HyperOS / MIUI 拨号与通讯录共用 `com.android.contacts` 的问题，自动将 **拨号（`com.android.contacts.activities.TwelveKeyDialer`）** 拆分为独立条目管理、独立加载真实活动图标。
  - 导出 MTZ 时自动补齐 `res/drawable-xxhdpi/com.android.contacts.activities.TwelveKeyDialer.png`、`com.android.incallui.png`、`com.android.phone.png`、`com.android.server.telecom.png`。
- **重新匹配**
  - 「应用」页顶部卡片新增 **「重新匹配」** 按钮（带确认弹窗），可对所有未锁定应用重新开始一次完整适配，保留已锁定与系统特殊图标。
- **图标搜索排除系统代理**
  - 默认开启 **「直连搜索图标（排除系统代理）」**：对 `ItunesIconClient` 与 Coil 缩略图加载均强制绕过系统 HTTP/SOCKS 代理（`Proxy.NO_PROXY` + 自定义 `ProxySelector`），避免代理导致的 403 / 超时 / 地区偏移问题。
- **应用内更新系统（GitHub Releases）**
  - 支持启动静默检查新版本与「主题 → 关于与更新」手动检查，直接拉取 `Genlue/IconHelper` Releases 最新 APK，带下载进度条、取消与 `FileProvider` 一键安装（可走系统代理）。
- **清晰的三页签工作流**
  - **应用**：启动直达应用列表，顶部简洁进度卡 + 5 项筛选（全部 / 待处理 / 已完成 / 角标 / 已锁定）+ 分组列表卡片。
  - **处理**：集中处理「待确认」与「疑似角标」，一键跳转搜索替换或本机裁切。
  - **主题**：集中管理 MTZ 导入/导出、导出分辨率（`312px` 推荐 / `512px` / `1024px`）、系统兼容版本预设（`120/18.0` / `17/3.2` / `16/4.0` / `15/3.0`）、4 项特殊系统图标与外观策略。
- **icon.yukonga.top 同源图标获取**
  - 复刻 [HQ-ICON](https://github.com/YuKongA/HQ-ICON) 机制：仅限 iOS、**CN 国区优先**（独立 `/cn/search` 路径 + 403/429 重试），直取 **1024px 官方圆角 PNG**。
  - 括号去噪 + 子产品后缀降权 + 本地视觉相似度重排（HSV 直方图 + 16×16 结构亮度 + 边缘主色）。
- **交互式本机图标 / 本地图片裁切器**
  - 告别人工底板填充、强制缩小与双重阴影；默认 **`智能铺满`**：仅裁掉外圈透明留白并直接铺满 iOS 官方 squircle 圆角。
  - 支持在预览框上**直接拖动移动、双指捏合缩放**，搭配缩放/偏移滑块、`分层缩放` / `原图完整` / `纯色底` 模式切换，以及可选 `iOS 圆角裁切`（默认开）与 `边缘微高光`（默认关）。
- **特殊系统图标适配工作室（5 项）**
  - 内置参考主题原版浅色素材：动态**日历**、动态**时钟**、**拨号 / 电话**（修复此前误匹配为 FaceTime 的问题）、**应用商店**与**设置**，统一使用浅色单色模式。
- **HyperOS / MIUI 标准完整主题 `.mtz` 导入与导出**
  - 内置纯 Kotlin `SimpleZipWriter`，无流式 Data Descriptor（`flag=0x0`、`version=20`、`createSystem=0`），导出完整主题包结构（含 `description.xml`、`plugin_config.xml`、`icons`、`com.miui.home`、`framework-miui-res`、`wallpaper/default_wallpaper.jpg`、`wallpaper/default_lock_wallpaper.jpg` 及 `preview/preview_launcher_0.jpg`、`preview_lockscreen_0.jpg`、`preview_icons_0.jpg`、`preview_icons_small_0.jpg`），确保在主题商店「我的 → 主题」内正常显示、切换与删除；导出默认 `312px`，`importMtz` 流式落盘避免大包 OOM。

## 界面特性

- **Miuix Liquid Glass (`0.9.5-rc03`)**：纯净 `MiuixTheme.colorScheme.surface` 底色（无花哨渐变背景），保留左对齐可折叠大标题 **`GlassTopAppBar`**、全分辨率平滑高斯模糊渐隐层、圆形 **`GlassIconButton`**（带间距）以及悬浮液态玻璃底栏 **`GlassNavigationBar`**。
- 支持跟随系统、浅色、深色与 Monet 动态取色。

## 环境要求与构建

- **Android**：`minSdk 33`（Android 13+，用于 `miuix-blur` / `miuix-glass` 实时 AGSL 玻璃着色器；适配 HyperOS 4 与 Android 15 模拟器）。
- **构建**：JDK 17、Gradle 9.9.4、Android SDK (`android-37.2` / `build-tools 37.0.0`)。

```bash
gradle :app:assembleDebug
```

### 发布流程（GitHub Actions 云端打包）

仓库已内置 [release.yml](.github/workflows/release.yml)，无需本地慢速上传 60+ MB APK：

1. 修改 `app/build.gradle.kts` 中的 `versionCode` 与 `versionName` 并提交。
2. 打 `v*` tag 并推送即可自动云端编译并发布 Release（设为 Latest）：
   ```bash
   git tag -a v1.x.y -m "IconHelper v1.x.y"
   git push origin main v1.x.y
   ```
3. 如需为已有 tag 补传 APK，也可在 GitHub → Actions → **Release APK** → **Run workflow** 中填入 tag 手动触发。

## 致谢

- [compose-miuix-ui/miuix](https://github.com/compose-miuix-ui/miuix)
- [YuKongA/HQ-ICON](https://github.com/YuKongA/HQ-ICON)（`icon.yukonga.top`）
- [Genlue/IconForge](https://github.com/Genlue/IconForge)（边缘柔光算法参考）
