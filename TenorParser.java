import java.util.ArrayList;
import java.util.List;

public class TenorParser {
    private static final int MAX_DEPTH = 256;
    private int depth = 0;
    private final List<Token> tokens;
    private final List<String> errors = new ArrayList<>();
    private int current = 0;

    public TenorParser(List<Token> tokens) {
        this.tokens = tokens;
    }

    // =========================================================================
    // PIPELINE: Raw Code -> InputScanner.scan() -> TenorLexer.getTokenType()
    // =========================================================================
    public static List<Token> tokenize(String sourceCode) {
        List<Lexeme> lexemes = InputScanner.scan(sourceCode);
        List<Token> tokenList = new ArrayList<>();

        for (Lexeme lex : lexemes) {
            TenorLexer.TokenType type = TenorLexer.getTokenType(lex);
            if (type == TenorLexer.TokenType.COMMENT) {
                continue;
            }
            if (type == TenorLexer.TokenType.INVALID_TOKEN || type == TenorLexer.TokenType.WILDCARD) {
                throw new RuntimeException(
                    "Lexical Error at Line " + lex.line + ", Col " + lex.column + ": Invalid token '" + lex.text + "'"
                );
            }
            tokenList.add(new Token(type, lex.text, lex.line, lex.column));
        }
        return tokenList;
    }

    // =========================================================================
    // ENTRY POINT
    // =========================================================================
    public boolean parseProgram() {
        while (!isAtEnd()) {
            try {
                parseStatement();
            } catch (SyntaxException e) {
                depth = 0;
                errors.add(e.getMessage());
                synchronize();
            }
        }
        return errors.isEmpty();
    }

    public List<String> getErrors() {
        return errors;
    }

    // =========================================================================
    // STATEMENT ROUTER
    // =========================================================================
    private void parseStatement() {
        TenorLexer.TokenType type = peek().type;

        switch (type) {
            case IF_RW:
                parseIfStatement();
                break;
            case MATCH_KW:
                parseMatchStatement();
                break;
            case FOR_RW:
                parseForStatement();
                break;
            case WHILE_RW:
                parseWhileStatement();
                break;
            case BREAK_RW:
            case CONTINUE_RW:
            case PASS_RW:
                advance();
                break;
            case PRINT_RW:
                parseOutputStatement();
                break;
            case DEF_RW:
                parseFunctionDef();
                break;
            case RETURN_RW:
                parseReturnStatement();
                break;
            case IMPORT_RW:
            case FROM_KW:
                parseImportStatement();
                break;
            case TRY_RW:
                parseTryStatement();
                break;
            case RAISE_RW:
                parseRaiseStatement();
                break;
            case LET_RW:
                parseLetStatement();
                break;
            case ENTITY_RW:
            case LINK_RW:
                parseEntityOrLinkDeclaration();
                break;
            case BIND_OP:
                parsePolicyDirective();
                break;
            case TRACE_RW:
                advance();
                consume(TenorLexer.TokenType.LPARENTHESIS_DLM, "Expected '(' after 'trace'.");
                parseExpression();
                consume(TenorLexer.TokenType.RPARENTHESIS_DLM, "Expected ')' after trace argument.");
                break;
            case MANIFEST_RW:
                advance();
                break;
            case IDENTIFIER:
                if (isAssignmentOperator(peekNext().type)) {
                    parseAssignmentOrInputStatement();
                } else if (peekNext().type == TenorLexer.TokenType.COLON_DLM) {
                    advance();
                    advance();
                    parseDataType();
                    if (match(TenorLexer.TokenType.ASSIGN_OP)) {
                        parseExpression();
                        parseSourceBinding();
                    }
                } else {
                    parseExpression();
                }
                break;
            default:
                throw error(peek(), "Unexpected token '" + peek().text + "' at start of statement.");
        }
    }

    // =========================================================================
    // g. CONDITIONAL STATEMENTS (if / elif / else, match / case)
    // =========================================================================
    private void parseIfStatement() {
        Token ifTok = consume(TenorLexer.TokenType.IF_RW, "Expected 'if'.");
        parseExpression();
        Token colon = consume(TenorLexer.TokenType.COLON_DLM, "Expected ':' after if condition.");
        parseBlock(ifTok.column, colon.line);

        while (!isAtEnd() && check(TenorLexer.TokenType.ELIF_RW) && peek().column == ifTok.column) {
            Token elifTok = advance();
            parseExpression();
            Token elifColon = consume(TenorLexer.TokenType.COLON_DLM, "Expected ':' after elif condition.");
            parseBlock(elifTok.column, elifColon.line);
        }

        if (!isAtEnd() && check(TenorLexer.TokenType.ELSE_RW) && peek().column == ifTok.column) {
            Token elseTok = advance();
            Token elseColon = consume(TenorLexer.TokenType.COLON_DLM, "Expected ':' after 'else'.");
            parseBlock(elseTok.column, elseColon.line);
        }
    }

    private void parseMatchStatement() {
        Token matchTok = consume(TenorLexer.TokenType.MATCH_KW, "Expected 'match'.");
        parseExpression();
        Token colon = consume(TenorLexer.TokenType.COLON_DLM, "Expected ':' after match expression.");

        if (isAtEnd() || peek().line <= colon.line || peek().column <= matchTok.column) {
            throw error(peek(), "Expected indented 'case' clause inside match statement.");
        }

        int caseCol = peek().column;
        int caseCount = 0;

        while (!isAtEnd() && peek().column == caseCol && check(TenorLexer.TokenType.CASE_KW)) {
            Token caseTok = advance();
            if (check(TenorLexer.TokenType.IDENTIFIER) && peek().text.equals("_")) {
                advance(); // wildcard '_'
            } else {
                parseExpression();
            }
            Token caseColon = consume(TenorLexer.TokenType.COLON_DLM, "Expected ':' after case pattern.");
            parseBlock(caseTok.column, caseColon.line);
            caseCount++;
        }

        if (caseCount == 0) {
            throw error(peek(), "Match statement must contain at least one 'case' clause.");
        }
    }

    // =========================================================================
    // h. ITERATIVE & LOOP CONTROL STATEMENTS (for, while)
    // =========================================================================
    private void parseForStatement() {
        Token forTok = consume(TenorLexer.TokenType.FOR_RW, "Expected 'for'.");
        consume(TenorLexer.TokenType.IDENTIFIER, "Expected loop variable after 'for'.");
        consume(TenorLexer.TokenType.IN_RW, "Expected 'in' after loop variable.");
        parseExpression();
        Token colon = consume(TenorLexer.TokenType.COLON_DLM, "Expected ':' after for-loop header.");
        parseBlock(forTok.column, colon.line);

        if (!isAtEnd() && check(TenorLexer.TokenType.ELSE_RW) && peek().column == forTok.column) {
            Token elseTok = advance();
            Token elseColon = consume(TenorLexer.TokenType.COLON_DLM, "Expected ':' after 'else'.");
            parseBlock(elseTok.column, elseColon.line);
        }
    }

    private void parseWhileStatement() {
        Token whileTok = consume(TenorLexer.TokenType.WHILE_RW, "Expected 'while'.");
        parseExpression();
        Token colon = consume(TenorLexer.TokenType.COLON_DLM, "Expected ':' after while condition.");
        parseBlock(whileTok.column, colon.line);

        if (!isAtEnd() && check(TenorLexer.TokenType.ELSE_RW) && peek().column == whileTok.column) {
            Token elseTok = advance();
            Token elseColon = consume(TenorLexer.TokenType.COLON_DLM, "Expected ':' after 'else'.");
            parseBlock(elseTok.column, elseColon.line);
        }
    }

    // =========================================================================
    // d & e. INPUT & OUTPUT STATEMENTS
    // =========================================================================
    private void parseOutputStatement() {
        consume(TenorLexer.TokenType.PRINT_RW, "Expected 'print'.");
        consume(TenorLexer.TokenType.LPARENTHESIS_DLM, "Expected '(' after 'print'.");

        if (!check(TenorLexer.TokenType.RPARENTHESIS_DLM)) {
            parseExpression();
            while (match(TenorLexer.TokenType.COMMA_DLM)) {
                parseExpression();
            }
        }
        consume(TenorLexer.TokenType.RPARENTHESIS_DLM, "Expected ')' after print arguments.");
    }

    // =========================================================================
    // f. ASSIGNMENT & INPUT STATEMENTS
    // =========================================================================
    private void parseAssignmentOrInputStatement() {
        consume(TenorLexer.TokenType.IDENTIFIER, "Expected identifier.");
        Token op = advance(); // Validated as assignment operator by router

        // Typed input: x = int(input("..."))
        if (op.type == TenorLexer.TokenType.ASSIGN_OP && isDataType(peek().type)) {
            advance();
            consume(TenorLexer.TokenType.LPARENTHESIS_DLM, "Expected '(' after type cast.");
            parseInputCall();
            consume(TenorLexer.TokenType.RPARENTHESIS_DLM, "Expected ')' after type-casted input.");
            return;
        }

        // Plain input: x = input("...")
        if (op.type == TenorLexer.TokenType.ASSIGN_OP && check(TenorLexer.TokenType.INPUT_RW)) {
            parseInputCall();
            return;
        }

        parseExpression();
        parseSourceBinding();
    }

    private void parseInputCall() {
        consume(TenorLexer.TokenType.INPUT_RW, "Expected 'input'.");
        consume(TenorLexer.TokenType.LPARENTHESIS_DLM, "Expected '(' after 'input'.");
        if (check(TenorLexer.TokenType.QUOTATION_DLM)) {
            parseStringLiteral();
        }
        consume(TenorLexer.TokenType.RPARENTHESIS_DLM, "Expected ')' after input prompt.");
    }

    // =========================================================================
    // i. FUNCTION DEFINITION & RETURN STATEMENTS
    // =========================================================================
    private void parseFunctionDef() {
        Token defTok = consume(TenorLexer.TokenType.DEF_RW, "Expected 'def'.");
        consume(TenorLexer.TokenType.IDENTIFIER, "Expected function name.");
        consume(TenorLexer.TokenType.LPARENTHESIS_DLM, "Expected '(' after function name.");

        if (!check(TenorLexer.TokenType.RPARENTHESIS_DLM)) {
            parseParameter();
            while (match(TenorLexer.TokenType.COMMA_DLM)) {
                parseParameter();
            }
        }
        consume(TenorLexer.TokenType.RPARENTHESIS_DLM, "Expected ')' after parameters.");

        if (match(TenorLexer.TokenType.ARROW_OP)) {
            parseDataType();
        }

        Token colon = consume(TenorLexer.TokenType.COLON_DLM, "Expected ':' after function header.");
        parseBlock(defTok.column, colon.line);
    }

    private void parseParameter() {
        consume(TenorLexer.TokenType.IDENTIFIER, "Expected parameter name.");
        if (match(TenorLexer.TokenType.COLON_DLM)) {
            parseDataType();
        }
    }

    private void parseReturnStatement() {
        Token retTok = consume(TenorLexer.TokenType.RETURN_RW, "Expected 'return'.");
        if (!isAtEnd() && peek().line == retTok.line) {
            parseExpression();
        }
    }

    // =========================================================================
    // j. MODULE IMPORT STATEMENTS
    // =========================================================================
    private void parseImportStatement() {
        if (match(TenorLexer.TokenType.IMPORT_RW)) {
            parseModuleName();
            if (match(TenorLexer.TokenType.AS_RW)) {
                consume(TenorLexer.TokenType.IDENTIFIER, "Expected alias after 'as'.");
            }
        } else {
            consume(TenorLexer.TokenType.FROM_KW, "Expected 'from'.");
            parseModuleName();
            consume(TenorLexer.TokenType.IMPORT_RW, "Expected 'import' after module name.");
            parseImportTarget();
            while (match(TenorLexer.TokenType.COMMA_DLM)) {
                parseImportTarget();
            }
        }
    }

    private void parseModuleName() {
        consume(TenorLexer.TokenType.IDENTIFIER, "Expected module name.");
        while (match(TenorLexer.TokenType.DOT_DLM)) {
            consume(TenorLexer.TokenType.IDENTIFIER, "Expected submodule name after '.'.");
        }
    }

    private void parseImportTarget() {
        if (check(TenorLexer.TokenType.IDENTIFIER) || isDataType(peek().type)) {
            advance();
        } else {
            throw error(peek(), "Expected imported symbol name.");
        }
    }

    // =========================================================================
    // k. EXCEPTION HANDLING STATEMENTS (try / except / finally, raise)
    // =========================================================================
    private void parseTryStatement() {
        Token tryTok = consume(TenorLexer.TokenType.TRY_RW, "Expected 'try'.");
        Token tryColon = consume(TenorLexer.TokenType.COLON_DLM, "Expected ':' after 'try'.");
        parseBlock(tryTok.column, tryColon.line);

        int exceptCount = 0;
        while (!isAtEnd() && check(TenorLexer.TokenType.EXCEPT_RW) && peek().column == tryTok.column) {
            Token exTok = advance();
            consume(TenorLexer.TokenType.IDENTIFIER, "Expected exception type after 'except'.");
            Token exColon = consume(TenorLexer.TokenType.COLON_DLM, "Expected ':' after exception type.");
            parseBlock(exTok.column, exColon.line);
            exceptCount++;
        }

        if (exceptCount == 0) {
            throw error(peek(), "Expected at least one 'except' clause after 'try' block.");
        }

        if (!isAtEnd() && check(TenorLexer.TokenType.FINALLY_RW) && peek().column == tryTok.column) {
            Token finTok = advance();
            Token finColon = consume(TenorLexer.TokenType.COLON_DLM, "Expected ':' after 'finally'.");
            parseBlock(finTok.column, finColon.line);
        }
    }

    private void parseRaiseStatement() {
        consume(TenorLexer.TokenType.RAISE_RW, "Expected 'raise'.");
        consume(TenorLexer.TokenType.IDENTIFIER, "Expected exception type after 'raise'.");
        consume(TenorLexer.TokenType.LPARENTHESIS_DLM, "Expected '(' after exception type.");
        parseStringLiteral();
        consume(TenorLexer.TokenType.RPARENTHESIS_DLM, "Expected ')' after error message.");
    }

    // =========================================================================
    // b & c. TENOR DECLARATIONS (let, entity, link, @policy)
    // =========================================================================
    private void parseLetStatement() {
        consume(TenorLexer.TokenType.LET_RW, "Expected 'let'.");
        consume(TenorLexer.TokenType.IDENTIFIER, "Expected variable name after 'let'.");
        
        if (match(TenorLexer.TokenType.COLON_DLM)) {
            if (isDataType(peek().type)) {
                advance();
            } else if (check(TenorLexer.TokenType.IDENTIFIER)) {
                advance();

                if (check(TenorLexer.TokenType.LINK_RW)) {
                    advance();
                    consume(TenorLexer.TokenType.FROM_KW, "Expected 'from' in link instantiation.");
                    consume(TenorLexer.TokenType.IDENTIFIER, "Expected source entity identifier after 'from'.");
                    consume(TenorLexer.TokenType.TO_KW, "Expected 'to' in link instantiation.");
                    consume(TenorLexer.TokenType.IDENTIFIER, "Expected target entity identifier after 'to'.");
                }
            } else {
                throw error(peek(), "Expected data type or link identifier after ':'.");
            }
        }
        consume(TenorLexer.TokenType.ASSIGN_OP, "Expected '=' in let declaration.");
        parseExpression();
        parseSourceBinding();
    }

    private void parseEntityOrLinkDeclaration() {
        Token header = advance(); // ENTITY_RW or LINK_RW
        Token name = consume(TenorLexer.TokenType.IDENTIFIER, "Expected entity/link name.");

        consume(TenorLexer.TokenType.COLON_DLM, "Expected ':' after entity/link name.");

        if (isAtEnd() || peek().line <= name.line || peek().column <= header.column) {
            throw error(peek(), "Expected indented fields for entity/link.");
        }

        int fieldCol = peek().column;
        while (!isAtEnd() && peek().column >= fieldCol) {
            consume(TenorLexer.TokenType.IDENTIFIER, "Expected field name.");
            consume(TenorLexer.TokenType.COLON_DLM, "Expected ':' after field name.");
            parseDataType();

            if (match(TenorLexer.TokenType.ASSIGN_OP)) {
                parseExpression();
            }
        }
    }

    private void parsePolicyDirective() {
        consume(TenorLexer.TokenType.BIND_OP, "Expected '@'.");
        consume(TenorLexer.TokenType.POLICY_RW, "Expected 'policy' after '@'.");
        consume(TenorLexer.TokenType.COLON_DLM, "Expected ':' after '@policy'.");
        parseStringLiteral();
    }

    private void parseSourceBinding() {
        if (check(TenorLexer.TokenType.BIND_OP)) {
            Token next = peekNext();
            if (next.type == TenorLexer.TokenType.SOURCE_RW) {
                advance();
                advance();
                consume(TenorLexer.TokenType.LPARENTHESIS_DLM, "Expected '(' after '@source'.");
                parseStringLiteral();
                consume(TenorLexer.TokenType.RPARENTHESIS_DLM, "Expected ')' after source name.");
            }
        }
    }

    // =========================================================================
    // BLOCKS (Column-based Indentation Tracking)
    // =========================================================================
    private void parseBlock(int parentCol, int headerLine) {
        if (++depth > MAX_DEPTH) {
            depth--;
            throw error(peek(), "Maximum nesting depth (" + MAX_DEPTH + ") exceeded.");
        }
        try {
            if (isAtEnd() || peek().line <= headerLine || peek().column <= parentCol) {
                throw error(peek(), "Expected an indented block on the next line.");
            }

            int blockCol = peek().column;
            while (!isAtEnd() && peek().column >= blockCol) {
                parseStatement();
            }
        } finally {
            depth--;
        }
    }

    // =========================================================================
    // EXPRESSIONS (Operator Precedence Climbing)
    // =========================================================================
    private void parseExpression() {
        if (++depth > MAX_DEPTH) {
            depth--;
            throw error(peek(), "Maximum expression nesting depth (" + MAX_DEPTH + ") exceeded.");
        }
        try {
            parseLogicalOr();
        } finally {
            depth--;
        }
    }

    private void parseLogicalOr() {
        parseLogicalAnd();
        while (match(TenorLexer.TokenType.OR_OP)) {
            parseLogicalAnd();
        }
    }

    private void parseLogicalAnd() {
        parseLogicalNot();
        while (match(TenorLexer.TokenType.AND_OP)) {
            parseLogicalNot();
        }
    }

    private void parseLogicalNot() {
        if (match(TenorLexer.TokenType.NOT_OP)) {
            parseLogicalNot();
            return;
        }
        parseRelational();
    }

    private void parseRelational() {
        parseTemporal();
        while (match(
            TenorLexer.TokenType.EQUALS_OP, TenorLexer.TokenType.NOT_EQUALS_OP,
            TenorLexer.TokenType.LESS_THAN_OP, TenorLexer.TokenType.GREATER_THAN_OP,
            TenorLexer.TokenType.LESSTHAN_OR_EQUAL_OP, TenorLexer.TokenType.GREATERTHAN_OR_EQUAL_OP
        )) {
            parseTemporal();
        }
    }

    private void parseTemporal() {
        parseAdditive();
        while (match(TenorLexer.TokenType.DSHIFTLEFT_OP, TenorLexer.TokenType.DSHIFTRIGHT_OP)) {
            parseAdditive();
        }
    }

    private void parseAdditive() {
        parseMultiplicative();
        while (match(
            TenorLexer.TokenType.PLUS_OP, TenorLexer.TokenType.MINUS_OP, TenorLexer.TokenType.STEPUP_OP, TenorLexer.TokenType.STEPDOWN_OP
        )) {
            parseMultiplicative();
        }
    }

    private void parseMultiplicative() {
        parsePower();
        while (match(
            TenorLexer.TokenType.MULTIPLY_OP, TenorLexer.TokenType.DIVIDE_OP,
            TenorLexer.TokenType.FLRDIV_OP, TenorLexer.TokenType.MODULO_OP, TenorLexer.TokenType.BPS_OP
        )) {
            parsePower();
        }
    }

    private void parsePower() {
        parseUnary();
        if (match(TenorLexer.TokenType.POWER_OP)) {
            parsePower();
        }
    }

    private void parseArgument() {
        if (check(TenorLexer.TokenType.IDENTIFIER) && peekNext().type == TenorLexer.TokenType.ASSIGN_OP) {
            advance();
            advance(); 
        }
        parseExpression();
    }

    private void parseUnary() {
        if (match(TenorLexer.TokenType.PLUS_OP, TenorLexer.TokenType.MINUS_OP)) {
            parseUnary();
            return;
        }
        parsePrimary();
    }

    private void parsePrimary() {
        // Numbers, Money literals (e.g., 100_000 PHP), and Durations (e.g., 5y)
        if (match(TenorLexer.TokenType.INT_LITERAL, TenorLexer.TokenType.FLOAT_LITERAL, TenorLexer.TokenType.DURATION_LITERAL, TenorLexer.TokenType.DATE_LITERAL)) {
            Token num = tokens.get(current - 1);
            if (!isAtEnd() && peek().line == num.line) {
                if (check(TenorLexer.TokenType.CURRENCY_LITERAL)
                    || (check(TenorLexer.TokenType.IDENTIFIER) && peek().column == num.column + num.text.length())) {
                    advance();
                }
            }
            return;
        }

        if (match(TenorLexer.TokenType.BOOL_LITERAL, TenorLexer.TokenType.NONE_KW, TenorLexer.TokenType.CURRENCY_LITERAL)) {
            return;
        }

        // Regular strings or f-strings
        if (check(TenorLexer.TokenType.F_KW) || check(TenorLexer.TokenType.QUOTATION_DLM)) {
            parseStringLiteral();
            return;
        }

        if (match(TenorLexer.TokenType.IDENTIFIER)) {
            while (!isAtEnd()) {
                if (match(TenorLexer.TokenType.DOT_DLM)) {
                    if (isValidMemberName(peek().type)) {
                        advance();
                    } else {
                        throw error(peek(), "Expected member name after '.'.");
                    }
                } else if (match(TenorLexer.TokenType.LPARENTHESIS_DLM)) {
                    if (!check(TenorLexer.TokenType.RPARENTHESIS_DLM)) {
                        parseArgument();
                        while (match(TenorLexer.TokenType.COMMA_DLM)) {
                            parseArgument();
                        }
                    }
                    consume(TenorLexer.TokenType.RPARENTHESIS_DLM, "Expected ')' after arguments.");
                } else if (match(TenorLexer.TokenType.LBRACKET_DLM)) {
                    parseExpression();
                    consume(TenorLexer.TokenType.RBRACKET_DLM, "Expected ']' after index expression.");
                } else {
                    break;
                }
            }
            return;
        }

        // Parenthesized expression: ( EXP )
        if (match(TenorLexer.TokenType.LPARENTHESIS_DLM)) {
            parseExpression();
            consume(TenorLexer.TokenType.RPARENTHESIS_DLM, "Expected ')' after expression.");
            return;
        }

        // List literal: [ EXP, ... ]
        if (match(TenorLexer.TokenType.LBRACKET_DLM)) {
            if (!check(TenorLexer.TokenType.RBRACKET_DLM)) {
                parseExpression();
                while (match(TenorLexer.TokenType.COMMA_DLM)) {
                    parseExpression();
                }
            }
            consume(TenorLexer.TokenType.RBRACKET_DLM, "Expected ']' after list literal.");
            return;
        }

        // Dict literal: { key: value, ... }
        if (match(TenorLexer.TokenType.LBRACE_DLM)) {
            if (!check(TenorLexer.TokenType.RBRACE_DLM)) {
                parseExpression();
                consume(TenorLexer.TokenType.COLON_DLM, "Expected ':' in dict literal.");
                parseExpression();
                while (match(TenorLexer.TokenType.COMMA_DLM)) {
                    if (check(TenorLexer.TokenType.RBRACE_DLM)) break;
                    parseExpression();
                    consume(TenorLexer.TokenType.COLON_DLM, "Expected ':' in dict literal.");
                    parseExpression();
                }
            }
            consume(TenorLexer.TokenType.RBRACE_DLM, "Expected '}' after dict literal.");
            return;
        }

        throw error(peek(), "Expected an expression, found '" + peek().text + "'.");
    }

    private void parseStringLiteral() {
        match(TenorLexer.TokenType.F_KW); // Optional f-string prefix
        consume(TenorLexer.TokenType.QUOTATION_DLM, "Expected opening quotation mark.");
        match(TenorLexer.TokenType.STRING_LITERAL); // Optional (allows empty string "")
        consume(TenorLexer.TokenType.QUOTATION_DLM, "Expected closing quotation mark.");
    }

    // =========================================================================
    // UTILITY & ERROR RECOVERY HELPERS
    // =========================================================================
    private void parseDataType() {
        if (isDataType(peek().type)) {
            advance();
        } else {
            throw error(peek(), "Expected a valid data type, found '" + peek().text + "'.");
        }
    }

    private boolean isDataType(TenorLexer.TokenType t) {
        return t == TenorLexer.TokenType.INT_DT || t == TenorLexer.TokenType.FLOAT_DT
            || t == TenorLexer.TokenType.BOOL_DT || t == TenorLexer.TokenType.STRING_DT
            || t == TenorLexer.TokenType.LIST_DT || t == TenorLexer.TokenType.DICT_DT
            || t == TenorLexer.TokenType.MONEY_DT || t == TenorLexer.TokenType.DURATION_DT
            || t == TenorLexer.TokenType.DATE_DT;
    }

    private boolean isAssignmentOperator(TenorLexer.TokenType t) {
        return t == TenorLexer.TokenType.ASSIGN_OP || t == TenorLexer.TokenType.ADD_ASSIGN_OP
            || t == TenorLexer.TokenType.SUB_ASSIGN_OP || t == TenorLexer.TokenType.MUL_ASSIGN_OP
            || t == TenorLexer.TokenType.DIV_ASSIGN_OP || t == TenorLexer.TokenType.FLRDIV_ASSIGN_OP
            || t == TenorLexer.TokenType.MOD_ASSIGN_OP || t == TenorLexer.TokenType.EXP_ASSIGN_OP
            || t == TenorLexer.TokenType.UNION_ASSIGN_OP || t == TenorLexer.TokenType.STEPUP_ASSIGN_OP
            || t == TenorLexer.TokenType.STEPDOWN_ASSIGN_OP || t == TenorLexer.TokenType.BPS_ASSIGN_OP
            || t == TenorLexer.TokenType.DSHIFTLEFT_ASSIGN_OP || t == TenorLexer.TokenType.DSHIFTRIGHT_ASSIGN_OP;
    }

    private boolean isValidMemberName(TenorLexer.TokenType t) {
        return t == TenorLexer.TokenType.IDENTIFIER || t == TenorLexer.TokenType.VALIDATE_RW
            || t == TenorLexer.TokenType.OUTGOING_LINKS_RW || t == TenorLexer.TokenType.INCOMING_LINKS_RW;
    }

    private boolean isAtEnd() {
        return current >= tokens.size();
    }

    private Token peek() {
        if (isAtEnd()) {
            Token last = tokens.isEmpty()
                ? new Token(TenorLexer.TokenType.INVALID_TOKEN, "EOF", 1, 1)
                : tokens.get(tokens.size() - 1);
            return new Token(TenorLexer.TokenType.INVALID_TOKEN, "EOF", last.line, last.column);
        }
        return tokens.get(current);
    }

    private Token peekNext() {
        if (current + 1 >= tokens.size()) {
            return new Token(TenorLexer.TokenType.INVALID_TOKEN, "EOF", peek().line, peek().column);
        }
        return tokens.get(current + 1);
    }

    private Token advance() {
        if (!isAtEnd()) current++;
        return tokens.get(current - 1);
    }

    private boolean check(TenorLexer.TokenType type) {
        return !isAtEnd() && peek().type == type;
    }

    private boolean match(TenorLexer.TokenType... types) {
        for (TenorLexer.TokenType type : types) {
            if (check(type)) {
                advance();
                return true;
            }
        }
        return false;
    }

    private Token consume(TenorLexer.TokenType expected, String message) {
        if (check(expected)) return advance();
        throw error(peek(), message);
    }

    private SyntaxException error(Token token, String message) {
        return new SyntaxException("Syntax Error at Line " + token.line + ", Col " + token.column + "(at '" + token.text + "'):" + message);
    }

    private void synchronize() {
        if (isAtEnd()) return;
        int errorLine = peek().line;
        while (!isAtEnd() && peek().line == errorLine) {
            advance();
        }
    }

    private static class SyntaxException extends RuntimeException {
        public SyntaxException(String message) {
            super(message);
        }
    }
}
