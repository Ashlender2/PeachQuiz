# PeachQuiz（静心刷题）

纯离线、无网络访问、无用户系统的刷题应用与后端库，**PC 端与安卓端共用同一套纯 Java 核心业务逻辑、`.docx` 解析/导出器、同步/题库包编解码器与 SQLite 表结构**。

- 仓库：https://github.com/Ashlender2/PeachQuiz
- 安装包下载：[GitHub Releases](https://github.com/Ashlender2/PeachQuiz/releases)（提供已签名 Android `.apk` 与内置 JRE + 独立卸载器的 Windows `.exe` 安装包，开箱即用，支持覆盖升级）

---

## 功能亮点

双端均可在「个人」页面重命名题库，保留原有进度和错题记录。

### 共享后端库（`core` / `desktop` / `android`）
- **纯 Java 17 核心模块**，零第三方运行时依赖，不引入 Apache POI，不启动 HTTP 服务。
- **`.docx` 解析与导出**：基于 `ZipInputStream` + 字符串状态机读取 `word/document.xml`，支持：
  - 章节行（`一、`）、题号行（`1.`）、多行题干、多行解析、一行多选项、选项字母 `A.` / `A、` / `A．`
  - 答案兼容中英文冒号、乱序多选自动去分隔符并排序（如 `D、B，A` → `ABD`）
  - **自动忽略空章节**与**选项开头的勾号**（`✓` / `✔` / `√` / `☑`）
  - 导出的错题 `.docx` 附带 `错选：` 行方便复盘，重新导入时自动跳过该行、无损导入
- **跨设备离线同步（`PQ2:` / `PQ1:` & `.pqsync`）**：
  - 默认采用紧凑二进制 **`PQ2:`**（Deflate + Base64URL + SHA-256 校验），同库同步体积更小、零信息丢失
  - 保留 **`PQ1:`** 跨版本哈希模糊匹配格式，双端自动识别导入
  - 同步码超过 30,000 字符时自动提示导出为 `.pqsync` 文件，避免剪贴板截断
- **无损题库包（`.pqbank`）**：
  - 支持导出内部数据结构为 `.pqbank`（`PQB1` 头 + SHA-256 + zlib 压缩），可选包含当前进度与错题本或导出纯净题库
  - 双端导入入口自动识别 `.docx` 与 `.pqbank`
- **SQLite 单文件跨平台兼容**：PC 与安卓共用 `SqliteSchema` 自动建表（`PRAGMA user_version = 1`）。

### 安卓端（`app-android/`）
- Material 3 浅色 / 深色自适应界面，**无网络权限**，数据全本地存储。
- 底部三大模块：**主页**（题库列表与进度） / **导入**（自动识别 `.docx` / `.pqbank` 或一键导入内置示例题库） / **个人**（刷题统计、默认模式切换、题库管理）。
- 完整刷题链路：主页 → 题库（点击「同步/导出」进行 PQ2/PQ1 同步码、`.pqsync` 与 `.pqbank` 导入导出） → 章节列表 → **章节预览（自适应题号网格，支持分枝选择重刷本章错题 / 重刷本章全部）** → 点击题号进入刷题界面，左右滑动可切换题目。
- **三种刷题模式**：练习模式、快刷模式、**背题模式**（直看答案与解析，不改变主线 `UNDONE`/`DONE` 状态）。
- **错题本增强**：按章节筛选、**长按 1 秒进入多选并支持左侧滑动连选**、点击错题进入复盘、**独立错题练习**（不干涉主线进度）、清除已选错题、导出 `.docx`。
- **导入错误详情 / Debug**：导入结果卡片支持打开完整错误明细（段落序号、题号、原因，不截断）并一键复制。

### PC 桌面端（`app-desktop/`）
- Swing + FlatLaf 现代圆角界面，自适应屏幕尺寸并记忆窗口大小，数据保存于 `%USERPROFILE%\.quiz-app\quiz.db`。
- 拥有与安卓端一致的题库 → 章节 → 题号预览 → 刷题（练习 / 快刷 / 背题） → 错题本（每题独立勾选框、全选、清除、独立错题练习、导出 `.docx`） → 「同步/导出」（PQ2/PQ1 同步码、`.pqsync`、`.pqbank`）流程。
- **自定义快捷键**：在「个人中心 → 快捷键绑定」中可自由绑定 **上一题**（默认 `←`）、**下一题**（默认 `→`）、**提交答案**（默认 `Enter`）、**选择 A~E**（默认 `A`~`E`），支持组合键且仅在刷题页面生效。
- **Windows 安装包与独立卸载器**：基于 `jpackage` + Inno Setup 打包单文件 `.exe` 安装器，v1.2版会自动静默清理旧版注册表和文件。

---

## 目录结构

```text
PeachQuiz/
├─ core/          纯 Java 17 后端库：模型、Repository 接口、docx 解析/导出、同步/题库包编解码、QuizService、单元测试
├─ desktop/       PC 端 JDBC + SQLite Repository 实现及 SQLite 集成测试
├─ android/       安卓端 SQLiteDatabase / SQLiteOpenHelper Repository 实现
├─ app-desktop/   PC 桌面端 GUI（Swing + FlatLaf + 自定义快捷键 + Inno Setup 安装脚本）
├─ app-android/   安卓端 App（Material 3 + View + Assets 示例题库）
├─ sql/schema.sql SQLite 建表脚本（运行时自动建表，此文件供查阅）
├─ samples/       示例题库 sample-bank.docx（3 章 9 题）
└─ pom.xml        Maven 多模块根配置（core / desktop / android / app-desktop）
```

---

## 刷题与错题规则

- **三种模式**：
  - **练习模式（`PRACTICE`）**：选择答案后仅保存草稿，确认提交（`confirm=true`）才判分并返回解析。
  - **快刷模式（`QUICK`）**：单选点击即判分并返回解析（多选点提交后判分）。
  - **背题模式（`MEMORIZE`）**：直接展示正确答案与解析，不修改主线完成状态，不写入答题/错题记录。
- **题目状态**：`UNDONE` / `DONE`。获取未做题或章节预览接口绝不返回答案与解析。
- **错题本**：答错自动记录并累加 `wrongCount`；主线重刷仅将题目状态重置为 `UNDONE`，**不删除答题历史与错题记录**；错题本内的「独立错题练习」与「错题复盘」在独立上下文运行，不干涉主线进度；支持批量清除错题记录。

---

## Word 题库格式约定

仅使用**普通段落**排版（**不支持表格**）：

```text
一、计算机基础
1. 计算机中 CPU 的中文名称是？
A.中央处理器  B.显示器  C.硬盘  D.鼠标
答案：A
解析：CPU 即 Central Processing Unit，中文为中央处理器。
```

- 章节：中文数字 + 顿号（如 `一、总论`）；空章节会自动忽略。
- 题号：阿拉伯数字 + `.` 或 `．`（后紧跟数字如 `3.14` 不会被误判为题号）。
- 选项：支持单行或一行多选项，字母须按 `A, B, C...` 顺序；兼容 `A.` / `A、` / `A．`，会自动去掉选项开头的 `✓` 标记。
- 答案 / 解析：解析可留空或省略，做题和查看错题时显示“无”。兼容中英文冒号，支持多行题干与多行解析；同一行写 `答案：A 解析：...` 也可识别；导入时自动跳过错题导出附带的 `错选：` 行。

---

## 数据库与服务接口

- SQLite 单文件，含 `bank`、`chapter`、`question`、`wrong_question`、`answer_record` 五张表，详见 [sql/schema.sql](sql/schema.sql)。
- 核心入口 `app.quiz.core.service.QuizService`，所有方法统一返回 `Result<T>`（含 `success`、`code`、`message`、`data`）：

| 方法 | 说明 |
| --- | --- |
| `importBank(name, docxStream)` / `importBankAuto(name, stream)` | 事务导入 `.docx` 或自动识别 `.docx` / `.pqbank` |
| `exportBankPackage(bankId, includeProgress, out)` / `importBankPackage(name, in)` | 无损导出 / 导入 `.pqbank` 题库包 |
| `exportProgressCode(bankId[, compatHashMode])` / `importProgressCode(bankId, code)` | 导出 / 导入 `PQ2:` 紧凑同步码或 `PQ1:` 跨版本同步码 |
| `listBanks()` / `listChapters(bankId)` | 题库列表、章节及每章题数/已做/未做/错题数 |
| `listChapterQuestions(bankId, chapterId)` | 章节预览列表（不含答案与解析） |
| `getNextUndoneQuestion(bankId, chapterId?)` | 按章节与题号顺序取下一道未做题（不含答案与解析） |
| `getQuestionDetail(bankId, questionId)` / `getQuestionForMemorize(bankId, questionId)` | 刷题详情（`UNDONE` 不泄露答案）/ 背题模式详情 |
| `submitAnswer(bankId, questionId, answer, mode, confirm)` | 提交作答（支持练习 / 快刷模式） |
| `listWrongQuestions(bankId, chapterIds?[, includeResolved])` | 查询错题（含答案与解析） |
| `clearWrongQuestions(bankId, chapterIds?)` / `clearWrongQuestionsByIds(bankId, ids)` | 按章节或按题 ID 清除错题记录 |
| `resetWrongQuestionsToUndone` / `resetChapterQuestionsToUndone` / `resetSingleQuestion` | 重刷错题 / 重刷整章 / 重刷单题 |
| `exportWrongQuestions(bankId, chapterIds?, out)` / `exportWrongQuestionsByIds(...)` | 导出 `.docx` 错题（附 `错选：` 行，可重新导入） |
| `getStats(bankId?)` / `deleteBank(bankId)` | 汇总统计 / 删除题库 |

---

## 从源码构建

> 首次构建需要联网下载依赖，打包后的程序运行时完全离线。

### 后端库与 PC 端（需要 JDK 17+、Maven 3.8+）

```bash
mvn clean verify    # 清理并运行核心库（内存仓库）与 SQLite 仓库全部单元测试
mvn clean package   # 打包 jar 与 app-desktop/target/lib 运行时依赖
```

使用 JDK 17 自带的 `jpackage` 生成独立应用镜像，再通过 Inno Setup 编译带独立卸载程序（`unins000.exe`）的 `.exe` 安装包：

```powershell
# 1. 将 app-desktop/target/quiz-app-desktop-1.2.2.jar 与 target/lib/*.jar 复制到 app-desktop/target/pkg-input/
jpackage --type app-image --name QuizApp --app-version 1.2.2 `
  --input app-desktop/target/pkg-input --main-jar quiz-app-desktop-1.2.2.jar `
  --main-class app.quiz.pc.QuizPcApp --dest app-desktop/target/app-image `
  --java-options "-Dfile.encoding=UTF-8"

# 2. 使用 Inno Setup 编译单文件安装器（输出 dist/QuizApp-1.2.2-Setup.exe）
ISCC.exe app-desktop/packaging/inno/QuizApp.iss
```

### 安卓端（需要 JDK 17、Gradle 8.9、Android SDK 34）

仓库不包含本机路径配置和签名私钥，构建前请自行准备：

1. 在 `app-android/local.properties` 填写你的 SDK 路径：
   ```properties
   sdk.dir=C:\\path\\to\\android-sdk
   ```
2. 将你的签名文件放到 `app-android/release.keystore`（或修改 `app-android/app/build.gradle.kts` 中的 `signingConfigs`）。
3. 执行构建：
   ```bash
   cd app-android
   gradle assembleRelease
   ```
   产物位于 `app-android/app/build/outputs/apk/release/app-release.apk`。

---

## 其他说明

- 重新生成示例题库：在 `core` 模块运行 `app.quiz.core.TestDocx` 的 `main` 方法（参数为输出路径）。
- `QuizRepository` 实现默认按单线程使用（安卓端通过单线程 Executor 串行访问 SQLite）。
- 本项目为个人学习/离线刷题工具，仓库中不包含任何私有题库文件或签名私钥。

## 生成式AI声明

本软件在开发过程中使用了生成式 AI 工具辅助部分代码与文档的编写，所有 AI 生成内容均经开发者人工审查与测试。本软件可能存在已知或未知的缺陷，使用者应自行评估适用性。
