package app.quiz.core.parser;

import java.io.IOException;
import java.io.InputStream;

/** Turns a document stream into chapters/questions. One shared implementation serves PC and Android. */
public interface BankParser {
    ParsedBank.Result parse(InputStream in) throws IOException;
}
