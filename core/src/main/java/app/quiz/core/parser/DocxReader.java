package app.quiz.core.parser;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Reads word/document.xml from a .docx (ZIP) and extracts paragraph texts. No third-party libs. */
public final class DocxReader {
    private static final long MAX_XML_BYTES = 128L * 1024 * 1024;

    private static final Pattern PARAGRAPH = Pattern.compile("<w:p(?:\\s[^>]*)?(?<!/)>(.*?)</w:p>", Pattern.DOTALL);
    // text run, tab or line break, in document order
    private static final Pattern TOKEN = Pattern.compile(
            "<w:t(?:\\s[^>]*)?(?<!/)>(.*?)</w:t>|<w:tab\\s*/>|<w:br(?:\\s[^>]*)?/>|<w:cr\\s*/>",
            Pattern.DOTALL);
    private static final Pattern ENTITY = Pattern.compile("&(#x[0-9a-fA-F]+|#[0-9]+|amp|lt|gt|quot|apos);");

    private DocxReader() {
    }

    public static String readDocumentXml(InputStream in) throws IOException {
        try (ZipInputStream zin = new ZipInputStream(in)) {
            ZipEntry e;
            while ((e = zin.getNextEntry()) != null) {
                if (e.getName().equals("word/document.xml")) {
                    ByteArrayOutputStream bos = new ByteArrayOutputStream();
                    byte[] buf = new byte[8192];
                    int n;
                    long total = 0;
                    while ((n = zin.read(buf)) > 0) {
                        total += n;
                        if (total > MAX_XML_BYTES) {
                            throw new IOException("document.xml too large");
                        }
                        bos.write(buf, 0, n);
                    }
                    return new String(bos.toByteArray(), StandardCharsets.UTF_8);
                }
            }
        }
        throw new IOException("不是有效的 .docx：缺少 word/document.xml");
    }

    /**
     * Paragraph texts in document order. Runs (<w:t>) are concatenated; a soft line break
     * (<w:br/>) becomes '\n' inside the paragraph text. Empty paragraphs are kept as "" so that
     * indices match the document; callers ignore blanks.
     */
    public static List<String> extractParagraphs(String documentXml) {
        List<String> result = new ArrayList<>();
        Matcher pm = PARAGRAPH.matcher(documentXml);
        while (pm.find()) {
            Matcher tm = TOKEN.matcher(pm.group(1));
            StringBuilder sb = new StringBuilder();
            while (tm.find()) {
                String whole = tm.group();
                if (whole.startsWith("<w:tab")) {
                    sb.append(' ');
                } else if (whole.startsWith("<w:br") || whole.startsWith("<w:cr")) {
                    sb.append('\n');
                } else {
                    sb.append(unescape(tm.group(1)));
                }
            }
            result.add(sb.toString());
        }
        return result;
    }

    public static List<String> readParagraphs(InputStream in) throws IOException {
        return extractParagraphs(readDocumentXml(in));
    }

    static String unescape(String s) {
        if (s.indexOf('&') < 0) {
            return s;
        }
        Matcher m = ENTITY.matcher(s);
        StringBuilder sb = new StringBuilder();
        int last = 0;
        while (m.find()) {
            sb.append(s, last, m.start());
            String g = m.group(1);
            switch (g) {
                case "amp": sb.append('&'); break;
                case "lt": sb.append('<'); break;
                case "gt": sb.append('>'); break;
                case "quot": sb.append('"'); break;
                case "apos": sb.append('\''); break;
                default:
                    int cp = g.charAt(1) == 'x' ? Integer.parseInt(g.substring(2), 16) : Integer.parseInt(g.substring(1));
                    sb.appendCodePoint(cp);
            }
            last = m.end();
        }
        sb.append(s, last, s.length());
        return sb.toString();
    }
}
