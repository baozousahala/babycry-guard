# 实现报告 · 宝宝哭声 App 设计 v2（P0）

- 日期：2026-12-16
- 工程：`android/`（本仓库）
- 上游设计：`docs/design/`（01 / 02 / 03 / 05 / 06）
- 状态：P0 实现完成，调试安装包已构建，规则单测全过

---

## 1. 概述

在**不破坏已验证检测链路与 `model.onnx`（约 212 KB，脱敏后推理输出与原模型逐位一致）** 的前提下，把「工程验证壳」重做成消费级 v2 界面与主闭环：
- 暗色为旗舰主题（暖炭底 + 暖白字），亮 / 暗双套配色变量；
- 状态卡三态（待机 / 监听中 / 检测到哭声）；
- 事件详情、速记卡（手动记录 / 补记）、时间线、回顾、设置、数据与隐私、关于；
- 确定性纯本地 `buildChecklist(...)` 规则 + 13 条单测；
- 本地通知默认开 + 安静时段（22:00–07:00）不响。

检测状态机、log-mel 前端、ONNX 推理、`MonitorService` 前台服务、`EventDetector`、`Mel`、`CryModel`、`AudioCapturer` 均**原样保留**，只在 `MonitorService` 的事件落库处增加了通知与「这不是哭声」标记，未改阈值 / 最短时长 / 冷却 / 前端算术。

---

## 2. 已实现页面 / 功能（P0）

| 页面 | 实现 | 说明 |
|---|---|---|
| 01 欢迎 | `OnboardingActivity` step1 | 价值点 + 非医疗声明 + 「开始使用」 |
| 02 监护人确认 | step2 | 默认不勾选，勾选前按钮置灰；落 `consent_record(guardian_confirmed)` |
| 03 隐私同意 | step3 | 单独页，「同意并继续 / 不同意（退出）」并列；落 `consent_record(privacy)` |
| 04 麦克风引导 | step4 | 3 条权限点 + 后台说明；拒绝→仅手动记录；落 `consent_record(mic)` |
| 05 宝宝档案 | step5 | 昵称 / 出生日期必填，性别 / 胎龄（字段预留） |
| 06–08 首页状态卡 | `MainActivity` 首页 tab | 三态合一：待机「准备就绪」/ 监听中「正在监听 + 置信度 / 音量」/ 检测到哭声「琥珀卡 + 计时 + 我知道了 / 这不是哭声」 |
| 09 事件详情 | `EventDetailActivity` | 字段 + 原因 / 动作（带来源标注）+ 内嵌清单卡 + 确认 / 不是哭声 |
| 10 速记卡 | `ManualRecordActivity` | 是哭声吗 / 当时状态 / 原因 / 动作（多选）/ 结果 / 平静用时；顶部紧凑「供你核对」提示 |
| 11 时间线 | `MainActivity` 时间线 tab | 按日分组 + 全部 / 自动 / 手动过滤 + 状态徽章 + 空状态 |
| 12 回顾 | `MainActivity` 回顾 tab | 7 / 30 天切换 + 次数 / 时长 / 夜间 / 平均安抚 2×2 统计 + 24h 分布柱状 + 样本 <10 降级文案 |
| 13 设置 | `MainActivity` 设置 tab | 阈值预设（0.80 / 0.70 / 0.50）+ 通知开关 + 安静时段 + 保留期 + 保存片段（开关占位）+ 上下文提示开关 + 外观（暗 / 亮 / 跟随系统） |
| 14 数据与隐私 | `DataPrivacyActivity` | 导出 JSON / 清空 / 删除全部 / 撤回同意（均二次确认）+ 同意记录 + 上下文提示隐私卡 |
| 15 关于与帮助 | `AboutActivity` | 模型说明 + 版本 + FAQ + 免责 |
| 16 空状态 | 随 11 / 12 / 09 | 时间线 / 回顾 / 清单空态 |
| 17 异常状态 | 首页内嵌 notice | 权限被收回 / 省电优化 / 离线可用 / 仅手动记录提示条 |
| 18–20 清单三态 | `EventDetailActivity` | ready（0–3 条 + 依据 + 历史注解 + 免责）/ insufficient（空态 + 3 个一键记录）/ disabled（灰字 + 去设置） |

---

## 3. 规则引擎 `buildChecklist(...)`

文件：`app/src/main/java/com/babycry/app/ChecklistRules.kt`

- 严格按 `05 §3.3` 伪代码逐行实现：`validElapsed` / `wakeElapsed`（矛盾取较晚）/ `resolveRef` / `sameTimeBucket`（±2h，按时刻、跨天可绕）/ `fmt` / `cryFacts`。
- 常量：REF 喂奶 180m / 换尿布 180m / 清醒 120m；STALE 24h / 24h / 18h；MAX_ITEMS=3；排序 3 条、注解 5 条；LOOKBACK 30 天。
- 排序键：历史频次 → 超时比例 → kind 优先级，确定性。
- 数据契约：`ContextRecord` / `CauseEvent` / `HintSettings` / `ChecklistResult`（status READY / INSUFFICIENT / DISABLED）。
- 一键记录复用 `caregiver_action`（`recordChecklistAction`，`timestamp=now`），不新建表；清单即时重算、无派生缓存 → 删除记录即时消失。

**数据映射（现有 schema 差异，已记录）**：现有 Android 库以中文存标签（与 v1.1 Python 的英文枚举不同）。映射：
- `caregiver_action.action_type`：`喂奶 / 换尿布 / 拍嗝 / 抱哄 / 检查冷热 / 其他`，新增 `入睡 / 醒来`（`AppDb.ACTION_*`）。
- `cause_hypothesis.label` → `Cause`：`饿了→HUNGRY / 换尿布→DIAPER / 困了→SLEEPY / 胀气→GAS / 不舒服→DISCOMFORT / 要抱抱→WANT_HOLD / 其他→OTHER / 不清楚→UNSURE`（`AppDb.causeFromLabel`）。
- `lastFeedAt=MAX(created_at where action_type='喂奶')`，入睡 / 醒来同理；`cryCount1h/24h` 滚动窗口计数（排除 dismissed）。

---

## 4. 通知与安静时段

- `settings.notify_enabled` 默认 **1（开）**；`quiet_hours_start/end` 默认 `22:00` / `07:00`。
- `MonitorService` 在事件落库后：`notify_enabled && !inQuietHours(now)` 才发本地通知「小夜灯 · 检测到哭声」（`ALERT_CHANNEL`，轻震、无铃声）；安静时段只记录不响。
- 「这不是哭声」在监听中即设 `MonitorState.dismissCurrent`，事件落库时转为 `dismissed` 且不发通知。

---

## 5. 技术栈偏差（需知悉）

- 设计文档「03」标注技术栈为 **Jetpack Compose + Material 3**；本轮**未引入 Compose**，沿用现有 **View 体系 + Material Components（DayNight）** 实现同套视觉规范。理由：避免新增 Compose / BOM / 编译器依赖带来的构建风险，并最大程度保留已验证检测链路与离线可复现构建。所有 v2 设计变量（亮 / 暗 hex、圆角、≥48dp 触控、琥珀唯一注意色、暖白夜间文字）已落地到 `values/colors.xml` + `values-night/colors.xml` + `themes.xml`。
- 速记卡为**全屏表单**而非字面「底部弹层」，功能等价（同一表单覆盖手动记录与补记）。
- 图标 / 导航暂用 emoji + 文字占位（设计本身在 chips 也允许 emoji），未引入统一插画资产。

---

## 6. 测试结果

在 `android/` 目录下执行（若工程路径含中文，JVM 测试可能失败，可将工程放到纯 ASCII 路径下再执行）：

```bash
set JAVA_HOME=<JDK 17 目录>
set ANDROID_HOME=<Android SDK 目录>
gradlew :app:testDebugUnitTest --console=plain
```

结果：**BUILD SUCCESSFUL**，17 个测试全过：
- `ChecklistRulesTest`：**13 / 13**（对应 `05 §7.1` 全部用例）
- `MelDetectorTest`：**4 / 4**（既有 log-mel 前端 / 状态机等价性，未被破坏）

> 用例 1 中设计稿写「喂奶 -160m」，但该值低于 180m 参考间隔会只出 2 条，与「3 条、喂奶在前」预期矛盾；实现测试按意图取 `-200m` 以验证「3 条、喂奶在前、喂奶带历史注解」，已在测试注释说明。

---

## 7. 调试安装包

- 输出位置：`android/app/build/outputs/` 下的 debug 目录（构建产物不入库）
- 大小：约 76.4 MB（含 ONNX Runtime 全平台原生库）
- 应用 ID：`com.babycry.app`；versionCode 2；versionName `0.2.0-v2`；minSdk 24 / targetSdk 34

---

## 8. 仍缺的 P1 / P2（未做，已明确标注）

- **P1**：回顾「规律提示」完整实现（现仅计数 + 24h 分布，样本 <10 降级文案）；个性化阈值在线校准（仅留开关）；「保存音频片段」真实保存 / 上传（仅留开关、默认关，界面标注「后续版本」）；参考间隔自定义 UI（`ref_feed_min/ref_diaper_min/ref_wake_min` 字段已预留，UI 未做）；CSV 导出。
- **P2**：云同步 / 多宝宝 / 多照护人（设置里已留「本版本不做」说明）；短促哭声（<3s）事件类型；动态取色、插画资产。

---

## 9. 偏差 / 风险 / 未做项

- **真机验证未做**：尚未在真机上安装验证。安装流程、权限流程、前台服务存活、锁屏 / 后台监听、≥1 小时功耗均留待真机测试。
- **后台 / 锁屏存活**仍是工程风险（Android 10+ 省电策略），已在界面做成可见提示条。
- **未做音频保存 / 上传、未新增任何权限 / 云能力**；仍无 `INTERNET` 权限。

---

*本实现不是医疗器械，不筛查、不诊断、不治疗。如宝宝持续剧烈哭闹、发热、呕吐、精神差或呼吸异常，请及时就医。*
