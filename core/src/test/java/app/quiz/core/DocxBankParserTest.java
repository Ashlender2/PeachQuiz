package app.quiz.core;

import app.quiz.core.parser.DocxBankParser;
import app.quiz.core.parser.DocxReader;
import app.quiz.core.parser.ParagraphStateMachine;
import app.quiz.core.parser.ParsedBank;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DocxBankParserTest {

    private final ParagraphStateMachine machine = new ParagraphStateMachine();

    private static ParsedBank.Result parseDocx(List<String> paragraphs) throws IOException {
        return new DocxBankParser().parse(new ByteArrayInputStream(TestDocx.build(paragraphs)));
    }

    @Test
    void parsesSampleDocx() throws IOException {
        ParsedBank.Result r = new DocxBankParser().parse(new ByteArrayInputStream(TestDocx.sampleDocx()));
        assertTrue(r.errors().isEmpty(), r.errors().toString());
        assertEquals(3, r.chapters().size());
        assertEquals(9, r.questionCount());
        assertEquals("一、计算机基础", r.chapters().get(0).title());
        assertEquals("二、网络基础", r.chapters().get(1).title());
        assertEquals("三、数据库", r.chapters().get(2).title());

        ParsedBank.Question q1 = r.chapters().get(0).questions().get(0);
        assertEquals(1, q1.orderNo());
        assertEquals("计算机中 CPU 的中文名称是？", q1.stem());
        assertEquals(List.of("A", "B", "C", "D"), List.copyOf(q1.options().keySet()));
        assertEquals("中央处理器", q1.options().get("A")); // several options on one line
        assertEquals("鼠标", q1.options().get("D"));
        assertEquals("A", q1.answer());
        assertTrue(q1.explanation().startsWith("CPU 即"));

        ParsedBank.Question q2 = r.chapters().get(0).questions().get(1);
        assertEquals("键盘", q2.options().get("A"));   // "A、"
        assertEquals("鼠标", q2.options().get("B"));   // "B．" full-width dot
        assertEquals("ABD", q2.answer());              // "D、B，A" -> sorted, separators removed

        ParsedBank.Question q3 = r.chapters().get(0).questions().get(2);
        assertEquals("二进制数 1010 转换为十进制数是多少？\n（提示：按位权展开）", q3.stem()); // multi-line stem
        assertEquals("1×8 + 0×4 + 1×2 + 0×1 = 10。\n所以答案为 10。", q3.explanation());     // multi-line explanation

        ParsedBank.Question n2 = r.chapters().get(1).questions().get(1);
        assertEquals("ABC", n2.answer());              // ASCII colon, no space
        assertTrue(n2.explanation().startsWith("10/8"));
        assertEquals("10.0.0.1", n2.options().get("A"));
    }

    @Test
    void joinsRunsAndUnescapesEntities() throws IOException {
        List<String> paras = DocxReader.extractParagraphs(
                "<w:body><w:p><w:r><w:t>A &amp; B</w:t></w:r><w:r><w:t xml:space=\"preserve\"> &lt;C&gt;</w:t></w:r>"
                        + "<w:r><w:tab/></w:r><w:r><w:t>&#x4E2D;</w:t></w:r></w:p><w:p/><w:p><w:pPr/></w:p></w:body>");
        assertEquals(2, paras.size()); // self-closing <w:p/> carries no text and is skipped
        assertEquals("A & B <C> 中", paras.get(0));
        assertEquals("", paras.get(1));
    }

    @Test
    void softLineBreakInsideParagraphActsAsSeparateLine() throws IOException {
        ParsedBank.Result r = parseDocx(List.of("一、章", "1. 题干\nA.甲\nB.乙\n答案：A\n解析：因为"));
        assertTrue(r.errors().isEmpty(), r.errors().toString());
        assertEquals("甲", r.chapters().get(0).questions().get(0).options().get("A"));
    }

    @Test
    void reportsMissingPartsWithParagraphIndex() {
        ParsedBank.Result r = machine.parse(List.of(
                "一、章节",                         // 1
                "1. 缺答案", "A.甲", "B.乙", "解析：x",   // 2-5
                "2. 缺解析", "A.甲", "B.乙", "答案：A",   // 6-9
                "3. 缺选项", "答案：A", "解析：x",        // 10-12
                "4.", "A.甲", "B.乙", "答案：A", "解析：x", // 13-17 (empty stem)
                "5. 答案越界", "A.甲", "B.乙", "答案：C", "解析：x", // 18-22
                "6. 正常", "A.甲", "B.乙", "答案：B", "解析：ok"));  // 23-27
        assertEquals(2, r.questionCount());
        assertEquals(4, r.errors().size());
        assertEquals(2, r.errors().get(0).paragraphIndex());
        assertEquals(1, r.errors().get(0).questionNo());
        assertTrue(r.errors().get(0).reason().contains("缺少答案"));
        assertEquals(10, r.errors().get(1).paragraphIndex());
        assertTrue(r.errors().get(1).reason().contains("缺少选项"));
        assertTrue(r.errors().get(2).reason().contains("缺少题干"));
        assertEquals(13, r.errors().get(2).paragraphIndex());
        assertTrue(r.errors().get(3).reason().contains("答案"));
        var questions = r.chapters().get(0).questions();
        assertEquals(2, questions.get(0).orderNo());
        assertEquals("", questions.get(0).explanation());
        assertEquals(6, questions.get(1).orderNo());
    }

    @Test
    void ignoresBlankParagraphsAndPreambleAndFullWidthColon() {
        ParsedBank.Result r = machine.parse(List.of(
                "题库标题", "", "   ", "一、第一章", "", "1. 题", "", "A.甲", "B.乙", "", "答案：Ｂ", "解析：说明", ""));
        assertTrue(r.errors().isEmpty());
        assertEquals("B", r.chapters().get(0).questions().get(0).answer());
    }

    @Test
    void questionBeforeAnyChapterGoesToDefaultChapter() {
        ParsedBank.Result r = machine.parse(List.of("1. 题", "A.甲", "B.乙", "答案：A", "解析：x"));
        assertEquals(1, r.chapters().size());
        assertEquals("一、未分类", r.chapters().get(0).title());
    }

    @Test
    void optionLettersMustBeInSequence() {
        // "B." inside the text of option A must not start a new option when C is expected after it etc.
        ParsedBank.Result r = machine.parse(List.of("一、章", "1. 题", "A.含有 C. 字样 B.乙", "答案：A", "解析：x"));
        ParsedBank.Question q = r.chapters().get(0).questions().get(0);
        assertEquals("含有 C. 字样", q.options().get("A"));
        assertEquals("乙", q.options().get("B"));
    }

    @Test
    void decimalNumbersAreNotQuestionNumbers() {
        ParsedBank.Result r = machine.parse(List.of(
                "一、章", "1. 题干", "3.14 是圆周率", "A.甲", "B.乙", "答案：A", "解析：x", "2.5 倍的说明"));
        assertEquals(1, r.questionCount());
        assertTrue(r.chapters().get(0).questions().get(0).stem().contains("3.14 是圆周率"));
        assertTrue(r.chapters().get(0).questions().get(0).explanation().contains("2.5 倍"));
    }

    @Test
    void multiLineOptionAndInlineExplanation() {
        ParsedBank.Result r = machine.parse(List.of(
                "一、章", "1. 题", "A.甲", "续行", "B.乙", "答案：A 解析：同行解析", "第二行"));
        ParsedBank.Question q = r.chapters().get(0).questions().get(0);
        assertEquals("甲\n续行", q.options().get("A"));
        assertEquals("A", q.answer());
        assertEquals("同行解析\n第二行", q.explanation());
    }

    @Test
    void ignoresEmptyTableOfContentsChapters() {
        ParsedBank.Result r = machine.parse(List.of(
                "目 录",
                "一、总论",
                "二、病毒性皮肤病",
                "三、细菌性皮肤病",
                "一、总论",
                "1. 题干", "A.甲", "B.乙", "答案：A", "解析：ok",
                "二、病毒性皮肤病",
                "1. 题干2", "A.甲", "B.乙", "答案：B", "解析：ok"));
        assertTrue(r.errors().isEmpty(), r.errors().toString());
        assertEquals(2, r.chapters().size());
        assertEquals(1, r.chapters().get(0).orderNo());
        assertEquals("一、总论", r.chapters().get(0).title());
        assertEquals(2, r.chapters().get(1).orderNo());
        assertEquals("二、病毒性皮肤病", r.chapters().get(1).title());
    }

    @Test
    void stripsLeadingCheckmarkFromOptionText() {
        ParsedBank.Result r = machine.parse(List.of(
                "一、章", "1. 题", "A.粉剂", "B. ✓ 糊剂", "C.√ 肋间神经", "答案：B", "解析：ok"));
        assertTrue(r.errors().isEmpty(), r.errors().toString());
        assertEquals("糊剂", r.chapters().get(0).questions().get(0).options().get("B"));
        assertEquals("肋间神经", r.chapters().get(0).questions().get(0).options().get("C"));
    }

    @Test
    void skipsExportedWrongChoiceLineOnImport() {
        ParsedBank.Result r = machine.parse(List.of(
                "一、章", "1. 题干", "A.甲", "B.乙", "答案：A", "错选：B", "解析：因为选A"));
        assertTrue(r.errors().isEmpty(), r.errors().toString());
        ParsedBank.Question q = r.chapters().get(0).questions().get(0);
        assertEquals("A", q.answer());
        assertEquals("因为选A", q.explanation());
        assertEquals(null, q.lastWrongAnswer());
    }

    @Test
    void notADocxThrows() {
        assertThrows(IOException.class, () -> new DocxBankParser().parse(new ByteArrayInputStream("hello".getBytes())));
    }
}
