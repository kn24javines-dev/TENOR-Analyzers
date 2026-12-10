import java.util.ArrayList;
import java.util.List;

public class TenorParser {
    private final List<Token> tokens;
    private final List<String> errors = new ArrayList<>();
    private TenorAST.Program program = new TenorAST.Program(new ArrayList<>());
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
            if (type == TenorLexer.TokenType.INVALID_TOKEN) {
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
        errors.clear();
        current = 0;
        List<TenorAST.Stmt> statements = new ArrayList<>();

        while (!isAtEnd()) {
            try {
                TenorAST.Stmt stmt = parseStatement();
                if (stmt != null) {
                    statements.add(stmt);
                }
            } catch (SyntaxException e) {
                errors.add(e.getMessage());
                synchronize();
            }
        }
        this.program = new TenorAST.Program(statements);
        return errors.isEmpty();
    }

    public List<String> getErrors() {
        return errors;
    }

    public TenorAST.Program getProgram() {
        return program;
    }

    // =========================================================================
    // STATEMENT ROUTER
    // =========================================================================
    private TenorAST.Stmt parseStatement() {
        TenorLexer.TokenType type = peek().type;

        switch (type) {
            case IF_RW:
                return parseIfStatement();
            case MATCH_KW:
                return parseMatchStatement();
            case FOR_RW:
                return parseForStatement();
            case WHILE_RW:
                return parseWhileStatement();
            case BREAK_RW:
            case CONTINUE_RW:
            case PASS_RW:
                return new TenorAST.LoopControlStmt(advance());
            case PRINT_RW:
                return parseOutputStatement();
            case DEF_RW:
                return parseFunctionDef();
            case RETURN_RW:
                return parseReturnStatement();
            case IMPORT_RW:
            case FROM_KW:
                return parseImportStatement();
            case TRY_RW:
                return parseTryStatement();
            case RAISE_RW:
                return parseRaiseStatement();
            case LET_RW:
                return parseLetStatement();
            case ENTITY_RW:
            case LINK_RW:
                return parseEntityOrLinkDeclaration();
            case BIND_OP:
                return parsePolicyDirective();
            case TRACE_RW:
                return parseTraceStatement();
            case MANIFEST_RW:
                return new TenorAST.ManifestStmt(advance());
            case IDENTIFIER:
                if (isAssignmentOperator(peekNext().type)) {
                    return parseAssignmentOrInputStatement();
                } else if (peekNext().type == TenorLexer.TokenType.COLON_DLM) {
                    Token nameTok = advance();
                    advance(); // ':'
                    Token typeTok = parseDataType();
                    TenorAST.Expr init = null;
                    SourceInfo sourceInfo = new SourceInfo(null, null);
                    if (match(TenorLexer.TokenType.ASSIGN_OP)) {
                        init = parseExpression();
                        sourceInfo = parseSourceBinding();
                    }
                    return new TenorAST.TypedDeclStmt(nameTok, typeTok, init, sourceInfo.sourceName, sourceInfo.sourceToken);
                } else {
                    TenorAST.Expr expr = parseExpression();
                    return new TenorAST.ExprStmt(expr);
                }
            default:
                throw error(peek(), "Unexpected token '" + peek().text + "' at start of statement.");
        }
    }

    // =========================================================================
    // g. CONDITIONAL STATEMENTS (if / elif / else, match / case)
    // =========================================================================
    private TenorAST.IfStmt parseIfStatement() {
        Token ifTok = consume(TenorLexer.TokenType.IF_RW, "Expected 'if'.");
        TenorAST.Expr ifCond = parseExpression();
        Token colon = consume(TenorLexer.TokenType.COLON_DLM, "Expected ':' after if condition.");
        List<TenorAST.Stmt> ifBody = parseBlock(ifTok.column, colon.line);

        List<TenorAST.IfBranch> branches = new ArrayList<>();
        branches.add(new TenorAST.IfBranch(ifTok, ifCond, ifBody));

        while (!isAtEnd() && check(TenorLexer.TokenType.ELIF_RW) && peek().column == ifTok.column) {
            Token elifTok = advance();
            TenorAST.Expr elifCond = parseExpression();
            Token elifColon = consume(TenorLexer.TokenType.COLON_DLM, "Expected ':' after elif condition.");
            List<TenorAST.Stmt> elifBody = parseBlock(elifTok.column, elifColon.line);
            branches.add(new TenorAST.IfBranch(elifTok, elifCond, elifBody));
        }

        List<TenorAST.Stmt> elseBody = null;
        if (!isAtEnd() && check(TenorLexer.TokenType.ELSE_RW) && peek().column == ifTok.column) {
            Token elseTok = advance();
            Token elseColon = consume(TenorLexer.TokenType.COLON_DLM, "Expected ':' after 'else'.");
            elseBody = parseBlock(elseTok.column, elseColon.line);
        }

        return new TenorAST.IfStmt(ifTok, branches, elseBody);
    }

    private TenorAST.MatchStmt parseMatchStatement() {
        Token matchTok = consume(TenorLexer.TokenType.MATCH_KW, "Expected 'match'.");
        TenorAST.Expr target = parseExpression();
        Token colon = consume(TenorLexer.TokenType.COLON_DLM, "Expected ':' after match expression.");

        if (isAtEnd() || peek().line <= colon.line || peek().column <= matchTok.column) {
            throw error(peek(), "Expected indented 'case' clause inside match statement.");
        }

        int caseCol = peek().column;
        List<TenorAST.CaseClause> cases = new ArrayList<>();

        while (!isAtEnd() && peek().column == caseCol && check(TenorLexer.TokenType.CASE_KW)) {
            Token caseTok = advance();
            boolean isWildcard = false;
            TenorAST.Expr pattern = null;
            if (check(TenorLexer.TokenType.IDENTIFIER) && peek().text.equals("_")) {
                advance(); // wildcard '_'
                isWildcard = true;
            } else {
                pattern = parseExpression();
            }
            Token caseColon = consume(TenorLexer.TokenType.COLON_DLM, "Expected ':' after case pattern.");
            List<TenorAST.Stmt> caseBody = parseBlock(caseTok.column, caseColon.line);
            cases.add(new TenorAST.CaseClause(caseTok, isWildcard, pattern, caseBody));
        }

        if (cases.isEmpty()) {
            throw error(peek(), "Match statement must contain at least one 'case' clause.");
        }

        return new TenorAST.MatchStmt(matchTok, target, cases);
    }

    // =========================================================================
    // h. ITERATIVE & LOOP CONTROL STATEMENTS (for, while)
    // =========================================================================
    private TenorAST.ForStmt parseForStatement() {
        Token forTok = consume(TenorLexer.TokenType.FOR_RW, "Expected 'for'.");
        Token loopVar = consume(TenorLexer.TokenType.IDENTIFIER, "Expected loop variable after 'for'.");
        consume(TenorLexer.TokenType.IN_RW, "Expected 'in' after loop variable.");
        TenorAST.Expr iterable = parseExpression();
        Token colon = consume(TenorLexer.TokenType.COLON_DLM, "Expected ':' after for-loop header.");
        List<TenorAST.Stmt> body = parseBlock(forTok.column, colon.line);

        List<TenorAST.Stmt> elseBody = null;
        if (!isAtEnd() && check(TenorLexer.TokenType.ELSE_RW) && peek().column == forTok.column) {
            Token elseTok = advance();
            Token elseColon = consume(TenorLexer.TokenType.COLON_DLM, "Expected ':' after 'else'.");
            elseBody = parseBlock(elseTok.column, elseColon.line);
        }

        return new TenorAST.ForStmt(forTok, loopVar, iterable, body, elseBody);
    }

    private TenorAST.WhileStmt parseWhileStatement() {
        Token whileTok = consume(TenorLexer.TokenType.WHILE_RW, "Expected 'while'.");
        TenorAST.Expr condition = parseExpression();
        Token colon = consume(TenorLexer.TokenType.COLON_DLM, "Expected ':' after while condition.");
        List<TenorAST.Stmt> body = parseBlock(whileTok.column, colon.line);

        List<TenorAST.Stmt> elseBody = null;
        if (!isAtEnd() && check(TenorLexer.TokenType.ELSE_RW) && peek().column == whileTok.column) {
            Token elseTok = advance();
            Token elseColon = consume(TenorLexer.TokenType.COLON_DLM, "Expected ':' after 'else'.");
            elseBody = parseBlock(elseTok.column, elseColon.line);
        }

        return new TenorAST.WhileStmt(whileTok, condition, body, elseBody);
    }

    // =========================================================================
    // d & e. INPUT & OUTPUT STATEMENTS
    // =========================================================================
    private TenorAST.PrintStmt parseOutputStatement() {
        Token printTok = consume(TenorLexer.TokenType.PRINT_RW, "Expected 'print'.");
        consume(TenorLexer.TokenType.LPARENTHESIS_DLM, "Expected '(' after 'print'.");

        List<TenorAST.Expr> args = new ArrayList<>();
        if (!check(TenorLexer.TokenType.RPARENTHESIS_DLM)) {
            args.add(parseExpression());
            while (match(TenorLexer.TokenType.COMMA_DLM)) {
                args.add(parseExpression());
            }
        }
        consume(TenorLexer.TokenType.RPARENTHESIS_DLM, "Expected ')' after print arguments.");
        return new TenorAST.PrintStmt(printTok, args);
    }

    // =========================================================================
    // f. ASSIGNMENT & INPUT STATEMENTS
    // =========================================================================
    private TenorAST.AssignStmt parseAssignmentOrInputStatement() {
        Token target = consume(TenorLexer.TokenType.IDENTIFIER, "Expected identifier.");
        Token op = advance(); // Validated as assignment operator by router

        // Typed input: x = int(input("..."))
        if (op.type == TenorLexer.TokenType.ASSIGN_OP && isDataType(peek().type)) {
            Token castTok = advance();
            consume(TenorLexer.TokenType.LPARENTHESIS_DLM, "Expected '(' after type cast.");
            TenorAST.InputExpr inputExpr = parseInputCall(castTok);
            consume(TenorLexer.TokenType.RPARENTHESIS_DLM, "Expected ')' after type-casted input.");
            return new TenorAST.AssignStmt(target, op, inputExpr, null, null);
        }

        // Plain input: x = input("...")
        if (op.type == TenorLexer.TokenType.ASSIGN_OP && check(TenorLexer.TokenType.INPUT_RW)) {
            TenorAST.InputExpr inputExpr = parseInputCall(null);
            return new TenorAST.AssignStmt(target, op, inputExpr, null, null);
        }

        TenorAST.Expr value = parseExpression();
        SourceInfo sourceInfo = parseSourceBinding();
        return new TenorAST.AssignStmt(target, op, value, sourceInfo.sourceName, sourceInfo.sourceToken);
    }

    private TenorAST.InputExpr parseInputCall(Token castTok) {
        Token inputTok = consume(TenorLexer.TokenType.INPUT_RW, "Expected 'input'.");
        consume(TenorLexer.TokenType.LPARENTHESIS_DLM, "Expected '(' after 'input'.");
        String prompt = null;
        if (check(TenorLexer.TokenType.QUOTATION_DLM) || check(TenorLexer.TokenType.F_KW)) {
            TenorAST.LiteralExpr strLit = parseStringLiteral();
            prompt = strLit.text;
        }
        consume(TenorLexer.TokenType.RPARENTHESIS_DLM, "Expected ')' after input prompt.");
        return new TenorAST.InputExpr(
            castTok != null ? castTok.line : inputTok.line,
            castTok != null ? castTok.column : inputTok.column,
            castTok,
            prompt
        );
    }

    // =========================================================================
    // i. FUNCTION DEFINITION & RETURN STATEMENTS
    // =========================================================================
    private TenorAST.FuncDefStmt parseFunctionDef() {
        Token defTok = consume(TenorLexer.TokenType.DEF_RW, "Expected 'def'.");
        Token nameTok = consume(TenorLexer.TokenType.IDENTIFIER, "Expected function name.");
        consume(TenorLexer.TokenType.LPARENTHESIS_DLM, "Expected '(' after function name.");

        List<TenorAST.Param> params = new ArrayList<>();
        if (!check(TenorLexer.TokenType.RPARENTHESIS_DLM)) {
            params.add(parseParameter());
            while (match(TenorLexer.TokenType.COMMA_DLM)) {
                params.add(parseParameter());
            }
        }
        consume(TenorLexer.TokenType.RPARENTHESIS_DLM, "Expected ')' after parameters.");

        Token returnTypeTok = null;
        if (match(TenorLexer.TokenType.ARROW_OP)) {
            returnTypeTok = parseDataType();
        }

        Token colon = consume(TenorLexer.TokenType.COLON_DLM, "Expected ':' after function header.");
        List<TenorAST.Stmt> body = parseBlock(defTok.column, colon.line);
        return new TenorAST.FuncDefStmt(defTok, nameTok, params, returnTypeTok, body);
    }

    private TenorAST.Param parseParameter() {
        Token paramName = consume(TenorLexer.TokenType.IDENTIFIER, "Expected parameter name.");
        Token paramType = null;
        if (match(TenorLexer.TokenType.COLON_DLM)) {
            paramType = parseDataType();
        }
        return new TenorAST.Param(paramName, paramType);
    }

    private TenorAST.ReturnStmt parseReturnStatement() {
        Token retTok = consume(TenorLexer.TokenType.RETURN_RW, "Expected 'return'.");
        TenorAST.Expr value = null;
        if (!isAtEnd() && peek().line == retTok.line) {
            value = parseExpression();
        }
        return new TenorAST.ReturnStmt(retTok, value);
    }

    // =========================================================================
    // j. MODULE IMPORT STATEMENTS
    // =========================================================================
    private TenorAST.ImportStmt parseImportStatement() {
        if (match(TenorLexer.TokenType.IMPORT_RW)) {
            Token kw = tokens.get(current - 1);
            String modulePath = parseModuleName();
            Token alias = null;
            if (match(TenorLexer.TokenType.AS_RW)) {
                alias = consume(TenorLexer.TokenType.IDENTIFIER, "Expected alias after 'as'.");
            }
            return new TenorAST.ImportStmt(kw, modulePath, alias, new ArrayList<>());
        } else {
            Token kw = consume(TenorLexer.TokenType.FROM_KW, "Expected 'from'.");
            String modulePath = parseModuleName();
            consume(TenorLexer.TokenType.IMPORT_RW, "Expected 'import' after module name.");
            List<Token> symbols = new ArrayList<>();
            symbols.add(parseImportTarget());
            while (match(TenorLexer.TokenType.COMMA_DLM)) {
                symbols.add(parseImportTarget());
            }
            return new TenorAST.ImportStmt(kw, modulePath, null, symbols);
        }
    }

    private String parseModuleName() {
        StringBuilder sb = new StringBuilder();
        sb.append(consume(TenorLexer.TokenType.IDENTIFIER, "Expected module name.").text);
        while (match(TenorLexer.TokenType.DOT_DLM)) {
            sb.append(".");
            sb.append(consume(TenorLexer.TokenType.IDENTIFIER, "Expected submodule name after '.'.").text);
        }
        return sb.toString();
    }

    private Token parseImportTarget() {
        if (check(TenorLexer.TokenType.IDENTIFIER) || isDataType(peek().type)) {
            return advance();
        } else {
            throw error(peek(), "Expected imported symbol name.");
        }
    }

    // =========================================================================
    // k. EXCEPTION HANDLING STATEMENTS (try / except / finally, raise)
    // =========================================================================
    private TenorAST.TryStmt parseTryStatement() {
        Token tryTok = consume(TenorLexer.TokenType.TRY_RW, "Expected 'try'.");
        Token tryColon = consume(TenorLexer.TokenType.COLON_DLM, "Expected ':' after 'try'.");
        List<TenorAST.Stmt> tryBody = parseBlock(tryTok.column, tryColon.line);

        List<TenorAST.ExceptClause> exceptClauses = new ArrayList<>();
        while (!isAtEnd() && check(TenorLexer.TokenType.EXCEPT_RW) && peek().column == tryTok.column) {
            Token exTok = advance();
            Token excType = consume(TenorLexer.TokenType.IDENTIFIER, "Expected exception type after 'except'.");
            Token exColon = consume(TenorLexer.TokenType.COLON_DLM, "Expected ':' after exception type.");
            List<TenorAST.Stmt> exBody = parseBlock(exTok.column, exColon.line);
            exceptClauses.add(new TenorAST.ExceptClause(exTok, excType, exBody));
        }

        if (exceptClauses.isEmpty()) {
            throw error(peek(), "Expected at least one 'except' clause after 'try' block.");
        }

        List<TenorAST.Stmt> finallyBody = null;
        if (!isAtEnd() && check(TenorLexer.TokenType.FINALLY_RW) && peek().column == tryTok.column) {
            Token finTok = advance();
            Token finColon = consume(TenorLexer.TokenType.COLON_DLM, "Expected ':' after 'finally'.");
            finallyBody = parseBlock(finTok.column, finColon.line);
        }

        return new TenorAST.TryStmt(tryTok, tryBody, exceptClauses, finallyBody);
    }

    private TenorAST.RaiseStmt parseRaiseStatement() {
        Token raiseTok = consume(TenorLexer.TokenType.RAISE_RW, "Expected 'raise'.");
        Token excType = consume(TenorLexer.TokenType.IDENTIFIER, "Expected exception type after 'raise'.");
        consume(TenorLexer.TokenType.LPARENTHESIS_DLM, "Expected '(' after exception type.");
        TenorAST.LiteralExpr msgLit = parseStringLiteral();
        consume(TenorLexer.TokenType.RPARENTHESIS_DLM, "Expected ')' after error message.");
        return new TenorAST.RaiseStmt(raiseTok, excType, msgLit.text);
    }

    // =========================================================================
    // b & c. TENOR DECLARATIONS (let, entity, link, @policy, trace, manifest)
    // =========================================================================
    private TenorAST.LetStmt parseLetStatement() {
        Token letTok = consume(TenorLexer.TokenType.LET_RW, "Expected 'let'.");
        Token nameTok = consume(TenorLexer.TokenType.IDENTIFIER, "Expected variable name after 'let'.");

        Token typeTok = null;
        boolean isLinkDecl = false;
        Token fromEntity = null;
        Token toEntity = null;

        if (match(TenorLexer.TokenType.COLON_DLM)) {
            if (isDataType(peek().type)) {
                typeTok = advance();
            } else if (check(TenorLexer.TokenType.IDENTIFIER)) {
                typeTok = advance();

                if (check(TenorLexer.TokenType.LINK_RW)) {
                    isLinkDecl = true;
                    advance();

                    consume(TenorLexer.TokenType.FROM_KW, "Expected 'from' in link instantiation.");
                    fromEntity = consume(TenorLexer.TokenType.IDENTIFIER, "Expected source entity identifier after 'from'.");
                    consume(TenorLexer.TokenType.TO_KW, "Expected 'to' in link instantiation.");
                    toEntity = consume(TenorLexer.TokenType.IDENTIFIER, "Expected target entity identifier after 'to'.");
                }
            } else {
                throw error(peek(), "Expected data type or link identifier after ':'.");
            }
        }
        consume(TenorLexer.TokenType.ASSIGN_OP, "Expected '=' in let declaration.");
        TenorAST.Expr initializer = parseExpression();
        SourceInfo sourceInfo = parseSourceBinding();

        return new TenorAST.LetStmt(
            letTok, nameTok, typeTok, isLinkDecl, fromEntity, toEntity,
            initializer, sourceInfo.sourceName, sourceInfo.sourceToken
        );
    }

    private TenorAST.EntityOrLinkStmt parseEntityOrLinkDeclaration() {
        Token header = advance(); // ENTITY_RW or LINK_RW
        boolean isLink = header.type == TenorLexer.TokenType.LINK_RW;
        Token name = consume(TenorLexer.TokenType.IDENTIFIER, "Expected entity/link name.");

        consume(TenorLexer.TokenType.COLON_DLM, "Expected ':' after entity/link name.");

        if (isAtEnd() || peek().line <= name.line || peek().column <= header.column) {
            throw error(peek(), "Expected indented fields for entity/link.");
        }

        int fieldCol = peek().column;
        List<TenorAST.FieldDecl> fields = new ArrayList<>();
        while (!isAtEnd() && peek().column >= fieldCol) {
            Token fieldName = consume(TenorLexer.TokenType.IDENTIFIER, "Expected field name.");
            consume(TenorLexer.TokenType.COLON_DLM, "Expected ':' after field name.");
            Token fieldType = parseDataType();

            TenorAST.Expr defaultVal = null;
            if (match(TenorLexer.TokenType.ASSIGN_OP)) {
                defaultVal = parseExpression();
            }
            fields.add(new TenorAST.FieldDecl(fieldName, fieldType, defaultVal));
        }

        return new TenorAST.EntityOrLinkStmt(header, isLink, name, fields);
    }

    private TenorAST.PolicyStmt parsePolicyDirective() {
        consume(TenorLexer.TokenType.BIND_OP, "Expected '@'.");
        Token policyTok = consume(TenorLexer.TokenType.POLICY_RW, "Expected 'policy' after '@'.");
        consume(TenorLexer.TokenType.COLON_DLM, "Expected ':' after '@policy'.");
        TenorAST.LiteralExpr strLit = parseStringLiteral();
        return new TenorAST.PolicyStmt(policyTok, strLit.text);
    }

    private TenorAST.TraceStmt parseTraceStatement() {
        Token traceTok = consume(TenorLexer.TokenType.TRACE_RW, "Expected 'trace'.");
        consume(TenorLexer.TokenType.LPARENTHESIS_DLM, "Expected '(' after 'trace'.");
        TenorAST.Expr target = parseExpression();
        consume(TenorLexer.TokenType.RPARENTHESIS_DLM, "Expected ')' after trace target.");
        return new TenorAST.TraceStmt(traceTok, target);
    }

    private static class SourceInfo {
        final String sourceName;
        final Token sourceToken;

        SourceInfo(String sourceName, Token sourceToken) {
            this.sourceName = sourceName;
            this.sourceToken = sourceToken;
        }
    }

    private SourceInfo parseSourceBinding() {
        if (check(TenorLexer.TokenType.BIND_OP)) {
            Token next = peekNext();
            if (next.type == TenorLexer.TokenType.SOURCE_RW) {
                advance(); // '@'
                Token srcTok = advance(); // 'source'
                consume(TenorLexer.TokenType.LPARENTHESIS_DLM, "Expected '(' after '@source'.");
                TenorAST.LiteralExpr strLit = parseStringLiteral();
                consume(TenorLexer.TokenType.RPARENTHESIS_DLM, "Expected ')' after source name.");
                return new SourceInfo(strLit.text, srcTok);
            }
        }
        return new SourceInfo(null, null);
    }

    // =========================================================================
    // BLOCKS (Column-based Indentation Tracking)
    // =========================================================================
    private List<TenorAST.Stmt> parseBlock(int parentCol, int headerLine) {
        if (isAtEnd() || peek().line <= headerLine || peek().column <= parentCol) {
            throw error(peek(), "Expected an indented block on the next line.");
        }

        int blockCol = peek().column;
        List<TenorAST.Stmt> blockStmts = new ArrayList<>();
        while (!isAtEnd() && peek().column >= blockCol) {
            blockStmts.add(parseStatement());
        }
        return blockStmts;
    }

    // =========================================================================
    // EXPRESSIONS (Operator Precedence Climbing)
    // =========================================================================
    private TenorAST.Expr parseExpression() {
        return parseLogicalOr();
    }

    private TenorAST.Expr parseLogicalOr() {
        TenorAST.Expr expr = parseLogicalAnd();
        while (match(TenorLexer.TokenType.OR_OP)) {
            Token op = tokens.get(current - 1);
            TenorAST.Expr right = parseLogicalAnd();
            expr = new TenorAST.BinaryExpr(expr, op, right);
        }
        return expr;
    }

    private TenorAST.Expr parseLogicalAnd() {
        TenorAST.Expr expr = parseLogicalNot();
        while (match(TenorLexer.TokenType.AND_OP)) {
            Token op = tokens.get(current - 1);
            TenorAST.Expr right = parseLogicalNot();
            expr = new TenorAST.BinaryExpr(expr, op, right);
        }
        return expr;
    }

    private TenorAST.Expr parseLogicalNot() {
        if (match(TenorLexer.TokenType.NOT_OP)) {
            Token op = tokens.get(current - 1);
            TenorAST.Expr operand = parseLogicalNot();
            return new TenorAST.UnaryExpr(op, operand);
        }
        return parseRelational();
    }

    private TenorAST.Expr parseRelational() {
        TenorAST.Expr expr = parseTemporal();
        while (match(
            TenorLexer.TokenType.EQUALS_OP, TenorLexer.TokenType.NOT_EQUALS_OP,
            TenorLexer.TokenType.LESS_THAN_OP, TenorLexer.TokenType.GREATER_THAN_OP,
            TenorLexer.TokenType.LESSTHAN_OR_EQUAL_OP, TenorLexer.TokenType.GREATERTHAN_OR_EQUAL_OP
        )) {
            Token op = tokens.get(current - 1);
            TenorAST.Expr right = parseTemporal();
            expr = new TenorAST.BinaryExpr(expr, op, right);
        }
        return expr;
    }

    private TenorAST.Expr parseTemporal() {
        TenorAST.Expr expr = parseAdditive();
        while (match(TenorLexer.TokenType.DSHIFTLEFT_OP, TenorLexer.TokenType.DSHIFTRIGHT_OP)) {
            Token op = tokens.get(current - 1);
            TenorAST.Expr right = parseAdditive();
            expr = new TenorAST.BinaryExpr(expr, op, right);
        }
        return expr;
    }

    private TenorAST.Expr parseAdditive() {
        TenorAST.Expr expr = parseMultiplicative();
        while (match(
            TenorLexer.TokenType.PLUS_OP, TenorLexer.TokenType.MINUS_OP,
            TenorLexer.TokenType.STEPUP_OP, TenorLexer.TokenType.STEPDOWN_OP
        )) {
            Token op = tokens.get(current - 1);
            TenorAST.Expr right = parseMultiplicative();
            expr = new TenorAST.BinaryExpr(expr, op, right);
        }
        return expr;
    }

    private TenorAST.Expr parseMultiplicative() {
        TenorAST.Expr expr = parsePower();
        while (match(
            TenorLexer.TokenType.MULTIPLY_OP, TenorLexer.TokenType.DIVIDE_OP,
            TenorLexer.TokenType.FLRDIV_OP, TenorLexer.TokenType.MODULO_OP, TenorLexer.TokenType.BPS_OP
        )) {
            Token op = tokens.get(current - 1);
            TenorAST.Expr right = parsePower();
            expr = new TenorAST.BinaryExpr(expr, op, right);
        }
        return expr;
    }

    private TenorAST.Expr parsePower() {
        TenorAST.Expr expr = parseUnary();
        if (match(TenorLexer.TokenType.POWER_OP)) {
            Token op = tokens.get(current - 1);
            TenorAST.Expr right = parsePower();
            expr = new TenorAST.BinaryExpr(expr, op, right);
        }
        return expr;
    }

    private TenorAST.Arg parseArgument() {
        Token keywordName = null;
        if (check(TenorLexer.TokenType.IDENTIFIER) && peekNext().type == TenorLexer.TokenType.ASSIGN_OP) {
            keywordName = advance();
            advance(); // '='
        }
        TenorAST.Expr val = parseExpression();
        return new TenorAST.Arg(keywordName, val);
    }

    private TenorAST.Expr parseUnary() {
        if (match(TenorLexer.TokenType.PLUS_OP, TenorLexer.TokenType.MINUS_OP)) {
            Token op = tokens.get(current - 1);
            TenorAST.Expr operand = parseUnary();
            return new TenorAST.UnaryExpr(op, operand);
        }
        return parsePrimary();
    }

    // [Parser/Date Literal]: Check for MM-DD-YYYY tokens with no spaces between them
    private boolean isDateLiteralTokens() {
        if (current + 4 >= tokens.size()) return false;
        Token t0 = tokens.get(current);
        Token t1 = tokens.get(current + 1);
        Token t2 = tokens.get(current + 2);
        Token t3 = tokens.get(current + 3);
        Token t4 = tokens.get(current + 4);

        if (t0.type != TenorLexer.TokenType.INT_LITERAL
            || t1.type != TenorLexer.TokenType.MINUS_OP
            || t2.type != TenorLexer.TokenType.INT_LITERAL
            || t3.type != TenorLexer.TokenType.MINUS_OP
            || t4.type != TenorLexer.TokenType.INT_LITERAL) {
            return false;
        }
        if (t0.line != t1.line || t1.line != t2.line || t2.line != t3.line || t3.line != t4.line) {
            return false;
        }
        if (t0.text.length() != 2 || t2.text.length() != 2 || t4.text.length() != 4) {
            return false;
        }
        return t1.column == t0.column + 2
            && t2.column == t1.column + 1
            && t3.column == t2.column + 2
            && t4.column == t3.column + 1;
    }

    private TenorAST.Expr parsePrimary() {
        // Date literal in MM-DD-YYYY format
        if (isDateLiteralTokens()) {
            Token mm = advance();
            advance(); // '-'
            Token dd = advance();
            advance(); // '-'
            Token yyyy = advance();
            String dateText = mm.text + "-" + dd.text + "-" + yyyy.text;
            return new TenorAST.LiteralExpr(mm.line, mm.column, TenorAST.LiteralKind.DATE, dateText, null);
        }

        // Numbers, Money literals (e.g., 100_000 PHP), Durations (e.g., 5y), and Dates
        if (match(TenorLexer.TokenType.INT_LITERAL, TenorLexer.TokenType.FLOAT_LITERAL, TenorLexer.TokenType.DURATION_LITERAL, TenorLexer.TokenType.DATE_LITERAL)) {
            Token num = tokens.get(current - 1);
            if (num.type == TenorLexer.TokenType.DATE_LITERAL) {
                return new TenorAST.LiteralExpr(num.line, num.column, TenorAST.LiteralKind.DATE, num.text, null);
            }
            if (num.type == TenorLexer.TokenType.DURATION_LITERAL) {
                String unit = num.text.isEmpty() ? "" : num.text.substring(num.text.length() - 1);
                return new TenorAST.LiteralExpr(num.line, num.column, TenorAST.LiteralKind.DURATION, num.text, unit);
            }

            if (!isAtEnd() && peek().line == num.line) {
                if (check(TenorLexer.TokenType.CURRENCY_LITERAL)) {
                    Token cur = advance();
                    return new TenorAST.LiteralExpr(num.line, num.column, TenorAST.LiteralKind.MONEY, num.text, cur.text);
                } else if (check(TenorLexer.TokenType.IDENTIFIER) && peek().column == num.column + num.text.length()) {
                    Token unitTok = advance();
                    return new TenorAST.LiteralExpr(
                        num.line, num.column, TenorAST.LiteralKind.DURATION, num.text + unitTok.text, unitTok.text
                    );
                }
            }

            TenorAST.LiteralKind kind = (num.type == TenorLexer.TokenType.FLOAT_LITERAL)
                ? TenorAST.LiteralKind.FLOAT
                : TenorAST.LiteralKind.INT;
            return new TenorAST.LiteralExpr(num.line, num.column, kind, num.text, null);
        }

        if (match(TenorLexer.TokenType.BOOL_LITERAL)) {
            Token tok = tokens.get(current - 1);
            return new TenorAST.LiteralExpr(tok.line, tok.column, TenorAST.LiteralKind.BOOL, tok.text, null);
        }

        if (match(TenorLexer.TokenType.NONE_KW)) {
            Token tok = tokens.get(current - 1);
            return new TenorAST.LiteralExpr(tok.line, tok.column, TenorAST.LiteralKind.NONE, tok.text, null);
        }

        if (match(TenorLexer.TokenType.CURRENCY_LITERAL)) {
            Token tok = tokens.get(current - 1);
            return new TenorAST.LiteralExpr(tok.line, tok.column, TenorAST.LiteralKind.CURRENCY, tok.text, tok.text);
        }

        // Regular strings or f-strings
        if (check(TenorLexer.TokenType.F_KW) || check(TenorLexer.TokenType.QUOTATION_DLM)) {
            return parseStringLiteral();
        }

        // Type-cast call in expression position
        if (isDataType(peek().type) && peekNext().type == TenorLexer.TokenType.LPARENTHESIS_DLM) {
            Token typeTok = advance();
            TenorAST.Expr expr = new TenorAST.IdentifierExpr(typeTok);
            return parseMemberOrCall(expr);
        }

        if (match(TenorLexer.TokenType.IDENTIFIER)) {
            Token idTok = tokens.get(current - 1);
            TenorAST.Expr expr = new TenorAST.IdentifierExpr(idTok);
            return parseMemberOrCall(expr);
        }

        // Parenthesized expression: ( EXP )
        if (match(TenorLexer.TokenType.LPARENTHESIS_DLM)) {
            TenorAST.Expr expr = parseExpression();
            consume(TenorLexer.TokenType.RPARENTHESIS_DLM, "Expected ')' after expression.");
            return parseMemberOrCall(expr);
        }

        // List literal: [ EXP, ... ]
        if (match(TenorLexer.TokenType.LBRACKET_DLM)) {
            Token lbracket = tokens.get(current - 1);
            List<TenorAST.Expr> elements = new ArrayList<>();
            if (!check(TenorLexer.TokenType.RBRACKET_DLM)) {
                elements.add(parseExpression());
                while (match(TenorLexer.TokenType.COMMA_DLM)) {
                    elements.add(parseExpression());
                }
            }
            consume(TenorLexer.TokenType.RBRACKET_DLM, "Expected ']' after list literal.");
            return parseMemberOrCall(new TenorAST.ListExpr(lbracket, elements));
        }

        // Dict literal
        if (match(TenorLexer.TokenType.LBRACE_DLM)) {
            Token lbrace = tokens.get(current - 1);
            List<TenorAST.DictEntry> entries = new ArrayList<>();
            if (!check(TenorLexer.TokenType.RBRACE_DLM)) {
                TenorAST.Expr k = parseExpression();
                consume(TenorLexer.TokenType.COLON_DLM, "Expected ':' in dict literal.");
                TenorAST.Expr v = parseExpression();
                entries.add(new TenorAST.DictEntry(k, v));
                while (match(TenorLexer.TokenType.COMMA_DLM)) {
                    if (check(TenorLexer.TokenType.RBRACE_DLM)) break;
                    TenorAST.Expr nk = parseExpression();
                    consume(TenorLexer.TokenType.COLON_DLM, "Expected ':' in dict literal.");
                    TenorAST.Expr nv = parseExpression();
                    entries.add(new TenorAST.DictEntry(nk, nv));
                }
            }
            consume(TenorLexer.TokenType.RBRACE_DLM, "Expected '}' after dict literal.");
            return parseMemberOrCall(new TenorAST.DictExpr(lbrace, entries));
        }

        throw error(peek(), "Expected an expression, found '" + peek().text + "'.");
    }

    private TenorAST.Expr parseMemberOrCall(TenorAST.Expr expr) {
        while (!isAtEnd()) {
            if (match(TenorLexer.TokenType.DOT_DLM)) {
                if (isValidMemberName(peek().type)) {
                    Token member = advance();
                    expr = new TenorAST.MemberExpr(expr, member);
                } else {
                    throw error(peek(), "Expected member name after '.'.");
                }
            } else if (match(TenorLexer.TokenType.LPARENTHESIS_DLM)) {
                Token lparen = tokens.get(current - 1);
                List<TenorAST.Arg> args = new ArrayList<>();
                if (!check(TenorLexer.TokenType.RPARENTHESIS_DLM)) {
                    args.add(parseArgument());
                    while (match(TenorLexer.TokenType.COMMA_DLM)) {
                        args.add(parseArgument());
                    }
                }
                consume(TenorLexer.TokenType.RPARENTHESIS_DLM, "Expected ')' after arguments.");
                expr = new TenorAST.CallExpr(expr, lparen, args);
            } else if (match(TenorLexer.TokenType.LBRACKET_DLM)) {
                Token lbracket = tokens.get(current - 1);
                TenorAST.Expr indexExpr = parseExpression();
                consume(TenorLexer.TokenType.RBRACKET_DLM, "Expected ']' after index expression.");
                expr = new TenorAST.IndexExpr(expr, lbracket, indexExpr);
            } else {
                break;
            }
        }
        return expr;
    }

    private TenorAST.LiteralExpr parseStringLiteral() {
        boolean isFString = match(TenorLexer.TokenType.F_KW);
        Token openQuote = consume(TenorLexer.TokenType.QUOTATION_DLM, "Expected opening quotation mark.");
        String text = "";
        if (match(TenorLexer.TokenType.STRING_LITERAL)) {
            text = tokens.get(current - 1).text;
        }
        consume(TenorLexer.TokenType.QUOTATION_DLM, "Expected closing quotation mark.");
        return new TenorAST.LiteralExpr(
            openQuote.line,
            openQuote.column,
            isFString ? TenorAST.LiteralKind.FSTRING : TenorAST.LiteralKind.STRING,
            text,
            null
        );
    }

    // =========================================================================
    // UTILITY & ERROR RECOVERY HELPERS
    // =========================================================================
    private Token parseDataType() {
        if (isDataType(peek().type)) {
            return advance();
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
