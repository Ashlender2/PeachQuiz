package app.quiz.core.parser;

import app.quiz.core.util.AnswerUtil;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * String state machine over paragraph texts.
 *
 * <pre>
 * IDLE --question no.--> STEM --option--> OPTIONS --"答案："--> ANSWER --"解析："--> EXPLANATION
 *   (chapter line, next question line or end of input commits the current question)
 * </pre>
 * Any line that is not a new marker is appended to the section of the current state.
 */
public class ParagraphStateMachine {

    private static final String DEFAULT_CHAPTER_TITLE = "一、未分类";

    private static final Pattern CHAPTER = Pattern.compile("^([一二三四五六七八九十百零〇两]+)\\s*、\\s*(.*)$");
    private static final Pattern QUESTION = Pattern.compile("^(\\d{1,6})\\s*[.．](?!\\d)\\s*(.*)$");
    private static final Pattern ANSWER = Pattern.compile("^(?:正确答案|参考答案|答案)\\s*[:：]\\s*(.*)$");
    private static final Pattern WRONG_CHOICE = Pattern.compile("^(?:错选|上次错选|错误答案)\\s*[:：].*$");
    private static final Pattern EXPLANATION = Pattern.compile("^(?:答案解析|解析)\\s*[:：]\\s*(.*)$");
    private static final Pattern INLINE_EXPLANATION = Pattern.compile("^(.*?)\\s*(?:答案解析|解析)\\s*[:：]\\s*(.*)$");
    private static final Pattern OPTION_MARK = Pattern.compile("(?<![A-Za-z0-9])([A-Z])\\s*[.．、]");
    private static final Pattern OPTION_LEADING_CHECK = Pattern.compile("^[✓✔√☑]+\\s*");

    private enum State { IDLE, STEM, OPTIONS, ANSWER, EXPLANATION }

    private static final class Draft {
        final int paraIndex;
        final int no;
        final StringBuilder stem = new StringBuilder();
        final Map<String, String> options = new LinkedHashMap<>();
        String lastOption;
        StringBuilder answer;       // null = no answer line
        StringBuilder explanation;  // null = no explanation line

        Draft(int paraIndex, int no) {
            this.paraIndex = paraIndex;
            this.no = no;
        }
    }

    private static final class Run {
        final List<ParsedBank.Chapter> chapters = new ArrayList<>();
        final List<ParsedBank.Error> errors = new ArrayList<>();
        String chapterTitle;
        int chapterOrder;
        List<ParsedBank.Question> chapterQuestions;
        Draft draft;
        State state = State.IDLE;
    }

    /** @param paragraphs raw paragraph texts (may contain blanks and '\n' soft breaks) */
    public ParsedBank.Result parse(List<String> paragraphs) {
        Run r = new Run();
        for (int i = 0; i < paragraphs.size(); i++) {
            String p = paragraphs.get(i);
            if (p == null) {
                continue;
            }
            int paraNo = i + 1;
            for (String rawLine : p.split("\n")) {
                String line = normalize(rawLine);
                if (!line.isEmpty()) {
                    handle(r, paraNo, line);
                }
            }
        }
        commit(r);
        closeChapter(r);
        return new ParsedBank.Result(r.chapters, r.errors);
    }

    private void handle(Run r, int paraNo, String line) {
        Matcher m = CHAPTER.matcher(line);
        if (m.matches()) {
            commit(r);
            closeChapter(r);
            r.chapterTitle = m.group(1) + "、" + m.group(2).trim();
            r.chapterOrder++;
            r.chapterQuestions = new ArrayList<>();
            r.state = State.IDLE;
            return;
        }
        m = QUESTION.matcher(line);
        if (m.matches()) {
            commit(r);
            int no;
            try {
                no = Integer.parseInt(m.group(1));
            } catch (NumberFormatException e) {
                no = 0;
            }
            r.draft = new Draft(paraNo, no);
            r.draft.stem.append(m.group(2).trim());
            r.state = State.STEM;
            return;
        }
        Draft d = r.draft;
        if (d == null) {
            return; // preamble (title etc.) before first question
        }
        m = ANSWER.matcher(line);
        if (m.matches()) {
            String rest = m.group(1);
            Matcher inline = INLINE_EXPLANATION.matcher(rest);
            if (inline.matches()) {
                d.answer = new StringBuilder(inline.group(1));
                d.explanation = new StringBuilder(inline.group(2).trim());
                r.state = State.EXPLANATION;
            } else {
                d.answer = new StringBuilder(rest.trim());
                r.state = State.ANSWER;
            }
            return;
        }
        if (WRONG_CHOICE.matcher(line).matches()) {
            return; // skip exported "错选：" review metadata line without altering state
        }
        m = EXPLANATION.matcher(line);
        if (m.matches()) {
            d.explanation = new StringBuilder(m.group(1).trim());
            r.state = State.EXPLANATION;
            return;
        }
        if ((r.state == State.STEM || r.state == State.OPTIONS) && parseOptions(line, d)) {
            r.state = State.OPTIONS;
            return;
        }
        switch (r.state) {
            case STEM -> append(d.stem, line);
            case OPTIONS -> {
                if (d.lastOption != null) {
                    d.options.put(d.lastOption, d.options.get(d.lastOption) + "\n" + line);
                }
            }
            case ANSWER -> append(d.answer, line);
            case EXPLANATION -> append(d.explanation, line);
            default -> { }
        }
    }

    private static void append(StringBuilder sb, String line) {
        if (sb.length() > 0) {
            sb.append('\n');
        }
        sb.append(line);
    }

    /**
     * Option line: must start with the next expected letter (A first). One line may hold several
     * options ("A.x B.y C.z"); further markers are only accepted in alphabetical sequence.
     */
    private boolean parseOptions(String line, Draft d) {
        char expected = (char) ('A' + d.options.size());
        Matcher m = OPTION_MARK.matcher(line);
        if (!m.find() || m.start() != 0 || m.group(1).charAt(0) != expected) {
            return false;
        }
        List<int[]> marks = new ArrayList<>(); // {markStart, textStart, letter}
        marks.add(new int[]{m.start(), m.end(), expected});
        expected++;
        int from = m.end();
        while (from < line.length() && m.find(from)) {
            if (m.group(1).charAt(0) == expected) {
                marks.add(new int[]{m.start(), m.end(), expected});
                expected++;
                from = m.end();
            } else {
                from = m.start() + 1;
            }
        }
        for (int i = 0; i < marks.size(); i++) {
            int end = i + 1 < marks.size() ? marks.get(i + 1)[0] : line.length();
            String key = String.valueOf((char) marks.get(i)[2]);
            String val = OPTION_LEADING_CHECK.matcher(line.substring(marks.get(i)[1], end).trim()).replaceFirst("");
            d.options.put(key, val);
            d.lastOption = key;
        }
        return true;
    }

    private void commit(Run r) {
        Draft d = r.draft;
        r.draft = null;
        r.state = State.IDLE;
        if (d == null) {
            return;
        }
        List<String> problems = new ArrayList<>();
        String stem = d.stem.toString().trim();
        if (stem.isEmpty()) {
            problems.add("缺少题干");
        }
        if (d.options.isEmpty()) {
            problems.add("缺少选项");
        } else if (d.options.size() < 2) {
            problems.add("选项少于2个");
        }
        String answer = "";
        if (d.answer == null || d.answer.toString().trim().isEmpty()) {
            problems.add("缺少答案");
        } else {
            answer = AnswerUtil.normalize(d.answer.toString());
            boolean bad = answer.isEmpty();
            for (int i = 0; i < answer.length() && !bad; i++) {
                bad = !d.options.containsKey(String.valueOf(answer.charAt(i)));
            }
            if (bad) {
                problems.add("答案无法识别或不在选项范围内: " + d.answer.toString().trim());
            }
        }
        String explanation = d.explanation == null ? "" : d.explanation.toString().trim();
        if (explanation.isEmpty()) {
            problems.add("缺少解析");
        }
        if (!problems.isEmpty()) {
            r.errors.add(new ParsedBank.Error(d.paraIndex, d.no, String.join("；", problems)));
            return;
        }
        if (r.chapterQuestions == null) { // question before any chapter heading
            r.chapterTitle = DEFAULT_CHAPTER_TITLE;
            r.chapterOrder++;
            r.chapterQuestions = new ArrayList<>();
        }
        r.chapterQuestions.add(new ParsedBank.Question(d.no, stem, d.options, answer, explanation));
    }

    private void closeChapter(Run r) {
        if (r.chapterQuestions != null) {
            if (!r.chapterQuestions.isEmpty()) {
                r.chapters.add(new ParsedBank.Chapter(r.chapterTitle, r.chapters.size() + 1, r.chapterQuestions));
            }
            r.chapterQuestions = null;
        }
    }

    private static String normalize(String s) {
        return s.replace('\u00A0', ' ').replace('\u3000', ' ').replace("\u200B", "").trim();
    }
}
