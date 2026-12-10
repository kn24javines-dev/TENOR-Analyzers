import java.util.ArrayList;
import java.util.List;

public class SymbolTable {
    private final List<Lexeme> tableEntries = new ArrayList<>();

    public void generateTable(List<Lexeme> lexemes) {
        tableEntries.clear();
        if (lexemes == null) {
            return;
        }

        for (Lexeme lex : lexemes) {
            if (lex == null || lex.text == null || lex.text.isEmpty()) {
                continue;
            }

            if (TenorLexer.getTokenType(lex) == TenorLexer.TokenType.COMMENT) {
                continue;
            }

            tableEntries.add(lex);
        }
    }

    public void clear() {
        tableEntries.clear();
    }

    public List<Lexeme> getEntries() {
        return tableEntries;
    }
}