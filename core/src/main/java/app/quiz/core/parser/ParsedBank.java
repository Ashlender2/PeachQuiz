package app.quiz.core.parser;

import java.util.List;
import java.util.Map;

/** Parser output (also the input of the exporter). */
public final class ParsedBank {
    private ParsedBank() {
    }

    public record Question(int orderNo, String stem, Map<String, String> options,
                           String answer, String explanation, String lastWrongAnswer) {
        public Question(int orderNo, String stem, Map<String, String> options,
                        String answer, String explanation) {
            this(orderNo, stem, options, answer, explanation, null);
        }
    }

    public record Chapter(String title, int orderNo, List<Question> questions) {
    }

    /** paragraphIndex is 1-based over non-empty document paragraphs' original numbering. */
    public record Error(int paragraphIndex, int questionNo, String reason) {
        @Override
        public String toString() {
            return "段落 " + paragraphIndex + (questionNo > 0 ? " (题 " + questionNo + ")" : "") + ": " + reason;
        }
    }

    public record Result(List<Chapter> chapters, List<Error> errors) {
        public int questionCount() {
            int n = 0;
            for (Chapter c : chapters) {
                n += c.questions().size();
            }
            return n;
        }
    }
}
