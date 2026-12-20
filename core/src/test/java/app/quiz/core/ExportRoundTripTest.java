package app.quiz.core;

import app.quiz.core.export.DocxBankWriter;
import app.quiz.core.parser.DocxBankParser;
import app.quiz.core.parser.DocxReader;
import app.quiz.core.parser.ParsedBank;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExportRoundTripTest {

    @Test
    void parseWriteParseIsLossless() throws IOException {
        ParsedBank.Result first = new DocxBankParser().parse(new ByteArrayInputStream(TestDocx.sampleDocx()));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        new DocxBankWriter().write(first.chapters(), out);
        ParsedBank.Result second = new DocxBankParser().parse(new ByteArrayInputStream(out.toByteArray()));
        assertTrue(second.errors().isEmpty());
        assertEquals(first.chapters(), second.chapters()); // records: deep equality incl. multi-line stem/explanation
    }

    @Test
    void specialCharactersSurvive() throws IOException {
        Map<String, String> opts = new LinkedHashMap<>();
        opts.put("A", "a < b && c > d");
        opts.put("B", "多行选项\n第二行");
        ParsedBank.Chapter ch = new ParsedBank.Chapter("一、特殊 & <字符>", 1, List.of(
                new ParsedBank.Question(7, "题干 \"引号\" & <tag>\n第二行", opts, "AB", "解析 & 说明\n第二段")));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        new DocxBankWriter().write(List.of(ch), out);

        // well-formed document.xml readable by the zip reader
        String xml = DocxReader.readDocumentXml(new ByteArrayInputStream(out.toByteArray()));
        assertTrue(xml.contains("&amp;") && xml.contains("&lt;"));

        ParsedBank.Result back = new DocxBankParser().parse(new ByteArrayInputStream(out.toByteArray()));
        assertTrue(back.errors().isEmpty(), back.errors().toString());
        assertEquals(List.of(ch), back.chapters());
    }
}
