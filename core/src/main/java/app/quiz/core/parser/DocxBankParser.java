package app.quiz.core.parser;

import java.io.IOException;
import java.io.InputStream;

/** ZIP + XML-string based .docx parser: paragraphs -> state machine. */
public class DocxBankParser implements BankParser {
    private final ParagraphStateMachine machine = new ParagraphStateMachine();

    @Override
    public ParsedBank.Result parse(InputStream in) throws IOException {
        return machine.parse(DocxReader.readParagraphs(in));
    }
}
