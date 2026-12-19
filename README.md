# babycry-guard

宝宝哭声检测与记录 Android 应用（Kotlin + ONNX Runtime Mobile）。

在设备本地检测疑似哭声并提醒父母、记录事件；父母可对每次事件手动补充原因与安抚动作，形成「检测 → 提示 → 记录 → 父母手动反馈」的闭环。

## 产品边界

- 只做**哭声检测 + 事件记录 + 父母手动反馈闭环**。
- **不做哭声意图 / 原因分类**；事件「原因」始终由父母手动选择或补记。
- **不做医疗宣称**，不筛查、不诊断、不治疗。
- 原始音频仅在设备本地处理：应用**不声明 `INTERNET` 权限**，无账号、无云服务，音频不落盘、不上传。

## 核心技术栈

| 组件 | 版本 / 说明 |
|---|---|
| 语言 | Kotlin 1.9.24 |
| 端侧推理 | ONNX Runtime Mobile（`com.microsoft.onnxruntime:onnxruntime-android:1.20.0`） |
| 模型 | `babycry-cnn-v1` fp32 CNN，`android/app/src/main/assets/model.onnx`（约 212 KB，已脱敏；输入 `[batch, 1, 100, 64]` log-mel，输出 128 维） |
| 构建 | Android Gradle Plugin 8.7.3 + Gradle 8.11.1（Wrapper 已配置） |
| SDK | compileSdk 34 / targetSdk 34 / minSdk 24 |
| 界面 | Android View 体系 + Material Components（DayNight，暗 / 亮双套配色） |
| 存储 | 本地 SQLite（无网络同步） |
| 单测 | JUnit 4.13.2（JVM 单元测试 17 条） |

默认检测参数：阈值 0.80 / 最短时长 3.0 s / 冷却 5.0 s。

## 目录结构

```
.
├── android/                         原生 Android 工程
│   ├── app/src/main/java/com/babycry/app/   检测链路、前台服务、数据库与界面
│   ├── app/src/main/assets/model.onnx       模型文件（已脱敏）
│   ├── app/src/main/res/                    布局、文案、图标与暗 / 亮配色
│   ├── app/src/test/                        JVM 单元测试与数值夹具
│   ├── gradle/wrapper/                      Gradle Wrapper
│   └── gradlew / gradlew.bat
├── docs/
│   ├── design/                      产品与设计文档 v2（PRD、视觉与交互规范等）
│   ├── engineering/                 工程实现报告
│   └── README.md                    文档索引
├── .gitignore
└── README.md
```

## 本地构建与单测

前置条件：

- JDK 17
- Android SDK：Platform 34 与 Build-Tools 34.0.0
- 首次构建需联网下载 Gradle 8.11.1 发行版与依赖（离线环境可预缓存后加 `--offline`）

SDK 路径通过环境变量 `ANDROID_HOME` 指定，或在 `android/local.properties` 中写入 `sdk.dir`（该文件已被 `.gitignore` 忽略，请勿提交）。

Windows：

```bat
cd android
set JAVA_HOME=<JDK 17 目录>
set ANDROID_HOME=<Android SDK 目录>
gradlew.bat :app:testDebugUnitTest --console=plain
gradlew.bat assembleDebug
```

macOS / Linux：

```bash
cd android
export JAVA_HOME=<JDK 17 目录>
export ANDROID_HOME=<Android SDK 目录>
./gradlew :app:testDebugUnitTest --console=plain
./gradlew assembleDebug
```

单元测试共 **17 条**：

- `ChecklistRulesTest`：13 条，覆盖「供你核对」清单规则引擎（`buildChecklist(...)`）。
- `MelDetectorTest`：4 条，覆盖 log-mel 前端与事件状态机的数值等价性。

`app/src/test/resources/` 中的数值夹具（`frontend_cases.json`、`mel_fb.npy`、`hann_window.npy`、`detector_cases.json`）由上游 Python 原型在**合成演示音频**上生成，不包含真实录音。

调试构建产物输出到 `android/app/build/outputs/`；`build/`、`.gradle/` 与安装包均已加入 `.gitignore`，不入库。

## 文档索引

- `docs/README.md` — 文档索引与阅读顺序
- `docs/design/` — 设计 v2：PRD、视觉与交互规范、设计与工程对接、规则上下文辅助提示设计规范与交付报告（纯文档；设计阶段的 HTML 原型未随本仓库公开）
- `docs/engineering/IMPLEMENTATION_REPORT.md` — Android P0 实现报告（已实现页面、规则引擎、通知与安静时段、技术栈偏差、测试结果与未完成项）

## 产品边界与免责声明

- 本项目**不是医疗器械**，不用于筛查、诊断或治疗。
- 检测结果仅作为提醒参考，可能漏报或误报；「原因」与「安抚动作」均由父母手动记录。
- 如宝宝持续剧烈哭闹、发热、呕吐、精神差或呼吸异常，请及时就医。

## 开源协议

本仓库暂未附带 LICENSE 文件，待维护者确认后补充。
