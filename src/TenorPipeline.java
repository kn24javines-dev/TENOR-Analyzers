import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

// [Pipeline]: Connects Lexical -> Syntax -> Semantic stages and separates errors per stage
public class TenorPipeline {

    public enum Stage {
        NONE, LEXICAL, SYNTAX, SEMANTIC
    }

    public static class PipelineResult {
        public final List<Lexeme> lexemes;
        public final SymbolTable symbolTable;
        public final List<Token> tokens;
        public final List<String> lexicalErrors;

        public final TenorAST.Program ast;
        public final List<String> syntaxErrors;

        public final TenorSemanticAnalyzer.AnalysisResult semanticResult;
        public final Stage failedStage;

        public PipelineResult(
            List<Lexeme> lexemes,
            SymbolTable symbolTable,
            List<Token> tokens,
            List<String> lexicalErrors,
            TenorAST.Program ast,
            List<String> syntaxErrors,
            TenorSemanticAnalyzer.AnalysisResult semanticResult,
            Stage failedStage
        ) {
            this.lexemes = Collections.unmodifiableList(lexemes);
            this.symbolTable = symbolTable;
            this.tokens = Collections.unmodifiableList(tokens);
            this.lexicalErrors = Collections.unmodifiableList(lexicalErrors);
            this.ast = ast;
            this.syntaxErrors = Collections.unmodifiableList(syntaxErrors);
            this.semanticResult = semanticResult;
            this.failedStage = failedStage;
        }

        public boolean hasLexicalErrors() {
            return !lexicalErrors.isEmpty();
        }

        public boolean hasSyntaxErrors() {
            return !syntaxErrors.isEmpty();
        }

        public boolean hasSemanticErrors() {
            return semanticResult != null && !semanticResult.errors.isEmpty();
        }

        public boolean hasSemanticWarnings() {
            return semanticResult != null && !semanticResult.warnings.isEmpty();
        }

        public boolean isPassed() {
            return failedStage == Stage.NONE;
        }
    }

    public static PipelineResult run(String sourceCode) {
        String code = sourceCode == null ? "" : sourceCode;

        // [Stage 1/Lexical]: Scan source code into lexemes, symbol table, and valid tokens
        List<Lexeme> lexemes = InputScanner.scan(code);
        SymbolTable lexicalTable = new SymbolTable();
        lexicalTable.generateTable(lexemes);

        List<Token> tokens = new ArrayList<>();
        List<String> lexicalErrors = new ArrayList<>();

        for (Lexeme lex : lexemes) {
            TenorLexer.TokenType type = TenorLexer.getTokenType(lex);
            if (type == TenorLexer.TokenType.COMMENT) {
                continue;
            }
            if (type == TenorLexer.TokenType.INVALID_TOKEN || type == TenorLexer.TokenType.WILDCARD) {
                lexicalErrors.add(
                    "Lexical Error at Line " + lex.line + ", Col " + lex.column
                        + ": Unrecognized or invalid token '" + lex.text + "'"
                );
                continue;
            }
            tokens.add(new Token(type, lex.text, lex.line, lex.column));
        }

        if (!lexicalErrors.isEmpty()) {
            return new PipelineResult(
                lexemes, lexicalTable, tokens, lexicalErrors,
                null, new ArrayList<>(), null, Stage.LEXICAL
            );
        }

        // [Stage 2/Syntax]: Parse tokens into an AST
        TenorParser parser = new TenorParser(tokens);
        boolean syntaxValid = parser.parseProgram();
        List<String> syntaxErrors = new ArrayList<>(parser.getErrors());
        TenorAST.Program ast = parser.getProgram();

        if (!syntaxValid) {
            return new PipelineResult(
                lexemes, lexicalTable, tokens, lexicalErrors,
                ast, syntaxErrors, null, Stage.SYNTAX
            );
        }

        // [Stage 3/Semantic]: Check semantic rules on the AST
        TenorSemanticAnalyzer semanticAnalyzer = new TenorSemanticAnalyzer();
        TenorSemanticAnalyzer.AnalysisResult semanticResult = semanticAnalyzer.analyze(ast);

        Stage failed = semanticResult.passed() ? Stage.NONE : Stage.SEMANTIC;
        return new PipelineResult(
            lexemes, lexicalTable, tokens, lexicalErrors,
            ast, syntaxErrors, semanticResult, failed
        );
    }
}
