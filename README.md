# 好眠 · HowWellSleep

一款**完全离线**的 Android 助眠 App：躺下后跟着语音做「卧姿助眠内观操」，人声按段落循环播放，
底噪独立并行，结束后自动淡出，并把这次练习记进睡眠日志。

> 音频素材由 AI 合成，仅用于个人放松练习；若身体不适请停止使用。

## 功能

- **双轨播放**：人声引导（MediaPlayer）+ 底噪（独立音量轨道），互不干扰，可任意组合
- **按段循环**：一整段引导音频内嵌 9 个段落书签（预备式 → 聆听入睡），轮间可插入纯底噪间隔
- **三套预设**：标准（3 分间隔 / 2 轮 / 40 分上限 / 底噪 25% / 淡出 30 秒）、长版、极简
- **自定义人声**：内置女声·温柔、男声·沉稳各一条 10:43 音轨；也可选文件夹导入自己的整段音频
- **四种底噪**：棕噪音、粉噪音、白噪音、风扇声，可关闭，也可导入自定义音频
- **声音自制教程**：App 内图文教程 + F5-TTS 开源项目链接，教你把一段音色样本克隆成朗读音频再导入
- **开始前提醒**：四项练习要点 + 结尾祝福，每天首次起播前弹出一次，可关闭、可跳过
- **睡眠日志**：自动记录时长与轮次，支持手动补记、CSV 导出到 `Download/好眠/`
- **后台保活**：前台服务 + 常驻通知（播放/跳过间隔/停止三个按钮），息屏、Doze 下继续播放
- **不申请 INTERNET 权限**：App 无法联网，全部数据留在本机

## 界面

固定深色主题（夜间不刺眼，不跟随系统白天模式）。六个页面：参数 / 声音 / 底噪 / 日志 / 教程 / 设置。

## 构建

环境：Android Studio 2026.x，JDK 25（用 Studio 自带 JBR 即可），Android SDK Platform 37，minSdk 31。

```powershell
$env:JAVA_HOME = 'D:\软件\Android studio\jbr'   # 改成你自己的 JBR 路径
.\gradlew.bat assembleDebug
```

产物：`app/build/outputs/apk/debug/app-debug.apk`

> **注意：`gradle/wrapper/gradle-wrapper.properties` 里的 `distributionUrl` 指向本机文件**
> `C:\Users\23822\.gradle\gradle-9.6.0-bin.zip`，因为本机 Java 信任库不认 `services.gradle.org` 的证书链
> （`PKIX path building failed`）。换机器构建时请改回官方地址：
>
> ```
> distributionUrl=https\://services.gradle.org/distributions/gradle-9.6.0-bin.zip
> ```
>
> 或直接用本机已下载的 `gradle-9.6.0-bin.zip` 覆盖同名文件。

APK 为 debug 签名，仅供自己安装使用；要分发需自行配置 release keystore。

## 目录结构

```
app/src/main/
├── assets/
│   ├── manifest.json          # 内置声音包与底噪清单（含时长、书签）
│   ├── voice/                 # female_full.ogg / male_full.ogg，各 643 秒
│   └── noise/                 # brown / pink / white / fan，90 秒循环
├── java/com/zea/howwellsleep/
│   ├── MainActivity.kt        # 入口，初始化 Store、申请通知权限
│   ├── data/                  # 数据模型与 SharedPreferences 持久化
│   ├── player/                # Engine 双轨状态机、PlaybackService 前台服务
│   └── ui/                    # Compose 页面：首页、参数、声音、底噪、日志、教程、设置
└── res/mipmap-*/              # 自适应图标（渐变底 + 月环标记两层）
```

## 音频规格

| 项目 | 规格 |
| --- | --- |
| 编码 | Opus，OGG 容器，单声道 |
| 采样率 | Opus 固有 48 kHz 输出（编码前按 24 kHz 重采样以压体积） |
| 码率 | 40 kbps |
| 响度 | -18 LUFS |
| 人声音轨 | 643.028 s（女）/ 643.029 s（男），逐毫秒对齐 |
| 底噪 | 90 s 无缝循环，算法合成 |

两条人声音轨按「固定槽位拼接」制作：每段槽位取男女声较长者 + 12 秒留白，短的一方补静音，
全程零变速，避免拉伸导致音色发尖。

九段书签（秒）：`3.0 / 108.3 / 209.7 / 264.3 / 331.6 / 376.8 / 435.6 / 509.1 / 568.9`
对应：预备式、头皮面部、颈肩、双臂双手、胸腔背部、腹部骨盆、双腿双脚、全身沉浸、聆听入睡。

## 素材生产

`assets-src/` 保存了 18 段 TTS 源音频和可复现脚本：

```powershell
.\assets-src\scripts\build_voice_track.ps1     # 分段 → 整条音轨 + 书签
python assets-src\scripts\make_noise.py        # 4 种底噪合成
```

要点：男女声通过**等长槽位**对齐（`max(女,男) + 12 秒留白`），全程零变速，
避免 atempo 拉伸把音色拉出金属感；底噪在频域生成，天然无缝循环。
细节见 `assets-src/README.md`。

## 文档

- `docs/原始方案-卧姿助眠内观操.md` —— 九段引导的原始文案与练习要点
- `docs/设计规格.md` —— 页面清单、数据模型、状态机、默认参数

## 许可

个人项目，未附开源许可证。音频素材为 AI 合成，如需商用请自行确认合规性。
