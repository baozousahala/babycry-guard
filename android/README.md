# Android 工程（Kotlin + ONNX Runtime Mobile）

原生 Android 应用：复用 `app/src/main/assets/model.onnx`（`babycry-cnn-v1`，fp32，约 212 KB），在设备本地完成 log-mel 前端计算与 CNN 推理。只做「哭声检测 + 事件记录 + 父母手动反馈闭环」，不做意图 / 原因分类、不做医疗宣称，原始音频不出设备。

默认检测参数：阈值 0.80 / 最短时长 3.0 s / 冷却 5.0 s。

## 目录结构

```
android/
  settings.gradle / build.gradle / gradle.properties / gradlew / gradlew.bat
  gradle/wrapper/
  app/
    build.gradle
    proguard-rules.pro
    src/main/AndroidManifest.xml
    src/main/assets/model.onnx          # 约 212 KB（已脱敏）
    src/main/java/com/babycry/app/
      CryConfig.kt          # 常量 + DetectorConfig + CryEvent
      Mel.kt                # FFT + mel 滤波器 + 流式 log-mel
      EventDetector.kt      # 事件状态机（阈值 / 最短时长 / 冷却）
      CryModel.kt           # ONNX Runtime 推理
      AudioCapturer.kt      # AudioRecord 16 kHz 单声道采集
      MonitorService.kt     # 前台服务 + 本地通知
      MonitorState.kt       # 监听状态与「这不是哭声」标记
      AppDb.kt              # 本地 SQLite（事件 / 原因 / 动作 / 设置 / 同意记录）
      Prefs.kt              # 同意 / 宝宝档案 / 权限标志
      ChecklistRules.kt     # 确定性纯本地「供你核对」清单规则引擎
      ChecklistCard.kt      # 清单卡片视图
      OnboardingActivity.kt / MainActivity.kt / EventDetailActivity.kt /
      ManualRecordActivity.kt / DataPrivacyActivity.kt / AboutActivity.kt
      App.kt / Ui.kt / TimeUtils.kt
    src/main/res/           # 界面、文案、图标（暗 / 亮双套配色）
    src/test/java/com/babycry/app/
      ChecklistRulesTest.kt # 规则引擎 13 条单测
      MelDetectorTest.kt    # log-mel 前端 / 事件状态机等价性 4 条单测
    src/test/resources/     # 数值参考夹具（frontend_cases.json / mel_fb.npy / hann_window.npy / detector_cases.json）
```

## 依赖版本

| 组件 | 版本 |
|---|---|
| JDK | 17 |
| Gradle | 8.11.1（Wrapper 已配置） |
| Android Gradle Plugin | 8.7.3 |
| Kotlin | 1.9.24 |
| compileSdk / targetSdk / minSdk | 34 / 34 / 24 |
| build-tools | 34.0.0 |
| ONNX Runtime | `com.microsoft.onnxruntime:onnxruntime-android:1.20.0` |
| androidx | core-ktx 1.13.1, appcompat 1.7.0, material 1.12.0, constraintlayout 2.1.4, activity-ktx 1.9.2, lifecycle-runtime-ktx 2.8.4 |
| 单测 | JUnit 4.13.2 |

## 本地构建与单测

前置：JDK 17、Android SDK（Platform 34 与 Build-Tools 34.0.0）。SDK 路径用环境变量 `ANDROID_HOME`，或在 `android/local.properties` 中写入 `sdk.dir`（`local.properties` 已被 `.gitignore` 忽略，不要提交）。

Windows：

```bat
set JAVA_HOME=<JDK 17 目录>
set ANDROID_HOME=<Android SDK 目录>
gradlew.bat :app:testDebugUnitTest --console=plain
gradlew.bat assembleDebug
```

macOS / Linux：

```bash
export JAVA_HOME=<JDK 17 目录>
export ANDROID_HOME=<Android SDK 目录>
./gradlew :app:testDebugUnitTest --console=plain
./gradlew assembleDebug
```

- 单元测试共 **17 条**：`ChecklistRulesTest` 13 条 + `MelDetectorTest` 4 条。
- 调试构建产物输出到 `app/build/outputs/`（`build/` 与安装包已被忽略，不入库）。
- 首次构建需联网下载 Gradle 发行版与依赖；离线环境请先缓存依赖后加 `--offline`。
- 若工程路径含中文，AGP 可能给出非 ASCII 路径警告；`gradle.properties` 已设置 `android.overridePathCheck=true`。若仍失败，可将工程放到纯 ASCII 路径下构建。

## 权限说明

- `RECORD_AUDIO`：实时检测必需；拒绝后应用进入「仅手动记录」模式。
- `POST_NOTIFICATIONS`：前台服务通知（Android 13+ 需运行时授予）。
- `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_MICROPHONE` / `WAKE_LOCK`：后台 / 锁屏监听与保活。
- **未声明 `INTERNET` 权限**：音频只在设备本地处理，不上传、无账号、无云服务。

## 检测链路摘要

- 采集：AudioRecord 16 kHz 单声道流式采集（内存处理，不落盘）。
- 前端：FFT + mel 滤波器组 + 滑窗 log-mel，与上游 Python 原型逐行对齐，数值等价性由 `MelDetectorTest` 覆盖。
- 推理：ONNX Runtime 加载 `model.onnx`（输入 `[batch, 1, 100, 64]`，输出 128 维；CMVN 在图内）。
- 决策：`EventDetector` 事件状态机（阈值 / 最短时长 / 冷却）。
- 落库与提示：SQLite 记录事件；前台服务按设置发送本地通知并支持安静时段（默认 22:00–07:00）。

## 产品边界

- 只做哭声检测、事件记录与父母手动反馈闭环。
- **不做哭声意图 / 原因分类**；事件「原因」由父母手动选择或补记。
- 不做医疗宣称、筛查、诊断或治疗建议。
- 后台 / 锁屏监听受系统省电与后台策略影响，界面会提示用户将应用加入后台白名单。

## 已知限制

1. 后台 / 锁屏监听受系统策略影响（Doze、后台限制、厂商后台清理都可能杀进程或冻结麦克风），需在系统设置中允许后台运行。
2. Android 10 上前台服务不带 `foregroundServiceType` 启动（该类型仅 API 34+ 强制）。
3. int8 量化在本模型上是负优化（比 fp32 慢约 15 倍），端上直接使用 fp32；未接入 NNAPI 等加速后端。
4. 未实现个性化阈值在线校准；设置中只提供阈值预设（0.80 / 0.70 / 0.50）。
5. 强度值 `peak/mean_intensity` 是相对 dBFS，不是校准声压级，跨设备不可比。
6. 尚未在多种真机及 ≥1 小时熄屏条件下做完整实测；不承诺整夜运行。

## 未完成项

- [ ] 多机型真机安装、权限流程、前台服务存活与锁屏 / 切后台监听验证。
- [ ] ≥1 小时前台 / 熄屏功耗与保活实测。
- [ ] 取得合规真实录音后，对比默认 3 s 与对照 1 s 的召回 / 误报。
- [ ] 「保存音频片段」真实实现（当前仅保留开关，默认关，界面标注「后续版本」）。
- [ ] 参考间隔自定义界面、CSV 导出等 P1 项。

*本应用不是医疗器械，不筛查、不诊断、不治疗。如宝宝持续剧烈哭闹、发热、呕吐、精神差或呼吸异常，请及时就医。*
