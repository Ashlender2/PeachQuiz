package app.quiz.core;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Builds Word-like .docx files for tests (runs split mid-text, pPr/rPr noise, soft breaks), and
 * holds the sample question bank. Run main(path) to (re)generate samples/sample-bank.docx.
 */
public final class TestDocx {
    private TestDocx() {
    }

    /** "\n" inside a paragraph becomes a <w:br/>. Empty strings become empty paragraphs. */
    public static byte[] build(List<String> paragraphs) {
        StringBuilder body = new StringBuilder();
        for (String p : paragraphs) {
            if (p.isEmpty()) {
                body.append("<w:p/><w:p><w:pPr><w:jc w:val=\"left\"/></w:pPr></w:p>");
                continue;
            }
            body.append("<w:p><w:pPr><w:spacing w:after=\"0\"/></w:pPr>");
            String[] lines = p.split("\n", -1);
            for (int li = 0; li < lines.length; li++) {
                if (li > 0) {
                    body.append("<w:r><w:br/></w:r>");
                }
                String text = lines[li];
                int cut = text.length() / 2; // split into two runs on purpose
                body.append("<w:r><w:rPr><w:b/></w:rPr><w:t>").append(esc(text.substring(0, cut))).append("</w:t></w:r>");
                body.append("<w:proofErr w:type=\"spellStart\"/>");
                body.append("<w:r><w:t xml:space=\"preserve\">").append(esc(text.substring(cut))).append("</w:t></w:r>");
            }
            body.append("</w:p>");
        }
        String doc = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:body>"
                + body + "<w:sectPr/></w:body></w:document>";
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            try (ZipOutputStream z = new ZipOutputStream(bos)) {
                z.putNextEntry(new ZipEntry("[Content_Types].xml"));
                z.write("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"/>".getBytes(StandardCharsets.UTF_8));
                z.closeEntry();
                z.putNextEntry(new ZipEntry("word/document.xml"));
                z.write(doc.getBytes(StandardCharsets.UTF_8));
                z.closeEntry();
            }
            return bos.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    // ------------------------------------------------------------------ sample bank

    /** 3 chapters x 3 questions. Answers: 1-1 A, 1-2 ABD, 1-3 B, 2-1 B, 2-2 ABC, 2-3 C, 3-1 A, 3-2 C, 3-3 ABD. */
    public static List<String> sampleParagraphs() {
        return List.of(
                "示例题库（用于测试与演示）",
                "",
                "一、计算机基础",
                "1. 计算机中 CPU 的中文名称是？",
                "A.中央处理器  B.显示器  C.硬盘  D.鼠标",
                "答案：A",
                "解析：CPU 即 Central Processing Unit，中文为中央处理器。",
                "2. 下列属于输入设备的有（    ）。",
                "A、键盘",
                "B．鼠标",
                "C.显示器",
                "D.扫描仪",
                "答案：D、B，A",
                "解析：显示器属于输出设备，其余均为输入设备。",
                "3. 二进制数 1010 转换为十进制数是多少？",
                "（提示：按位权展开）",
                "A.8",
                "B.10",
                "C.12",
                "D.14",
                "答案：B",
                "解析：1×8 + 0×4 + 1×2 + 0×1 = 10。",
                "所以答案为 10。",
                "二、网络基础",
                "1. HTTP 协议默认使用的端口是？",
                "A.21  B.80  C.443  D.3306",
                "答案：B",
                "解析：HTTP 默认 80，HTTPS 默认 443。",
                "2. 下列属于私有 IP 地址的有（    ）。",
                "A.10.0.0.1",
                "B.172.16.0.1",
                "C.192.168.1.1",
                "D.8.8.8.8",
                "答案:ABC",
                "解析:10/8、172.16/12、192.168/16 均为私有地址段；8.8.8.8 是公网地址。",
                "3. OSI 七层模型中，负责端到端传输的是？",
                "A.物理层",
                "B.网络层",
                "C.传输层",
                "D.应用层",
                "答案：C",
                "解析：传输层（TCP/UDP）负责端到端通信。",
                "三、数据库",
                "1. SQL 中用于查询数据的关键字是？",
                "A.SELECT  B.INSERT  C.UPDATE  D.DELETE",
                "答案：A",
                "解析：SELECT 用于查询，其余分别为插入、更新、删除。",
                "2. 事务 ACID 特性中的 I 指的是？",
                "A.原子性",
                "B.一致性",
                "C.隔离性",
                "D.持久性",
                "答案：C",
                "解析：ACID = Atomicity, Consistency, Isolation, Durability。",
                "3. 下列属于关系型数据库的有（    ）。",
                "A.MySQL",
                "B.SQLite",
                "C.Redis",
                "D.PostgreSQL",
                "答案：ABD",
                "解析：Redis 是键值型 NoSQL 数据库。");
    }

    public static byte[] sampleDocx() {
        return build(sampleParagraphs());
    }

    public static void main(String[] args) throws IOException {
        Path out = Path.of(args.length > 0 ? args[0] : "samples/sample-bank.docx");
        if (out.getParent() != null) {
            Files.createDirectories(out.getParent());
        }
        Files.write(out, sampleDocx());
        System.out.println("written " + out.toAbsolutePath());
    }
}
