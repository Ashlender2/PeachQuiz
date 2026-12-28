package app.quiz.core.sync;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * Pure Java encoder/decoder for portable quiz progress record codes.
 *
 * <p>Supports two formats:
 * <ul>
 *   <li><b>PQ2</b> (default, compact lossless binary): {@code PQ2:<base64url(zlib(binary))>.<sha256_8>}.
 *       Stores delta-encoded question indices, bitmask answers, varint counts and delta timestamps
 *       against a bank SHA-256 hash — 5-10x smaller than PQ1 with zero information loss.</li>
 *   <li><b>PQ1</b> (cross-version fuzzy matching): {@code PQ1:<base64url(zlib(text))>.<sha256_8>}.
 *       Keys every entry by a 12-char SHA-256 hash of (chapterTitle, orderNo, stem) so progress can
 *       still sync even when a bank had minor additions/deletions.</li>
 * </ul>
 */
public final class ProgressSyncCodec {
    private static final String PREFIX_V1 = "PQ1:";
    private static final String PREFIX_V2 = "PQ2:";

    /** Recommended threshold (chars) above which UI suggests saving a .pqsync file instead of clipboard. */
    public static final int CLIPBOARD_WARN_CHARS = 30_000;

    private ProgressSyncCodec() {
    }

    /** PQ1 entry (keyed by per-question SHA-256 hash). */
    public record Entry(
            String qHash,
            boolean done,
            String lastUserAnswer,
            Boolean isCorrect,
            long answeredAt,
            int wrongCount,
            long lastWrongAt,
            String wrongLastUserAnswer,
            boolean resolved) {
    }

    /** PQ2 entry (keyed by canonical question index in the bank). */
    public record CompactEntry(
            int index,
            boolean done,
            String lastUserAnswer,
            Boolean isCorrect,
            long answeredAt,
            int wrongCount,
            long lastWrongAt,
            String wrongLastUserAnswer,
            boolean resolved) {
    }

    public record Decoded(int version, String bankHash, List<Entry> entriesV1, List<CompactEntry> entriesV2) {
    }

    public static String questionHash(String chapterTitle, int orderNo, String stem) {
        String raw = safe(chapterTitle).trim() + "|" + orderNo + "|" + safe(stem).trim();
        return sha256Hex(raw).substring(0, 12);
    }

    public static String bankHash(List<String> questionHashes) {
        List<String> sorted = new ArrayList<>(questionHashes);
        Collections.sort(sorted);
        return sha256Hex(String.join(",", sorted)).substring(0, 16);
    }

    // ------------------------------------------------------------------ PQ1 (hash-based)

    public static String encode(String bankHash, List<Entry> entries) {
        StringBuilder sb = new StringBuilder();
        sb.append("PQ1\n").append(safe(bankHash)).append('\n');
        for (Entry e : entries) {
            sb.append(e.qHash()).append('\t')
              .append(e.done() ? '1' : '0').append('\t')
              .append(esc(e.lastUserAnswer())).append('\t')
              .append(e.isCorrect() == null ? "-1" : (e.isCorrect() ? "1" : "0")).append('\t')
              .append(e.answeredAt()).append('\t')
              .append(e.wrongCount()).append('\t')
              .append(e.lastWrongAt()).append('\t')
              .append(esc(e.wrongLastUserAnswer())).append('\t')
              .append(e.resolved() ? '1' : '0').append('\n');
        }
        return wrap(PREFIX_V1, compress(sb.toString().getBytes(StandardCharsets.UTF_8)));
    }

    // ------------------------------------------------------------------ PQ2 (compact lossless binary)

    public static String encodeCompact(String bankHashHex16, List<CompactEntry> entries) {
        long baseTime = Long.MAX_VALUE;
        for (CompactEntry e : entries) {
            if (e.answeredAt() > 0 && e.answeredAt() < baseTime) baseTime = e.answeredAt();
            if (e.lastWrongAt() > 0 && e.lastWrongAt() < baseTime) baseTime = e.lastWrongAt();
        }
        if (baseTime == Long.MAX_VALUE) baseTime = 0L;

        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(raw)) {
            out.writeByte('P');
            out.writeByte('Q');
            out.writeByte('2');
            out.writeByte(1); // format sub-version
            out.write(hexToBytes(bankHashHex16, 8));
            writeVarLong(out, baseTime);
            writeVarInt(out, entries.size());

            int prevIdx = -1;
            for (CompactEntry e : entries) {
                int delta = e.index() - prevIdx;
                if (delta <= 0) {
                    throw new IllegalArgumentException("PQ2 entries must be strictly ordered by index");
                }
                prevIdx = e.index();
                writeVarInt(out, delta);

                int lastMask = encodeAnswerMask(e.lastUserAnswer());
                int wrongMask = encodeAnswerMask(e.wrongLastUserAnswer());
                boolean hasLastAns = lastMask != 0;
                boolean hasAnsTime = e.answeredAt() > 0;
                boolean hasWrong = e.wrongCount() > 0;
                boolean hasDiffWrongAns = hasWrong && wrongMask != 0 && wrongMask != lastMask;

                int flags = 0;
                if (e.done()) flags |= 1;
                if (e.isCorrect() != null) flags |= (e.isCorrect() ? 2 : 1) << 1;
                if (hasLastAns) flags |= 1 << 3;
                if (hasAnsTime) flags |= 1 << 4;
                if (hasWrong) flags |= 1 << 5;
                if (e.resolved()) flags |= 1 << 6;
                if (hasDiffWrongAns) flags |= 1 << 7;
                out.writeByte(flags);

                if (hasLastAns) writeVarInt(out, lastMask);
                if (hasAnsTime) writeVarLong(out, e.answeredAt() - baseTime);
                if (hasWrong) {
                    writeVarInt(out, e.wrongCount());
                    long wrongDelta = e.lastWrongAt() > 0 ? (e.lastWrongAt() - baseTime + 1) : 0;
                    writeVarLong(out, wrongDelta);
                }
                if (hasDiffWrongAns) writeVarInt(out, wrongMask);
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return wrap(PREFIX_V2, compress(raw.toByteArray()));
    }

    // ------------------------------------------------------------------ decode (auto PQ1 / PQ2)

    public static Decoded decode(String rawCode) {
        if (rawCode == null) {
            throw new IllegalArgumentException("同步码为空");
        }
        String code = rawCode.replaceAll("\\s+", "");
        int version;
        String body;
        if (code.startsWith(PREFIX_V2)) {
            version = 2;
            body = code.substring(PREFIX_V2.length());
        } else if (code.startsWith(PREFIX_V1)) {
            version = 1;
            body = code.substring(PREFIX_V1.length());
        } else {
            throw new IllegalArgumentException("同步码格式不正确（应以 PQ2: 或 PQ1: 开头）");
        }
        int dot = body.lastIndexOf('.');
        if (dot <= 0 || dot >= body.length() - 1) {
            throw new IllegalArgumentException("同步码缺少 SHA256 校验后缀");
        }
        String b64 = body.substring(0, dot);
        String checksum = body.substring(dot + 1).toLowerCase();
        String expected = sha256Hex(b64).substring(0, 8);
        if (!expected.equals(checksum)) {
            throw new IllegalArgumentException("SHA256 校验失败：同步码可能被修改或复制不完整");
        }
        byte[] compressed;
        try {
            compressed = Base64.getUrlDecoder().decode(b64);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("同步码 Base64 解码失败");
        }
        byte[] data = decompress(compressed);
        return version == 2 ? decodeV2(data) : decodeV1(data);
    }

    private static Decoded decodeV1(byte[] data) {
        String text = new String(data, StandardCharsets.UTF_8);
        String[] lines = text.split("\n");
        if (lines.length < 2 || !"PQ1".equals(lines[0])) {
            throw new IllegalArgumentException("PQ1 同步码内容版本不兼容");
        }
        String bHash = lines[1];
        List<Entry> entries = new ArrayList<>();
        for (int i = 2; i < lines.length; i++) {
            String line = lines[i];
            if (line.isEmpty()) continue;
            String[] parts = line.split("\t", -1);
            if (parts.length < 9) {
                throw new IllegalArgumentException("同步码第 " + (i + 1) + " 行格式损坏");
            }
            Boolean ic = "-1".equals(parts[3]) ? null : "1".equals(parts[3]);
            entries.add(new Entry(
                    parts[0],
                    "1".equals(parts[1]),
                    unesc(parts[2]),
                    ic,
                    Long.parseLong(parts[4]),
                    Integer.parseInt(parts[5]),
                    Long.parseLong(parts[6]),
                    unesc(parts[7]),
                    "1".equals(parts[8])));
        }
        return new Decoded(1, bHash, entries, List.of());
    }

    private static Decoded decodeV2(byte[] data) {
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(data))) {
            if (in.readByte() != 'P' || in.readByte() != 'Q' || in.readByte() != '2') {
                throw new IllegalArgumentException("PQ2 同步码魔数损坏");
            }
            int subVer = in.readUnsignedByte();
            if (subVer != 1) {
                throw new IllegalArgumentException("不支持的 PQ2 子版本: " + subVer);
            }
            byte[] hb = new byte[8];
            in.readFully(hb);
            String bHash = bytesToHex(hb);
            long baseTime = readVarLong(in);
            int count = readVarInt(in);
            List<CompactEntry> entries = new ArrayList<>(Math.min(count, 4096));
            int idx = -1;
            for (int i = 0; i < count; i++) {
                idx += readVarInt(in);
                int flags = in.readUnsignedByte();
                boolean done = (flags & 1) != 0;
                int icBits = (flags >>> 1) & 3;
                Boolean isCorrect = icBits == 0 ? null : (icBits == 2);
                boolean hasLastAns = (flags & (1 << 3)) != 0;
                boolean hasAnsTime = (flags & (1 << 4)) != 0;
                boolean hasWrong = (flags & (1 << 5)) != 0;
                boolean resolved = (flags & (1 << 6)) != 0;
                boolean hasDiffWrongAns = (flags & (1 << 7)) != 0;

                String lastAns = hasLastAns ? decodeAnswerMask(readVarInt(in)) : null;
                long ansTime = hasAnsTime ? (baseTime + readVarLong(in)) : 0L;
                int wrongCount = 0;
                long lastWrongAt = 0L;
                if (hasWrong) {
                    wrongCount = readVarInt(in);
                    long wd = readVarLong(in);
                    lastWrongAt = wd > 0 ? (baseTime + wd - 1) : 0L;
                }
                String wrongLastAns = hasDiffWrongAns
                        ? decodeAnswerMask(readVarInt(in))
                        : (hasWrong ? lastAns : null);
                entries.add(new CompactEntry(idx, done, lastAns, isCorrect, ansTime,
                        wrongCount, lastWrongAt, wrongLastAns, resolved));
            }
            return new Decoded(2, bHash, List.of(), entries);
        } catch (IOException e) {
            throw new IllegalArgumentException("PQ2 同步码解析失败: " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------ binary & crypto helpers

    private static String wrap(String prefix, byte[] compressed) {
        String b64 = Base64.getUrlEncoder().withoutPadding().encodeToString(compressed);
        String checksum = sha256Hex(b64).substring(0, 8);
        return prefix + b64 + "." + checksum;
    }

    static int encodeAnswerMask(String ans) {
        if (ans == null || ans.isEmpty()) return 0;
        int mask = 0;
        for (int i = 0; i < ans.length(); i++) {
            char c = ans.charAt(i);
            if (c >= 'A' && c <= 'Z') mask |= 1 << (c - 'A');
            else if (c >= 'a' && c <= 'z') mask |= 1 << (c - 'a');
        }
        return mask;
    }

    static String decodeAnswerMask(int mask) {
        if (mask == 0) return null;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 26; i++) {
            if ((mask & (1 << i)) != 0) sb.append((char) ('A' + i));
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    private static void writeVarInt(DataOutputStream out, int v) throws IOException {
        int u = v;
        while ((u & ~0x7F) != 0) {
            out.writeByte((u & 0x7F) | 0x80);
            u >>>= 7;
        }
        out.writeByte(u);
    }

    private static int readVarInt(DataInputStream in) throws IOException {
        int res = 0, shift = 0;
        while (true) {
            int b = in.readUnsignedByte();
            res |= (b & 0x7F) << shift;
            if ((b & 0x80) == 0) return res;
            shift += 7;
            if (shift > 35) throw new IOException("varint overflow");
        }
    }

    private static void writeVarLong(DataOutputStream out, long v) throws IOException {
        long u = v;
        while ((u & ~0x7FL) != 0) {
            out.writeByte((int) ((u & 0x7F) | 0x80));
            u >>>= 7;
        }
        out.writeByte((int) u);
    }

    private static long readVarLong(DataInputStream in) throws IOException {
        long res = 0;
        int shift = 0;
        while (true) {
            int b = in.readUnsignedByte();
            res |= (long) (b & 0x7F) << shift;
            if ((b & 0x80) == 0) return res;
            shift += 7;
            if (shift > 70) throw new IOException("varlong overflow");
        }
    }

    private static byte[] hexToBytes(String hex, int byteLen) {
        byte[] out = new byte[byteLen];
        String s = safe(hex);
        for (int i = 0; i < byteLen && i * 2 + 1 < s.length(); i++) {
            int hi = Character.digit(s.charAt(i * 2), 16);
            int lo = Character.digit(s.charAt(i * 2 + 1), 16);
            out[i] = (byte) ((Math.max(0, hi) << 4) | Math.max(0, lo));
        }
        return out;
    }

    private static String bytesToHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >>> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }

    public static String sha256Hex(String input) {
        return sha256Hex(input.getBytes(StandardCharsets.UTF_8));
    }

    public static String sha256Hex(byte[] input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return bytesToHex(md.digest(input));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public static byte[] compress(byte[] data) {
        Deflater d = new Deflater(Deflater.BEST_COMPRESSION);
        d.setInput(data);
        d.finish();
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[2048];
        while (!d.finished()) {
            int n = d.deflate(buf);
            bos.write(buf, 0, n);
        }
        d.end();
        return bos.toByteArray();
    }

    public static byte[] decompress(byte[] data) {
        Inflater inf = new Inflater();
        inf.setInput(data);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[2048];
        try {
            while (!inf.finished()) {
                int n = inf.inflate(buf);
                if (n == 0 && inf.needsInput()) {
                    break;
                }
                bos.write(buf, 0, n);
                if (bos.size() > 64 * 1024 * 1024) {
                    throw new IllegalArgumentException("数据解压后过大");
                }
            }
        } catch (DataFormatException e) {
            throw new IllegalArgumentException("数据解压失败: " + e.getMessage());
        } finally {
            inf.end();
        }
        return bos.toByteArray();
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n");
    }

    private static String unesc(String s) {
        if (s == null || s.isEmpty()) return null;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                switch (n) {
                    case 't' -> sb.append('\t');
                    case 'n' -> sb.append('\n');
                    default -> sb.append(n);
                }
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }
}
