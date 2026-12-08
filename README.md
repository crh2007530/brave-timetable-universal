# Brave 课表 · 全国高校通用定制版

> 🌐 **在线万能高校定制 & 适配工作台（免登录直接用）**：https://crh2007530.github.io/brave-timetable-universal/
> 把你们学校的教务处、查课表、查考试、空教室与校园入口网址填进去，一键生成 **豆包工作版万能定制公式（支持深度定向适配）**、**本校配置包 JSON**、**`school.json`**，还有专治奇葩教务导不进去的 **万能课表 JSON 转换器**！

基于开源跨平台课表架构打造的**纯净通用版高校课表**（已彻底清理单一高校专属的洗浴/洗衣/饮水/电费客户端与校内硬编码逻辑），核心能力：
- **全功能课程表 & 桌面小组件 & 上课提醒**：周课表、今日课表、4 款桌面小组件、本地上课提醒。
- **5 大平台快递取件码 & 身份码**：菜鸟 / 拼多多 / 淘宝 / 抖音 / 京东，全本地解析不上传。
- **通用多教务空闲教室查询**：自动识别新正方 `/jwglxt`、树维 `/eams`、强智 `/jsxsd` 动态拉取本校教学楼，并内置万能网页模式与表格提取。
- **通用考试导入、常用服务与网课截止时间**：内置浏览器带可编辑地址栏、学校名搜索与电脑版切换。
- **多通道课表导入与数据交换**：支持内置 500+ 高校库、网页网格/明细抓取、表格/JSON 粘贴导入，以及 **JSON 导入与导出、ICS 日历导出**。

---

## 为本校生成专属 APK

本仓库采用 **单文件配置注入（`school.json`）**，**不需要改任何一行代码**，桌面图标名字、独立包名（`com.brave.timetable.<id>`）和默认教务入口全部在编译期自动注入。

### 方式 1：GitHub 网页一键云端生成 + 免登录直链（推荐）
1. 点击右上角 **Fork** 复制本仓库到你自己的 GitHub 账号。
2. 在你的 Fork 仓库点击 **Actions → Build School APK → Run workflow**。
3. 填入学校代号（如 `jxutcm`）、App 名字、学校全称、教务网址，勾选 **发布公开 Release** 并运行。
4. 构建完成后，公开仓库的 **Releases** 页面会提供可分享的 APK 下载链接。仅内部测试时，可以只下载该次运行的 **Artifacts**。

### 方式 2：用豆包工作台（Doubao Work）自动操作
1. Fork 本仓库后，在豆包工作台发送：
   > 「把我的这个 GitHub 仓库拉下来，按里面的 `AGENT_GUIDE.md` 操作，把学校改成 **XX大学**（教务网址：`https://...`），推送触发云端打包（或如果我电脑有 Android SDK 就直接本地打包）。」
2. 推送修改后的 `school.json` 会自动触发云端编译。

需要生成公开下载链接时，在有写权限的公开仓库手动运行工作流并勾选「发布 GitHub Release」。推送触发的构建产物在 Actions 的运行详情页领取。

### 方式 3：本地已有 JDK 21 + Android SDK
修改根目录 `school.json` 后执行：
```powershell
# Windows
.\build-my-school.ps1
```
```bash
# macOS / Linux
./build-my-school.sh
```

---

## 🔐 长期分发固定签名（覆盖升级不丢数据）
未配置签名密钥时，工作流默认产出 Debug 测试包（包名后缀 `.dev`）。如需长期面向全校同学持续发布可覆盖升级的正式 Release 包，请生成一把专属密钥（仅需一次）：
```bash
keytool -genkey -v -keystore release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias brave
```
然后在 GitHub 仓库 **Settings → Secrets and variables → Actions** 中添加 4 个 Secret：
- `ANDROID_KEYSTORE_BASE64`（`base64 -w 0 release.jks` 的结果）
- `ANDROID_KEYSTORE_PASSWORD`
- `ANDROID_KEY_ALIAS`
- `ANDROID_KEY_PASSWORD`

配置后，`Build School APK` 工作流会自动切换为**固定签名的正式 Release 包**。

## 自建更新与反馈服务

通用版默认关闭自建更新和反馈。需要接入时，在 `school.json` 加入 `updateUrl`（版本 JSON 地址）或 `feedbackUrl`（反馈接口地址），使用自己的 HTTPS 服务。
