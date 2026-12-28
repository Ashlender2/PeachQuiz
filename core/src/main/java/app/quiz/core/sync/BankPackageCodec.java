package app.quiz.core.sync;

import app.quiz.core.model.QuestionStatus;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Lossless internal-format bank package (.pqbank) for fast, zero-loss cross-device bank transfer.
 *
 * <p>Binary layout: {@code "PQB1" (4B) + version (1B) + sha256(compressed) (32B) + zlib(payload)}.
 * Preserves bank name, chapters, questions (options, answer, explanation), and optional progress
 * & wrong-book state.
 */
public final class BankPackageCodec {
    public static final byte[] MAGIC = {'P', 'Q', 'B', '1'};
    private static final int FORMAT_VERSION = 1;
    private static final int MAX_PACKAGE_BYTES = 64 * 1024 * 1024;

    private BankPackageCodec() {
    }

    public record QuestionData(
            int orderNo,
            String stem,
            Map<String, String> options,
            String answer,
            String explanation,
            QuestionStatus status,
            String lastUserAnswer,
            Boolean isCorrect,
            Long answeredAt,
            int wrongCount,
            long lastWrongAt,
            String wrongLastUserAnswer,
            boolean resolved) {
    }

    public record ChapterData(String title, int orderNo, List<QuestionData> questions) {
    }

    public record BankData(String name, long createdAt, boolean includesProgress, List<ChapterData> chapters) {
        public int questionCount() {
            int n = 0;
            for (ChapterData c : chapters) n += c.questions().size();
            return n;
        }
    }

    public static boolean isBankPackage(byte[] header) {
        return header != null && header.length >= 4
                && header[0] == 'P' && header[1] == 'Q' && header[2] == 'B' && header[3] == '1';
    }

    public static void write(BankData bank, OutputStream out) throws IOException {
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        try (DataOutputStream dos = new DataOutputStream(raw)) {
            writeStr(dos, bank.name());
            dos.writeLong(bank.createdAt());
            dos.writeBoolean(bank.includesProgress());
            dos.writeInt(bank.chapters().size());
            for (ChapterData ch : bank.chapters()) {
                writeStr(dos, ch.title());
                dos.writeInt(ch.orderNo());
                dos.writeInt(ch.questions().size());
                for (QuestionData q : ch.questions()) {
                    dos.writeInt(q.orderNo());
                    writeStr(dos, q.stem());
                    dos.writeInt(q.options().size());
                    for (Map.Entry<String, String> opt : q.options().entrySet()) {
                        writeStr(dos, opt.getKey());
                        writeStr(dos, opt.getValue());
                    }
                    writeStr(dos, q.answer());
                    writeStr(dos, q.explanation());
                    if (bank.includesProgress()) {
                        dos.writeByte(q.status() == QuestionStatus.DONE ? 1 : 0);
                        writeNullableStr(dos, q.lastUserAnswer());
                        dos.writeByte(q.isCorrect() == null ? -1 : (q.isCorrect() ? 1 : 0));
                        dos.writeLong(q.answeredAt() == null ? 0L : q.answeredAt());
                        dos.writeInt(q.wrongCount());
                        dos.writeLong(q.lastWrongAt());
                        writeNullableStr(dos, q.wrongLastUserAnswer());
                        dos.writeBoolean(q.resolved());
                    }
                }
            }
        }
        byte[] compressed = ProgressSyncCodec.compress(raw.toByteArray());
        byte[] digest = sha256Bytes(compressed);
        out.write(MAGIC);
        out.write(FORMAT_VERSION);
        out.write(digest);
        out.write(compressed);
        out.flush();
    }

    public static BankData read(InputStream in) throws IOException {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) {
            all.write(buf, 0, n);
            if (all.size() > MAX_PACKAGE_BYTES) {
                throw new IOException("题库包文件过大");
            }
        }
        byte[] bytes = all.toByteArray();
        if (bytes.length < 37 || !isBankPackage(bytes)) {
            throw new IOException("不是有效的 .pqbank 题库包文件");
        }
        int ver = bytes[4] & 0xFF;
        if (ver != FORMAT_VERSION) {
            throw new IOException("不支持的 .pqbank 版本: " + ver);
        }
        byte[] expectedDigest = Arrays.copyOfRange(bytes, 5, 37);
        byte[] compressed = Arrays.copyOfRange(bytes, 37, bytes.length);
        byte[] actualDigest = sha256Bytes(compressed);
        if (!Arrays.equals(expectedDigest, actualDigest)) {
            throw new IOException("SHA256 校验失败：.pqbank 文件已损坏或被篡改");
        }
        byte[] payload;
        try {
            payload = ProgressSyncCodec.decompress(compressed);
        } catch (IllegalArgumentException e) {
            throw new IOException(e.getMessage(), e);
        }

        try (DataInputStream dis = new DataInputStream(new ByteArrayInputStream(payload))) {
            String name = readStr(dis);
            long createdAt = dis.readLong();
            boolean includesProgress = dis.readBoolean();
            int chCount = dis.readInt();
            List<ChapterData> chapters = new ArrayList<>(Math.min(chCount, 256));
            for (int ci = 0; ci < chCount; ci++) {
                String chTitle = readStr(dis);
                int chOrder = dis.readInt();
                int qCount = dis.readInt();
                List<QuestionData> questions = new ArrayList<>(Math.min(qCount, 1024));
                for (int qi = 0; qi < qCount; qi++) {
                    int qOrder = dis.readInt();
                    String stem = readStr(dis);
                    int optCount = dis.readInt();
                    Map<String, String> opts = new LinkedHashMap<>();
                    for (int oi = 0; oi < optCount; oi++) {
                        opts.put(readStr(dis), readStr(dis));
                    }
                    String answer = readStr(dis);
                    String explanation = readStr(dis);

                    QuestionStatus status = QuestionStatus.UNDONE;
                    String lastUserAnswer = null;
                    Boolean isCorrect = null;
                    Long answeredAt = null;
                    int wrongCount = 0;
                    long lastWrongAt = 0L;
                    String wrongLastAns = null;
                    boolean resolved = false;
                    if (includesProgress) {
                        status = dis.readByte() == 1 ? QuestionStatus.DONE : QuestionStatus.UNDONE;
                        lastUserAnswer = readNullableStr(dis);
                        byte ic = dis.readByte();
                        isCorrect = ic < 0 ? null : (ic == 1);
                        long at = dis.readLong();
                        answeredAt = at == 0L ? null : at;
                        wrongCount = dis.readInt();
                        lastWrongAt = dis.readLong();
                        wrongLastAns = readNullableStr(dis);
                        resolved = dis.readBoolean();
                    }
                    questions.add(new QuestionData(qOrder, stem, opts, answer, explanation,
                            status, lastUserAnswer, isCorrect, answeredAt,
                            wrongCount, lastWrongAt, wrongLastAns, resolved));
                }
                chapters.add(new ChapterData(chTitle, chOrder, questions));
            }
            return new BankData(name, createdAt, includesProgress, chapters);
        }
    }

    private static void writeStr(DataOutputStream out, String s) throws IOException {
        byte[] b = (s == null ? "" : s).getBytes(StandardCharsets.UTF_8);
        out.writeInt(b.length);
        out.write(b);
    }

    private static String readStr(DataInputStream in) throws IOException {
        int len = in.readInt();
        if (len < 0 || len > 16 * 1024 * 1024) throw new IOException("字符串长度异常: " + len);
        byte[] b = new byte[len];
        in.readFully(b);
        return new String(b, StandardCharsets.UTF_8);
    }

    private static void writeNullableStr(DataOutputStream out, String s) throws IOException {
        if (s == null) {
            out.writeInt(-1);
        } else {
            writeStr(out, s);
        }
    }

    private static String readNullableStr(DataInputStream in) throws IOException {
        int len = in.readInt();
        if (len == -1) return null;
        if (len < 0 || len > 16 * 1024 * 1024) throw new IOException("字符串长度异常: " + len);
        byte[] b = new byte[len];
        in.readFully(b);
        return new String(b, StandardCharsets.UTF_8);
    }

    private static byte[] sha256Bytes(byte[] data) {
        try {
            return java.security.MessageDigest.getInstance("SHA-256").digest(data);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
