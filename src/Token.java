public class Token {
    public final TenorLexer.TokenType type;
    public final String text;
    public final int line;
    public final int column;

    public Token(TenorLexer.TokenType type, String text, int line, int column) {
        this.type = type;
        this.text = text;
        this.line = line;
        this.column = column;
    }

    @Override
    public String toString() {
        return type + "('" + text + "') at Line " + line + ", Col " + column;
    }
}