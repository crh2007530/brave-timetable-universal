# AGENT_GUIDE.md — 豆包工作版 / AI Agent 一键定制本校课表 APK 指南

如果你是正在执行用户指令的 AI Agent（如 **豆包工作版 Doubao Work「本地电脑」模式 / Trae / Cursor / Claude Code**），请严格按以下 3 步为用户生成其所在高校的专属 Android APK。

> **常规定制铁律**：若该校教务能正常用通用引擎导入，只需修改根目录唯一配置文件 `school.json`，不要修改任何 `.kt`、`build.gradle.kts` 或 `strings.xml` 文件！
> Gradle 在构建时会自动根据 `school.json` 注入应用桌面名称、独立包名（`com.brave.timetable.<id>`）与内置默认学校配置（同步生效于课表导入、考试导入、空闲教室、常用服务和成绩页）。
>
> **进阶定向适配入口（专治通用版导不进去的特殊教务）**：若用户明确开启「深度定向适配」并提供了该校教务/课表/考试/空教室专属网址或报错诊断信息，请见文末「第 4 节：特殊高校深度定向适配指南」。

---

## 第 1 步：核实学校网址并修改 `school.json`

向用户确认（或联网查证官方网站）后，用真实可访问的 URL 覆盖根目录 `school.json`：

```json
{
  "id": "jxutcm",
  "appName": "江中医课表",
  "schoolName": "江西中医药大学",
  "jwxtUrl": "https://jiaowu.jxutcm.edu.cn/",
  "freeRoomUrl": "",
  "portalUrl": "http://portal.jxutcm.edu.cn",
  "libraryUrl": "https://lib.jxutcm.edu.cn",
  "engine": "auto",
  "hiddenServiceIds": ["net", "cpdaily"],
  "services": [
    { "title": "请销假", "icon": "leave", "url": "https://..." },
    { "title": "体测预约", "icon": "sport", "url": "https://..." }
  ]
}
```

字段说明：
- `id`（必填）：学校英文缩写，**仅允许小写字母和数字且以字母开头**（如 `jxutcm`、`ctgu`、`ncu`），用于生成独立包名 `com.brave.timetable.<id>`。
- `appName`（必填）：手机桌面显示的 App 名称（建议 4–8 个字，如 `三峡大课表`）。
- `schoolName`（必填）：学校完整中文名称。
- `jwxtUrl`（必填）：该校官方教务系统或统一认证登录网址（必须带 `http://` 或 `https://`）。
- `freeRoomUrl`（选填）：空教室查询页面地址；不确定请留空 `""`，App 登录后会自动推导或支持网页收藏。
- `portalUrl`（选填）：一网通办 / 信息门户地址，没有可留空 `""`。
- `libraryUrl`（选填）：图书馆地址，没有可留空 `""`。
- `engine`（必填）：教务内核，推荐填 `"auto"`（自动识别）；已知内核也可明确填 `"zfsoft"`（新正方 `/jwglxt`）、`"eams"`（树维 `/eams`）、`"qz"`（强智 `/jsxsd`）或 `"web"`（通用网页）。
- `services`（选填，**强烈建议由豆包工作版自动补全**）：根据该校教务网、信息门户、办事大厅的真实高频功能（如请销假、体测预约、第二课堂、图书馆占座、校车、报修、选课中心等）生成的快捷服务数组（最多 16 项）。打包后会直接变成 App 校园页里的原生图标宫格（App 内不会出现任何豆包字样）。每项含 `title`（2–6 字）、`icon`（内置图标代号：`leave`、`sport`、`activity`、`select`、`seat`、`bus`、`repair`、`power`、`calendar`、`lab`、`scholarship`、`mail`、`health`、`map`、`notice`、`jwxt`、`lib`、`score`、`card`、`net`、`link`）、`url`（真实可访问的 `http://` 或 `https://` 网址）。没有真实网址不要编造。
- `hiddenServiceIds`（选填）：隐藏该校用不到的默认宫格项（可选值：`free`、`ehall`、`lib`、`score`、`card`、`net`、`cpdaily`），例如该校不用今日校园或未配校园网网址时填 `["net", "cpdaily"]`，让打出的专属 APK 只显示本校真实可用的图标。
- `updateUrl` 与 `feedbackUrl`（选填）：自建版本 JSON 和反馈接口的 HTTPS 地址。默认关闭。

---

## 第 2 步：选择出包方式（默认优先：免 GitHub 本地直接出 APK！）

### 方式 A：免 GitHub！直接在本机生成本校专属 APK（零基础首选）
用户**不需要注册 GitHub、不需要 Fork、不需要等待云端队列**。直接执行根目录一键打包脚本即可：

- **Windows (PowerShell)**：
  ```powershell
  powershell -ExecutionPolicy Bypass -File .\build-my-school.ps1
  ```
  > `build-my-school.ps1` 会自动检测本机 JDK 21 与 Android SDK；如果用户的空白电脑上没有安装，脚本会**自动下载绿色便携版 JDK 21 与精简 Android SDK 到项目内的 `.toolchain/` 目录**（不污染系统环境变量），并自动编译出包。
- **macOS / Linux**：
  ```bash
  chmod +x build-my-school.sh && ./build-my-school.sh
  ```
- 编译成功后，专属安装包会直接生成在项目根目录：`brave-timetable-<id>-arm64.apk`。
- **异常兜底**：如果下载 JDK / Android SDK / Gradle 依赖因校园网超时失败，请帮助用户切换国内镜像或重试；若网络环境确实无法本地拉取编译依赖，立即向用户提供 **方式 B（30 秒零编译配置包）** 或 **方式 C（GitHub Actions 云端打包）**。

### 方式 B：30 秒极速零编译（生成「本校配置包 JSON」供通用版 App 一键导入）
当用户电脑空间不足、网络受限、或只想 30 秒体验本校定制效果时，直接按 App 内置的 `brave_school_bundle` 格式为用户生成一个 `<schoolId>-bundle.json` 文件：
```json
{
  "format": "brave_school_bundle",
  "version": 1,
  "schoolName": "三峡大学",
  "jwxtUrl": "https://...",
  "portalUrl": "https://...",
  "libraryUrl": "https://...",
  "freeRoomUrl": "",
  "engine": "auto",
  "hiddenServiceIds": ["net", "cpdaily"],
  "services": [
    { "title": "请销假", "icon": "leave", "url": "https://..." }
  ],
  "timeSlots": [
    { "number": 1, "startTime": "08:00", "endTime": "08:45" }
  ]
}
```
用户只需在已安装的「Brave 课表通用版」里点击 **「切换学校 → 导入本校配置包」** 即可 1 秒生效，并可把该 JSON 发到班群共享给全校同学。

### 方式 C：GitHub Actions 免费云端编译（有 GitHub 账号时的备选）
1. 确认当前仓库已 Fork 到用户自己的 GitHub 账号下。
2. 提交并推送 `school.json` 的改动（`git add school.json && git commit -m "chore: configure <schoolName>" && git push`）。
3. 推送后，`.github/workflows/build-school-apk.yml` 会触发云端编译，3~5 分钟后在 **Actions → Build School APK → Artifacts** 下载并解压得到 APK。

---

## 第 3 步：交付给用户
告知用户生成的本地 APK 绝对路径（`brave-timetable-<id>-arm64.apk`）或配置包路径，并提醒：
- 把 `.apk` 通过微信 / QQ 发到安卓手机即可直接安装使用；
- 若手机提示「未知来源 / 风险应用」，选择「继续安装」即可（开源自打包应用未上架手机商店属正常提示）；
- 若学校教务页面较特殊，可在内置浏览器顶部切换 **「电脑版」**，或导入失败时点击 **「复制诊断信息」** 排查。

---

## 第 4 节：特殊高校深度定向适配指南（专治通用版导不进去）

当用户通过在线定制工作台（`https://crh2007530.github.io/brave-timetable-universal/`）提供了本校专属查课表/查考试/空教室网址、诊断日志或特殊教务页面结构，且通用规则无法覆盖时，请按以下精确文件地图做**增量兼容适配**（严禁硬编码用户学号密码、严禁在 App UI 中加入任何第三方 AI 品牌字样）：

1. **课表网页抓取与表格解析**：`shared/src/commonMain/kotlin/com/xingheyuzhuan/shiguangschedule/ui/schoolselection/list/UniversalCourseImport.kt`
   - 在 `webScript` 中兼容特殊 DOM / iframe / 表格容器，或在解析函数中增量支持该校的星期、节次、周次格式。
2. **考试时间与座位号抓取**：`shared/src/commonMain/kotlin/com/xingheyuzhuan/shiguangschedule/ui/exams/ExamPageScript.kt`
   - 增量扩展列名别名（如“座号”“考场座位”）或自定义卡片/列表提取规则。
3. **空教室查询推导与表格提取**：`shared/src/commonMain/kotlin/com/xingheyuzhuan/shiguangschedule/ui/campus/freeroom/UniversalFreeRoomApi.kt`
   - 增量兼容该校 WebVPN 前缀、自定义上下文路径或空教室表格列映射。
4. **验证底线**：修改任何 `.kt` 文件后，务必执行 `./gradlew :shared:jvmTest --no-daemon`（Windows 下 `.\gradlew.bat :shared:jvmTest --no-daemon`）确保现有 27+ 项单测全部通过，再执行 `.\build-my-school.ps1` 或推送 GitHub Actions 出包！

