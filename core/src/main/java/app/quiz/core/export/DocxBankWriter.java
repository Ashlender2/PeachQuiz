package app.quiz.core.export;

import app.quiz.core.parser.ParsedBank;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Writes chapters/questions as a minimal .docx (ZIP + hand-built XML), in exactly the layout the
 * parser reads: chapter line, "N. stem", one option per paragraph, "答案：", "解析：".
 */
public class DocxBankWriter {

    private static final String CONTENT_TYPES =
            "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                    + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                    + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                    + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                    + "<Override PartName=\"/word/document.xml\" "
                    + "ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>"
                    + "</Types>";

    private static final String RELS =
            "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                    + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                    + "<Relationship Id=\"rId1\" "
                    + "Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" "
                    + "Target=\"word/document.xml\"/></Relationships>";

    /** Does not close {@code out}. */
    public void write(List<ParsedBank.Chapter> chapters, OutputStream out) throws IOException {
        StringBuilder body = new StringBuilder();
        for (ParsedBank.Chapter c : chapters) {
            paragraph(body, c.title());
            for (ParsedBank.Question q : c.questions()) {
                lines(body, q.orderNo() + ". ", q.stem());
                for (Map.Entry<String, String> o : q.options().entrySet()) {
                    lines(body, o.getKey() + ". ", o.getValue());
                }
                paragraph(body, "答案：" + q.answer());
                if (q.lastWrongAnswer() != null && !q.lastWrongAnswer().trim().isEmpty()) {
                    paragraph(body, "错选：" + q.lastWrongAnswer().trim());
                }
                lines(body, "解析：", q.explanation());
            }
        }
        String doc = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\">"
                + "<w:body>" + body + "</w:body></w:document>";

        ZipOutputStream zout = new ZipOutputStream(out);
        put(zout, "[Content_Types].xml", CONTENT_TYPES);
        put(zout, "_rels/.rels", RELS);
        put(zout, "word/document.xml", doc);
        zout.finish();
        zout.flush();
    }

    private static void put(ZipOutputStream z, String name, String content) throws IOException {
        z.putNextEntry(new ZipEntry(name));
        z.write(content.getBytes(StandardCharsets.UTF_8));
        z.closeEntry();
    }

    /** First line gets the prefix, following lines become continuation paragraphs. */
    private static void lines(StringBuilder body, String prefix, String text) {
        String[] parts = text.split("\n", -1);
        paragraph(body, prefix + parts[0]);
        for (int i = 1; i < parts.length; i++) {
            if (!parts[i].trim().isEmpty()) {
                paragraph(body, parts[i]);
            }
        }
    }

    private static void paragraph(StringBuilder body, String text) {
        body.append("<w:p><w:r><w:t xml:space=\"preserve\">").append(escape(text)).append("</w:t></w:r></w:p>");
    }

    static String escape(String s) {
        StringBuilder sb = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&': sb.append("&amp;"); break;
                case '<': sb.append("&lt;"); break;
                case '>': sb.append("&gt;"); break;
                case '"': sb.append("&quot;"); break;
                default:
                    boolean ok = c == '\t' || c == '\n' || c == '\r' || (c >= 0x20 && c != 0xFFFE && c != 0xFFFF);
                    if (ok) {
                        sb.append(c);
                    }
            }
        }
        return sb.toString();
    }
}
