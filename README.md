# 离线刷题后端库 (quiz)

纯离线、非 Web 的刷题后端，PC 与安卓共用同一套业务代码。只含库，无界面、无 HTTP、无网络访问、无用户系统。

```
quiz/
├─ core/      纯 Java 17：模型、Repository 接口、docx 解析(ZIP+状态机)、docx 导出、QuizService
├─ desktop/   PC：JDBC + SQLite 实现 (sqlite-jdbc)
├─ android/   安卓：SQLiteDatabase 实现 + SQLiteOpenHelper
├─ sql/schema.sql         建表脚本（运行时自动建表，见下）
└─ samples/sample-bank.docx  示例题库（3 章 9 题）
```

## 构建与测试

```
mvn verify          # 需要 JDK 17+、Maven 3.8+；首次构建需联网下载依赖，运行时完全离线
```

测试包含：解析器单元测试 (`DocxBankParserTest`)、导出→重新导入测试 (`ExportRoundTripTest`、
`AbstractQuizServiceTest#exportedWrongQuestionsCanBeReimported`)、刷题/错题/重刷业务测试
（同一套测试分别跑在内存仓库和真实 SQLite 仓库上）。

## 快速使用（PC）

```java
QuizService quiz = DesktopQuiz.open(Path.of("quiz.db"));           // 自动建表
Result<ImportResult> imp = quiz.importBank("计算机基础", new FileInputStream("sample-bank.docx"));
long bankId = imp.data.bankId();

NextQuestion n = quiz.getNextUndoneQuestion(bankId, null).data;     // 不含答案/解析
SubmitResult r = quiz.submitAnswer(bankId, n.question().id(), "B", AnswerMode.QUICK, false).data;
// r.isCorrect(), r.correctAnswer(), r.explanation(), r.next()

quiz.resetWrongQuestionsToUndone(bankId, List.of());                // 重刷全部错题
quiz.exportWrongQuestions(bankId, List.of(chapterId1, chapterId2), new FileOutputStream("wrong.docx"));
```

## Word 题库格式

只使用**普通段落**（每行一个段落，或用 Shift+Enter 软换行，均可）。**不支持表格**：表格单元格内的段落会被当作
普通段落按出现顺序展开，版式不可靠，请不要使用表格排版。

```
（文件开头、第一道题之前的标题等文字会被忽略）
一、计算机基础                      ← 章节：中文数字 + 顿号（标题原样保存，含“一、”）
1. 计算机中 CPU 的中文名称是？      ← 题号：阿拉伯数字 + 点（. 或 ．），其后为题干
（题干可以有多行）
A.中央处理器  B.显示器  C.硬盘  D.鼠标   ← 选项：A. A、 A． 均可；一行多个选项按 A,B,C... 顺序切分
B、...                              ← 一个选项也可以单独占一行，续行会并入上一个选项
答案：A                              ← 中英文冒号均可；多选 "D、B，A" / "a,b" → 去分隔符、转大写、排序 → "ABD"
解析：...                            ← 可跨多段；同一行写 "答案：A 解析：..." 也可
```

状态机：`IDLE → STEM → OPTIONS → ANSWER → EXPLANATION`。遇到章节行、下一个题号行或文件结束时提交当前题。
不是新标记的行追加到当前状态所在的部分（题干 / 选项 / 答案 / 解析）。空段落忽略。

注意：
* 选项字母必须按 A、B、C… 顺序出现，题干/选项文字里偶然出现的 “C.” 不会被误切。
* 题号后紧跟数字的（如 `3.14`、`2.5倍`）不会被当成题号；但题干/解析的**续行**若以 `数字.` 开头会被当成新题，请避免。
* 题干/解析/选项中以 `一、` 开头的行会被当作章节，以 `答案：`/`解析：` 开头的行会被当作标记。
* 第一章之前就出现题目时，归入默认章节 `一、未分类`。

### 失败处理
缺题干、缺选项（或不足 2 个）、缺答案、答案不在选项范围内、缺解析的题目**被跳过**，其余照常入库。
`ImportResult` 返回 `questionCount`（成功数）、`failedCount`（失败数）、`errors`（每项含**段落序号**
(1-based，该题起始段落)、题号、原因）。一道有效题都没有时返回失败（`NO_QUESTIONS`），不创建题库。
非 docx / 损坏文件返回 `INVALID_DOCX`。

## 服务接口 (`app.quiz.core.service.QuizService`)

所有方法返回 `Result<T>`：`success`、`code`（`OK` / `NOT_FOUND` / `INVALID_ARGUMENT` / `INVALID_ANSWER` /
`ALREADY_DONE` / `INVALID_DOCX` / `NO_QUESTIONS` / `NO_WRONG_QUESTIONS` / `IO_ERROR` / `INTERNAL_ERROR`）、`message`、`data`。

| 方法 | 说明 |
|---|---|
| `importBank(name, docxStream)` | 导入，题库名由调用方传入；在一个事务内入库 |
| `listBanks()` | 题库列表 |
| `listChapters(bankId)` | 章节 + 每章 `totalCount/doneCount/undoneCount/wrongCount` |
| `getNextUndoneQuestion(bankId, chapterId?)` | 按章节序、题号序取第一道 UNDONE 题 + 进度；**`QuestionView` 类型上根本没有答案/解析字段**。`question==null` 表示范围内已全部做完 |
| `submitAnswer(bankId, questionId, answer, mode, confirm)` | 见下 |
| `listWrongQuestions(bankId, chapterIds?[, includeResolved])` | 错题（含答案和解析，用于复习） |
| `resetWrongQuestionsToUndone(bankId, chapterIds?)` | 重刷错题，`chapterIds` 为空 = 全部错题；返回重置题数 |
| `resetChapterQuestionsToUndone(bankId, chapterIds)` | 重刷整章（`chapterIds` 不能为空） |
| `exportWrongQuestions(bankId, chapterIds?, out)` | 导出 .docx（不关闭 `out`）；无错题返回 `NO_WRONG_QUESTIONS` |

`submitAnswer`：
* `QUICK`：忽略 `confirm`，立即判分。
* `PRACTICE`：`confirm=false` 只保存选择（`graded=false`，不判分、不改状态、无答案/解析）；`confirm=true` 判分并返回解析。
* 答案先规范化（大小写、全角、分隔符、排序、去重）再与标准答案精确匹配；字母不在选项范围内返回 `INVALID_ANSWER`。
* 判分后：题目置 DONE，写入 `AnswerRecord`；答错写入/更新 `WrongQuestion`（`wrongCount++`）。
* 已 DONE 的题再提交返回 `ALREADY_DONE`（须先重刷）。
* 返回的 `next`：优先同章下一道 UNDONE 题，本章做完则取全库下一道。

## 错题与重刷策略

* 答错 → 创建/更新 `WrongQuestion`：`wrongCount+1`、`lastWrongAt`、`lastUserAnswer`、`resolved=false`。
* **重刷 = 仅把题目 `status` 置回 UNDONE**。不删除 `AnswerRecord`、`WrongQuestion`、`lastUserAnswer/isCorrect/answeredAt`，不影响范围外的题；已做且答对的题在“重刷错题”时不受影响。
* **重刷后答对**：保留错题记录并标记 `resolved=true`（`wrongCount` 保留）；再次答错则 `resolved=false`、`wrongCount` 继续累加。
* “错题本”默认指 **未 resolved** 的记录：章节统计的 `wrongCount`、`listWrongQuestions`、`resetWrongQuestionsToUndone`、`exportWrongQuestions` 都只处理它们（`listWrongQuestions(..., true)` 可包含已解决的）。
  所以刚被重刷、尚未重新作答的错题仍在错题本里，答对后才移出。

## 导出

`exportWrongQuestions` 按章节顺序、题号顺序输出，章节标题原样（含“一、”）、保留原题号，选项一行一个，
`答案：`、`解析：` 格式与导入完全一致，因此可直接再次 `importBank`（测试验证了往返无损，含多行题干/解析、`& < >` 等特殊字符）。
导出生成的是最小合法 docx（`[Content_Types].xml`、`_rels/.rels`、`word/document.xml`），Word/WPS 可打开。

## 数据库

SQLite 单文件。表：`bank / chapter / question / wrong_question / answer_record`，见 [sql/schema.sql](sql/schema.sql)。
建表语句唯一来源是 `core` 的 `SqliteSchema`（PC 与安卓都调用它自动建表，`PRAGMA user_version=1`），
两端 SQL 相同，因此 **`.db` 文件可在 PC 与安卓之间直接拷贝使用**。选项以 JSON 对象存于 `question.options`，时间为毫秒时间戳。

## 双端适配说明

| 层 | 共用/分端 | 说明 |
|---|---|---|
| 业务 `QuizService`、状态机、导出 | core 共用 | 只用 `java.*`，无平台 API；使用了 `record`/`List.of`（Java 17；安卓需 AGP 8+ 的 desugaring，Android Studio 默认支持） |
| 解析 `BankParser` → `DocxBankParser` | core 共用 | `ZipInputStream` + 字符串/正则状态机，无 POI、无 DOM/SAX |
| 数据 `QuizRepository` | 分端 | PC: `SqliteQuizRepository`(JDBC)；安卓: `AndroidQuizRepository`(SQLiteDatabase) |

安卓使用：把 `quiz-core` 作为依赖，将 `android/src` 下两个类放进你的 Android library/app 模块：

```java
SQLiteDatabase db = new QuizOpenHelper(context, "quiz.db").getWritableDatabase();
QuizService quiz = new QuizService(new AndroidQuizRepository(db));   // 请在后台线程调用
quiz.importBank("题库名", contentResolver.openInputStream(uri));
```

本仓库的 `android` 模块只针对 android.jar 桩编译通过（确保 API 用法正确），**没有在真机/模拟器上运行**。
如需 Room，只需另写一个 `QuizRepository` 实现，业务层无需改动。

## 其他说明

* 单线程使用：Repository 实现不是线程安全的，请在同一后台线程或自行加锁。
* 大文件：`document.xml` 读入内存（上限 128MB）后用正则切段，普通题库（数千题）毫无压力。
* 重新生成示例题库：`mvn -q -pl core test-compile` 后运行 `app.quiz.core.TestDocx` 的 `main`（参数为输出路径）。
