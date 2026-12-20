# PeachQuiz（静心刷题）

纯离线、无网络访问、无用户系统的刷题应用与后端库，**PC 端与安卓端共用同一套纯 Java 核心业务逻辑、`.docx` 解析/导出器与 SQLite 表结构**。

- 仓库：https://github.com/Ashlender2/PeachQuiz
- 安装包下载：[GitHub Releases](https://github.com/Ashlender2/PeachQuiz/releases)（提供已签名 Android `.apk` 与内置 JRE 的 Windows `.exe` 安装包，开箱即用）

---

## 功能亮点

### 共享后端库（`core` / `desktop` / `android`）
- **纯 Java 17 核心模块**，零第三方运行时依赖，不引入 Apache POI，不启动 HTTP 服务。
- **`.docx` 解析**：基于 `ZipInputStream` + 字符串状态机读取 `word/document.xml`，支持：
  - 章节行（`一、`）、题号行（`1.`）、多行题干、多行解析、一行多选项、选项字母 `A.` / `A、` / `A．`
  - 答案兼容中英文冒号、乱序多选自动去分隔符并排序（如 `D、B，A` → `ABD`）
  - **自动忽略空章节**（避免首页目录被识别成 0 题空章）
  - **自动过滤选项开头的勾号**（`✓` / `✔` / `√` / `☑`）
  - 缺题干/选项/答案/解析的题目跳过并记录段落序号、题号与原因
- **`.docx` 导出**：ZIP + 手拼 XML，格式与导入完全一致，导出的错题可无损重新导入。
- **SQLite 单文件跨平台兼容**：PC 与安卓共用 `SqliteSchema` 自动建表（`PRAGMA user_version = 1`）。

### 安卓端（`app-android/`）
- Material 3 浅色 / 深色自适应界面，**无网络权限**，数据全本地存储。
- 底部三大模块：**主页**（题库列表与进度） / **导入**（系统文件选择器或一键导入内置示例题库） / **个人**（刷题统计、默认模式切换、题库管理）。
- 完整刷题链路：主页 → 题库 → 章节列表 → **章节预览（题号网格按未做/答对/答错着色）** → 点击题号进入刷题界面。
- `UNDONE` 仅显示题目和选项；`DONE` 页内显示对错、答案与解析并高亮选项，支持单题重刷与上下题切换。
- 尽量减少弹窗打扰：提示采用页内卡片或 Snackbar，仅破坏性操作（删除题库、重刷整章）弹窗确认。
- **导入错误详情 / Debug**：导入结果卡片支持打开完整错误明细（段落序号、题号、原因，不截断）并一键复制。
- **错题本**：按章节多选筛选、重刷选中章节错题、通过系统 SAF 导出 `.docx`。

### PC 桌面端（`app-desktop/`）
- Swing + FlatLaf 现代圆角界面，左侧导航栏（题库主页 / 导入题库 / 个人中心），数据保存于 `%USERPROFILE%\.quiz-app\quiz.db`。
- 拥有与安卓端一致的题库 → 章节 → 题号预览 → 刷题 → 错题本导出流程，以及 **导入错误详情 / Debug** 弹窗（支持一键复制）。
- **自定义快捷键**：在「个人中心 → 快捷键绑定」中可自由绑定 **上一题**（默认 `←`）、**下一题**（默认 `→`）、**提交答案**（默认 `Enter`）、**选择 A~E**（默认 `A`~`E`），支持组合键并自动持久化。

---

## 目录结构

```text
PeachQuiz/
├─ core/          纯 Java 17 后端库：模型、Repository 接口、docx 解析/导出、QuizService、单元测试
├─ desktop/       PC 端 JDBC + SQLite Repository 实现及 SQLite 集成测试
├─ android/       安卓端 SQLiteDatabase / SQLiteOpenHelper Repository 实现
├─ app-desktop/   PC 桌面端 GUI（Swing + FlatLaf + 自定义快捷键）
├─ app-android/   安卓端 App（Material 3 + View + Assets 示例题库）
├─ sql/schema.sql SQLite 建表脚本（运行时自动建表，此文件供查阅）
├─ samples/       示例题库 sample-bank.docx（3 章 9 题）
└─ pom.xml        Maven 多模块根配置（core / desktop / android / app-desktop）
```

---

## 刷题与错题规则

- **两种模式**：
  - **练习模式（`PRACTICE`）**：选择答案后仅保存草稿，确认提交（`confirm=true`）才判分并返回解析。
  - **快刷模式（`QUICK`）**：单选点击即判分并返回解析（多选点提交后判分）。
- **题目状态**：`UNDONE` / `DONE`。获取未做题或章节预览接口绝不返回答案与解析。
- **错题本**：答错自动记录并累加 `wrongCount`；重刷仅将题目状态重置为 `UNDONE`，**不删除答题历史与错题记录**，也不影响未选中的题或已答对的题；重刷答对后保留错题记录并标记 `resolved=true`，默认错题本列表、统计与导出仅包含未 `resolved` 的记录。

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
- 答案 / 解析：兼容中英文冒号，支持多行题干与多行解析；同一行写 `答案：A 解析：...` 也可识别。

---

## 数据库与服务接口

- SQLite 单文件，含 `bank`、`chapter`、`question`、`wrong_question`、`answer_record` 五张表，详见 [sql/schema.sql](sql/schema.sql)。
- 核心入口 `app.quiz.core.service.QuizService`，所有方法统一返回 `Result<T>`（含 `success`、`code`、`message`、`data`）：

| 方法 | 说明 |
| --- | --- |
| `importBank(name, docxStream)` | 事务导入题库，返回 `ImportResult`（含成功数、跳过数与全部错误明细） |
| `listBanks()` / `listChapters(bankId)` | 题库列表、章节及每章题数/已做/未做/错题数 |
| `listChapterQuestions(bankId, chapterId)` | 章节预览列表（不含答案与解析） |
| `getNextUndoneQuestion(bankId, chapterId?)` | 按章节与题号顺序取下一道未做题（不含答案与解析） |
| `getQuestionDetail(bankId, questionId)` | `UNDONE` 仅返回题目；`DONE` 同时返回作答结果、标准答案与解析 |
| `submitAnswer(bankId, questionId, answer, mode, confirm)` | 提交作答（支持练习 / 快刷模式） |
| `listWrongQuestions(bankId, chapterIds?[, includeResolved])` | 查询错题（含答案与解析） |
| `resetWrongQuestionsToUndone(bankId, chapterIds?)` | 重刷错题（`chapterIds` 为空表示全部未解决错题） |
| `resetChapterQuestionsToUndone(bankId, chapterIds)` | 重刷指定章节全部题目 |
| `resetSingleQuestion(bankId, questionId)` | 重刷单题 |
| `getStats(bankId?)` / `deleteBank(bankId)` | 汇总统计 / 删除题库 |
| `exportWrongQuestions(bankId, chapterIds?, out)` | 分章节导出 `.docx`（格式可重新导入） |

---

## 从源码构建

> 首次构建需要联网下载依赖，打包后的程序运行时完全离线。

### 后端库与 PC 端（需要 JDK 17+、Maven 3.8+）

```bash
mvn verify          # 编译并运行核心库（内存仓库）与 SQLite 仓库全部测试
mvn package         # 打包 jar 与 app-desktop/target/lib 运行时依赖
```

使用 JDK 17 自带的 `jpackage`（Windows 需安装 WiX 3.x）生成包含精简 JRE 的 `.exe` 安装包：

```powershell
# 将 app-desktop/target/quiz-app-desktop-1.0.0.jar 与 target/lib/*.jar 复制到 pkg-input/
jpackage --type exe --name QuizApp --app-version 1.0.0 `
  --input pkg-input --main-jar quiz-app-desktop-1.0.0.jar `
  --main-class app.quiz.pc.QuizPcApp --dest dist `
  --win-dir-chooser --win-shortcut --win-menu `
  --java-options "-Dfile.encoding=UTF-8"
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
