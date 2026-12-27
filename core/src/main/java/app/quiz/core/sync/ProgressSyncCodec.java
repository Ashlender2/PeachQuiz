package app.quiz.core.sync;

import java.io.ByteArrayOutputStream;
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
 * <p>Format: {@code PQ1:<base64url(zlib(payload))>.<sha256_8>}
 * where {@code sha256_8} is the first 8 hex chars of SHA-256 over the base64url payload,
 * catching typos or truncation. Each question is keyed by a 12-char SHA-256 hash of its
 * (chapterTitle, orderNo, stem) so codes work across devices with different DB row IDs.
 */
public final class ProgressSyncCodec {
    private static final String PREFIX = "PQ1:";

    private ProgressSyncCodec() {
    }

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

    public record Decoded(String bankHash, List<Entry> entries) {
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
        byte[] compressed = compress(sb.toString().getBytes(StandardCharsets.UTF_8));
        String b64 = Base64.getUrlEncoder().withoutPadding().encodeToString(compressed);
        String checksum = sha256Hex(b64).substring(0, 8);
        return PREFIX + b64 + "." + checksum;
    }

    public static Decoded decode(String rawCode) {
        if (rawCode == null) {
            throw new IllegalArgumentException("记录码为空");
        }
        String code = rawCode.replaceAll("\\s+", "");
        if (!code.startsWith(PREFIX)) {
            throw new IllegalArgumentException("记录码格式不正确（应以 PQ1: 开头）");
        }
        String body = code.substring(PREFIX.length());
        int dot = body.lastIndexOf('.');
        if (dot <= 0 || dot >= body.length() - 1) {
            throw new IllegalArgumentException("记录码缺少 SHA256 校验后缀");
        }
        String b64 = body.substring(0, dot);
        String checksum = body.substring(dot + 1).toLowerCase();
        String expected = sha256Hex(b64).substring(0, 8);
        if (!expected.equals(checksum)) {
            throw new IllegalArgumentException("SHA256 校验失败：记录码可能被修改或复制不完整");
        }
        byte[] compressed;
        try {
            compressed = Base64.getUrlDecoder().decode(b64);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("记录码 Base64 解码失败");
        }
        String text = new String(decompress(compressed), StandardCharsets.UTF_8);
        String[] lines = text.split("\n");
        if (lines.length < 2 || !"PQ1".equals(lines[0])) {
            throw new IllegalArgumentException("记录码内容版本不兼容");
        }
        String bHash = lines[1];
        List<Entry> entries = new ArrayList<>();
        for (int i = 2; i < lines.length; i++) {
            String line = lines[i];
            if (line.isEmpty()) continue;
            String[] parts = line.split("\t", -1);
            if (parts.length < 9) {
                throw new IllegalArgumentException("记录码第 " + (i + 1) + " 行格式损坏");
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
        return new Decoded(bHash, entries);
    }

    public static String sha256Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(Character.forDigit((b >>> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] compress(byte[] data) {
        Deflater d = new Deflater(Deflater.BEST_COMPRESSION);
        d.setInput(data);
        d.finish();
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[1024];
        while (!d.finished()) {
            int n = d.deflate(buf);
            bos.write(buf, 0, n);
        }
        d.end();
        return bos.toByteArray();
    }

    private static byte[] decompress(byte[] data) {
        Inflater inf = new Inflater();
        inf.setInput(data);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[1024];
        try {
            while (!inf.finished()) {
                int n = inf.inflate(buf);
                if (n == 0 && inf.needsInput()) {
                    break;
                }
                bos.write(buf, 0, n);
                if (bos.size() > 16 * 1024 * 1024) {
                    throw new IllegalArgumentException("记录码解压后过大");
                }
            }
        } catch (DataFormatException e) {
            throw new IllegalArgumentException("记录码解压失败: " + e.getMessage());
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
