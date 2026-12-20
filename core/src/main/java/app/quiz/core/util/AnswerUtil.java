package app.quiz.core.util;

import java.util.TreeSet;

public final class AnswerUtil {
    private AnswerUtil() {
    }

    /**
     * Normalizes an answer: keeps letters A-Z only (full-width and lower-case accepted),
     * removes separators/duplicates and sorts. "b、a" / "ＢＡ" / "a,b" -> "AB".
     * Returns "" if nothing usable remains.
     */
    public static String normalize(String raw) {
        if (raw == null) {
            return "";
        }
        TreeSet<Character> set = new TreeSet<>();
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c >= '\uFF21' && c <= '\uFF3A') {          // Ａ-Ｚ
                c = (char) (c - '\uFF21' + 'A');
            } else if (c >= '\uFF41' && c <= '\uFF5A') {   // ａ-ｚ
                c = (char) (c - '\uFF41' + 'A');
            } else if (c >= 'a' && c <= 'z') {
                c = (char) (c - 'a' + 'A');
            }
            if (c >= 'A' && c <= 'Z') {
                set.add(c);
            }
        }
        StringBuilder sb = new StringBuilder();
        for (char c : set) {
            sb.append(c);
        }
        return sb.toString();
    }
}
