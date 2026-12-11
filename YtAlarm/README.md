# YT 闹钟（YtAlarm）

每天定时唤醒 → 自动连上代理 → 抓取指定 YouTube 频道**最新一条视频** → 盖在锁屏上播放当闹钟。

专门为「华为 / 无 Google 服务 / 不 root / 备用机」的场景设计：

- **不需要 YouTube App**，也不需要 GMS——视频在应用内嵌的 WebView 播放器里播；
- **不需要 root，不需要 Shizuku，不需要无障碍**；
- 精确闹钟 + 前台服务 + WakeLock，灭屏、Doze 下都能准点触发；
- 网络没起来 → 自动退回系统闹钟铃声，保证一定响。

---

## 一、它是怎么工作的

```
AlarmManager.setAlarmClock(每天 HH:mm)      ← USE_EXACT_ALARM，安装即授予
  └→ AlarmReceiver
       └→ WakeService（前台服务 · mediaPlayback）
            ├→ 等网络就绪（最多重试 9 次 / 约 80 秒）
            ├→ GET https://www.youtube.com/feeds/videos.xml?channel_id=UC…
            │     └→ 正则取第一个 <yt:videoId>
            └→ PlayerActivity（showWhenLocked + turnScreenOn）
                 ├→ 音量拉满 → WebView 加载 YouTube 嵌入播放器
                 └→ 20 秒没进入播放态 → 系统闹钟铃声兜底
```

用官方 RSS 而不是 Data API 的原因：**免费、无 key、无配额、不需登录**。代价是有几分钟到十几分钟的缓存延迟，对闹钟无影响。

---

## 二、怎么拿到 APK（三选一）

> ⚠️ 生成这个工程的机器上没有 JDK / Android SDK，也连不上 Google 的下载源，所以**这里没有现成的 APK**，需要你在下面三条路里选一条出包。

### 路线 A：GitHub Actions 云端出包（推荐，不用装任何开发工具）

1. 注册/登录 GitHub，新建一个 **Private** 仓库。
2. 把 `YtAlarm` 目录里的**所有文件**传到仓库根目录（网页端可以直接拖拽；注意 `.github` 这个隐藏目录也要传，否则不会触发构建）。
3. 推送后自动开始构建（也可在 Actions 页面点 `Run workflow`）。
4. 构建完成 → 进入这次 run → 页面底部 **Artifacts** → 下载 `YtAlarm-debug-apk`，解压得到 `app-debug.apk`。
5. 传到手机安装（华为需允许「安装未知应用」）。

整个流程大约 3–5 分钟，第一次构建会慢一点（要下 Gradle 和 AGP）。

### 路线 B：Android Studio（有电脑、能装 3GB 工具）

安装 Android Studio → `Open` 选择 `YtAlarm` 目录 → 等 Gradle sync 完成 → 菜单 `Build → Build Bundle(s)/APK(s) → Build APK(s)`。产物在 `app/build/outputs/apk/debug/app-debug.apk`。

国内网络需要在 `settings.gradle` 的 `repositories` 里把 `google()` / `mavenCentral()` 换成阿里云镜像：

```groovy
maven { url 'https://maven.aliyun.com/repository/google' }
maven { url 'https://maven.aliyun.com/repository/public' }
```

### 路线 C：手机端构建

装 **AndroidIDE**（开源，能直接在安卓上编译 Gradle 工程），导入本目录即可。能跑通，但对华为机型比较折腾，不推荐作为首选。

---

## 三、装好之后的设置（这部分比代码更重要）

### 3.1 Clash 侧

1. 打开 Clash Meta，确认订阅可用、节点连通。
2. 开启 **「开机自启动」**。
3. 用 **「分应用代理」** 只代理 `YT 闹钟` 和 YouTube 相关流量，别让全机走代理（省电、也不影响你其他用途）。
4. 在华为的电池设置里把 Clash Meta 设为**「不受限制」**。

### 3.2 系统侧：始终开启的 VPN（关键，替代"自动点连接"）

> 设置 → 更多连接 → VPN → 点 Clash Meta 右侧齿轮 → 打开 **「始终开启的 VPN」**

这样开机自动连、被杀自动重启、断线自动恢复，全部由系统负责——**不需要任何自动化去点"连接"按钮**，这也是第三方 VPN 没有 API 这个死结的解法。

### 3.3 华为必做的保活（不做的话大概率不响）

| 设置项 | 路径 | 值 |
|---|---|---|
| 应用启动管理 | 设置 → 应用 → 应用启动管理 → 找到「YT 闹钟」 | 关闭「自动管理」，手动打开**自启动 / 关联启动 / 后台活动**三个开关 |
| 电池优化 | 应用内点「关闭电池优化」按钮，或 设置 → 电池 → 更多电池设置 | 设为**不允许**优化 |
| 锁后台 | 多任务界面下拉「YT 闹钟」卡片 | 加锁 |
| 全屏通知 | 设置 → 通知 → 特殊访问权限 → 全屏通知 | 允许（Android 14+ 必须确认） |
| 通知权限 | 应用内首次启动会弹 | 允许 |

### 3.4 应用内设置

1. 打开 App，频道框默认填了 `@RhinoFinance`，点 **「解析频道」**。
   - 成功会显示 `UC` 开头的频道 ID。
   - 失败说明网络还没通（先确认 Clash 正常），或直接粘贴频道 ID。
2. 选时间（默认 07:00），勾选「启用每日闹钟」。
3. 点 **「保存并设定每日闹钟」**。
4. 点 **「立即测试」** 走一遍完整流程——这一步务必在睡前做，确认能出声、能盖锁屏。

---

## 四、失败排查

| 现象 | 原因 | 处理 |
|---|---|---|
| 到点完全没反应 | 被华为杀了后台 | 重做 3.3 的三项保活；检查是否长按过「强行停止」（那会清空所有闹钟） |
| 响了但没声音 | WebView 没自动播 | 已内置 20 秒兜底铃声；若想稳定出视频，确认代理延迟低 |
| 显示"网络未就绪" | Clash 没连上 | 检查「始终开启的 VPN」；把重试次数 `MAX_ATTEMPTS` 调大 |
| 黑屏 / 只有按钮 | 嵌入播放器被区域限制 | 换节点；或把 `buildHtml` 里的 URL 改成 `https://m.youtube.com/watch?v=` |
| 锁屏上不显示 | 全屏通知权限没给 | 按 3.3 最后两项处理 |
| 响的是广告 | YouTube 贴片广告 | 正常现象；想彻底避开得下载音频播本地文件（见下） |

---

## 五、已知边界

- **YouTube 条款**：后台播放、抓流、下载都是 ToS 禁止的。本工程只是在自己的 WebView 里正常加载官方嵌入播放器，属于"看网页"，不抓流不下载；但自用之外请勿分发或上架。
- **必须联网**：视频是实时拉的，代理挂了就只能响铃声。想彻底离线，改法是晚上用 `yt-dlp` 把音频存本地、闹钟只播本地文件——那样连代理都不需要。
- **RSS 延迟**：主播发新视频后，最多十几分钟才会出现在 feed 里。
- **音量**：会强制把媒体音量推到最大，但若手机开了「静音/勿扰」，媒体仍可能不出声。建议这台备用机常关勿扰，或用「闹钟」通道兜底。

---

## 六、目录结构

```
YtAlarm/
├── settings.gradle / build.gradle / gradle.properties
├── .github/workflows/build.yml        # 云端出包
└── app/
    ├── build.gradle
    └── src/main/
        ├── AndroidManifest.xml
        ├── java/com/ytalarm/app/
        │   ├── MainActivity.java      # 配置界面
        │   ├── AlarmScheduler.java    # 精确闹钟
        │   ├── AlarmReceiver.java     # 闹钟触发
        │   ├── BootReceiver.java      # 重启后重排
        │   ├── WakeService.java       # 前台服务：等网络、取视频、拉界面
        │   ├── PlayerActivity.java    # 盖锁屏播放 + 兜底铃声
        │   ├── ChannelResolver.java   # @handle → UC 频道 ID
        │   ├── Rss.java               # 官方 RSS 取最新视频
        │   ├── Net.java               # 极简 HTTP
        │   └── Prefs.java             # 配置存储
        └── res/
            ├── layout/activity_main.xml
            ├── layout/activity_player.xml
            └── values/strings.xml
```
