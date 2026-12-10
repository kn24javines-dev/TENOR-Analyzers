import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// [Semantic Analyzer]: Connects Lexical -> Syntax -> Semantic and checks TENOR rules
public class SemanticAnalyzer {

    // [Result Records]: Data holders for SemanticUI and callers
    public static class Symbol {
        public final String name, kind, scope;
        public final int line, column;
        public final boolean fixedType;
        public String type, source, details;

        public Symbol(String name, String kind, String type, String scope, int line, int column, boolean fixedType, String source, String details) {
            this.name = name; this.kind = kind; this.type = type; this.scope = scope;
            this.line = line; this.column = column; this.fixedType = fixedType;
            this.source = source; this.details = details;
        }
    }

    public static class Result {
        public final String failedStage; // "NONE", "LEXICAL", "SYNTAX", "SEMANTIC"
        public final List<Token> tokens;
        public final List<String> lexicalErrors, syntaxErrors, semanticErrors, warnings, graphLinks, policies;
        public final List<Symbol> symbols;
        public final Map<String, String> sources;
        public final int entityCount, linkCount;

        Result(String failedStage, List<Token> tokens, List<String> lexErr, List<String> synErr,
               List<String> semErr, List<String> warn, List<Symbol> syms,
               int entityCount, int linkCount, List<String> graphLinks, List<String> policies, Map<String, String> sources) {
            this.failedStage = failedStage; this.tokens = tokens;
            this.lexicalErrors = lexErr; this.syntaxErrors = synErr;
            this.semanticErrors = semErr; this.warnings = warn;
            this.symbols = syms; this.entityCount = entityCount; this.linkCount = linkCount;
            this.graphLinks = graphLinks; this.policies = policies; this.sources = sources;
        }

        public boolean passed() { return "NONE".equals(failedStage); }
    }

    private static class StructDef {
        final String name;
        final boolean isLink;
        final Map<String, String> fields = new LinkedHashMap<>();
        final Set<String> hasDefault = new HashSet<>();
        StructDef(String name, boolean isLink) { this.name = name; this.isLink = isLink; }
    }

    private static class FuncDef {
        final String name, returnType;
        final List<String> paramTypes = new ArrayList<>();
        FuncDef(String name, String returnType) { this.name = name; this.returnType = returnType; }
    }

    private static class Scope {
        final String name;
        final Scope parent;
        final Map<String, Symbol> table = new LinkedHashMap<>();
        Scope(String name, Scope parent) { this.name = name; this.parent = parent; }
        Symbol find(String n) { Symbol s = table.get(n); return s != null ? s : (parent != null ? parent.find(n) : null); }
    }

    // [Pipeline Hook]: Runs Lexical -> Syntax -> Semantic in order
    public static Result run(String sourceCode) {
        String code = sourceCode == null ? "" : sourceCode;

        // Stage 1: Lexical
        List<Token> tokens = new ArrayList<>();
        List<String> lexErrors = new ArrayList<>();
        for (Lexeme lex : InputScanner.scan(code)) {
            TenorLexer.TokenType type = TenorLexer.getTokenType(lex);
            if (type == TenorLexer.TokenType.COMMENT) continue;
            if (type == TenorLexer.TokenType.INVALID_TOKEN || type == TenorLexer.TokenType.WILDCARD) {
                lexErrors.add("Lexical Error at Line " + lex.line + ", Col " + lex.column + ": Invalid token '" + lex.text + "'");
            } else {
                tokens.add(new Token(type, lex.text, lex.line, lex.column));
            }
        }
        if (!lexErrors.isEmpty()) return failResult("LEXICAL", tokens, lexErrors, Collections.emptyList());

        // Stage 2: Syntax
        TenorParser parser = new TenorParser(tokens);
        if (!parser.parseProgram()) return failResult("SYNTAX", tokens, lexErrors, new ArrayList<>(parser.getErrors()));

        // Stage 3: Semantic
        SemanticAnalyzer sa = new SemanticAnalyzer(tokens);
        sa.analyze();
        return new Result(sa.errors.isEmpty() ? "NONE" : "SEMANTIC", tokens, lexErrors, Collections.emptyList(),
            sa.errors, sa.warnings, sa.allSymbols, sa.entities.size(), sa.links.size(), sa.graphLinks, sa.policies, sa.sources);
    }

    private static Result failResult(String stage, List<Token> tokens, List<String> lexErr, List<String> synErr) {
        return new Result(stage, tokens, lexErr, synErr, Collections.emptyList(), Collections.emptyList(),
            Collections.emptyList(), 0, 0, Collections.emptyList(), Collections.emptyList(), Collections.emptyMap());
    }

    // [Analyzer State]: Built-ins, scopes, tables, and collected diagnostics
    private static final Pattern FSTRING_VAR = Pattern.compile("\\{\\s*([A-Za-z_][A-Za-z0-9_]*)\\s*}");
    private static final Set<String> BUILTINS = new HashSet<>(Arrays.asList(
        "range", "len", "abs", "min", "max", "sum", "round", "open", "str", "type",
        "int", "float", "bool", "string", "list", "dict", "print", "input"
    ));

    private final List<Token> tokens;
    private int current = 0;
    private final List<String> errors = new ArrayList<>(), warnings = new ArrayList<>(), graphLinks = new ArrayList<>(), policies = new ArrayList<>();
    private final List<Symbol> allSymbols = new ArrayList<>();
    private final Map<String, StructDef> entities = new LinkedHashMap<>(), links = new LinkedHashMap<>();
    private final Map<String, FuncDef> functions = new LinkedHashMap<>();
    private final Map<String, String> sources = new LinkedHashMap<>();

    private Scope scope = new Scope("global", null);
    private int loopDepth = 0;
    private FuncDef currentFunc = null;
    private boolean sawReturn = false;

    public SemanticAnalyzer(List<Token> tokens) { this.tokens = tokens; }

    public void analyze() {
        while (!isAtEnd()) checkStatement();
    }

    // [Statement Checks]: Validate each statement against TENOR semantic rules
    private void checkStatement() {
        Token tok = peek();
        switch (tok.type) {
            case ENTITY_RW: case LINK_RW: checkEntityOrLink(); break;
            case LET_RW: checkLet(); break;
            case BIND_OP: checkPolicy(); break;
            case DEF_RW: checkFunction(); break;
            case RETURN_RW: checkReturn(); break;
            case IF_RW: checkIf(); break;
            case MATCH_KW: checkMatch(); break;
            case FOR_RW: checkFor(); break;
            case WHILE_RW: checkWhile(); break;
            case BREAK_RW: case CONTINUE_RW:
                advance();
                if (loopDepth <= 0) addError(tok, "'" + tok.text + "' can only be used inside a loop.");
                break;
            case PASS_RW: advance(); break;
            case PRINT_RW: checkPrint(); break;
            case IMPORT_RW: case FROM_KW: checkImport(); break;
            case TRY_RW: checkTry(); break;
            case RAISE_RW: advance(); advance(); advance(); readString(); advance(); break;
            case TRACE_RW: checkTrace(); break;
            case MANIFEST_RW:
                advance();
                if (policies.isEmpty()) addWarning(tok, "'manifest' used before any @policy: directive.");
                break;
            case IDENTIFIER:
                if (isAssignOp(peekNext().type)) checkAssignment();
                else if (peekNext().type == TenorLexer.TokenType.COLON_DLM) checkTypedDecl();
                else checkExpression();
                break;
            default: advance(); break;
        }
    }

    private void checkEntityOrLink() {
        Token header = advance();
        boolean isLink = header.type == TenorLexer.TokenType.LINK_RW;
        String label = isLink ? "link" : "entity";
        Token nameTok = advance();
        advance(); // ':'

        if (entities.containsKey(nameTok.text) || links.containsKey(nameTok.text) || scope.table.containsKey(nameTok.text)) {
            addError(nameTok, "Duplicate " + label + " name '" + nameTok.text + "'.");
        }

        StructDef def = new StructDef(nameTok.text, isLink);
        if (!isAtEnd() && peek().line > nameTok.line && peek().column > header.column) {
            int col = peek().column;
            while (!isAtEnd() && peek().column >= col) {
                Token fName = advance();
                advance(); // ':'
                Token fType = advance();
                if (def.fields.containsKey(fName.text)) {
                    addError(fName, "Duplicate field '" + fName.text + "' in " + label + " '" + nameTok.text + "'.");
                } else {
                    def.fields.put(fName.text, fType.text);
                }
                if (match(TenorLexer.TokenType.ASSIGN_OP)) {
                    def.hasDefault.add(fName.text);
                    Token valTok = peek();
                    String valType = checkExpression();
                    if (!typesMatch(valType, fType.text)) {
                        addError(valTok, "Default value type '" + valType + "' does not match field '" + fName.text + ": " + fType.text + "'.");
                    }
                }
            }
        }
        (isLink ? links : entities).put(nameTok.text, def);
        addSymbol(nameTok, isLink ? "LINK_DEF" : "ENTITY_DEF", (isLink ? "link_def<" : "entity_def<") + nameTok.text + ">",
            true, null, "fields=" + def.fields.keySet());
    }

    private void checkLet() {
        advance(); // 'let'
        Token nameTok = advance();
        if (scope.table.containsKey(nameTok.text)) {
            addError(nameTok, "Variable '" + nameTok.text + "' is already declared in scope '" + scope.name + "'.");
        }

        String declaredType = null;
        boolean isLinkDecl = false;
        Token linkTypeTok = null, fromTok = null, toTok = null;

        if (match(TenorLexer.TokenType.COLON_DLM)) {
            Token typeTok = advance();
            declaredType = typeTok.text;
            if (check(TenorLexer.TokenType.LINK_RW)) {
                isLinkDecl = true; linkTypeTok = typeTok;
                advance(); advance(); fromTok = advance(); advance(); toTok = advance();
            }
        }

        advance(); // '='
        Token exprTok = peek();
        String exprType = checkExpression();
        String source = checkSourceTag();

        if (isLinkDecl) {
            if (!links.containsKey(linkTypeTok.text)) addError(linkTypeTok, "'" + linkTypeTok.text + "' is not a declared link type.");
            checkEndpoint(fromTok, "from");
            checkEndpoint(toTok, "to");
            String expected = "link<" + linkTypeTok.text + ">";
            if (!typesMatch(exprType, expected)) addError(exprTok, "Link '" + nameTok.text + "' expects '" + expected + "', got '" + exprType + "'.");
            addSymbol(nameTok, "LINK_INSTANCE", expected, true, source, fromTok.text + " -> " + toTok.text);
            graphLinks.add(nameTok.text + ": " + linkTypeTok.text + " (" + fromTok.text + " -> " + toTok.text + ")");
            if (source != null) sources.put(nameTok.text, source);
            return;
        }

        String finalType = exprType;
        boolean fixed = declaredType != null;
        if (fixed) {
            String expected = entities.containsKey(declaredType) ? "entity<" + declaredType + ">"
                : (links.containsKey(declaredType) ? "link<" + declaredType + ">" : declaredType);
            if (!typesMatch(exprType, expected)) {
                addError(exprTok, "Type mismatch for '" + nameTok.text + "': expected '" + expected + "', got '" + exprType + "'.");
                finalType = expected;
            } else {
                finalType = (expected.equals("money") && isMoney(exprType)) ? exprType : expected;
            }
        }
        String kind = finalType.startsWith("entity<") ? "ENTITY_INSTANCE" : (finalType.startsWith("link<") ? "LINK_INSTANCE" : "VARIABLE");
        addSymbol(nameTok, kind, finalType, fixed || !kind.equals("VARIABLE"), source, source != null ? "@source(\"" + source + "\")" : "");
        if (source != null) sources.put(nameTok.text, source);
    }

    private void checkEndpoint(Token tok, String role) {
        Symbol sym = scope.find(tok.text);
        if (sym == null) addError(tok, "Undeclared entity '" + tok.text + "' in '" + role + "' clause.");
        else if (!sym.type.startsWith("entity<")) addError(tok, "'" + tok.text + "' in '" + role + "' clause must be an entity instance, found '" + sym.type + "'.");
    }

    private void checkTypedDecl() {
        Token nameTok = advance();
        advance(); // ':'
        Token typeTok = advance();
        if (scope.table.containsKey(nameTok.text)) {
            addError(nameTok, "Variable '" + nameTok.text + "' is already declared in scope '" + scope.name + "'.");
        }
        String finalType = typeTok.text, source = null;
        if (match(TenorLexer.TokenType.ASSIGN_OP)) {
            Token valTok = peek();
            String valType = checkExpression();
            if (!typesMatch(valType, typeTok.text)) addError(valTok, "Type mismatch for '" + nameTok.text + "': expected '" + typeTok.text + "', got '" + valType + "'.");
            else if (typeTok.text.equals("money") && isMoney(valType)) finalType = valType;
            source = checkSourceTag();
        }
        addSymbol(nameTok, "VARIABLE", finalType, true, source, source != null ? "@source(\"" + source + "\")" : "");
        if (source != null) sources.put(nameTok.text, source);
    }

    private void checkAssignment() {
        Token target = advance(), op = advance();
        String rhsType, source = null;

        if (op.type == TenorLexer.TokenType.ASSIGN_OP && isDataType(peek().type)) {
            rhsType = advance().text;
            advance(); skipInput(); advance();
        } else if (op.type == TenorLexer.TokenType.ASSIGN_OP && check(TenorLexer.TokenType.INPUT_RW)) {
            skipInput(); rhsType = "string";
        } else {
            rhsType = checkExpression();
            source = checkSourceTag();
        }

        Symbol existing = scope.find(target.text);
        if (op.type == TenorLexer.TokenType.ASSIGN_OP) {
            if (existing == null) {
                String kind = rhsType.startsWith("entity<") ? "ENTITY_INSTANCE" : (rhsType.startsWith("link<") ? "LINK_INSTANCE" : "VARIABLE");
                addSymbol(target, kind, rhsType, false, source, source != null ? "@source(\"" + source + "\")" : "");
            } else if (existing.fixedType && !typesMatch(rhsType, existing.type)) {
                addError(target, "Cannot assign '" + rhsType + "' to '" + target.text + "' of type '" + existing.type + "'.");
            } else {
                if (!existing.fixedType && !isAny(rhsType)) existing.type = rhsType;
                if (source != null) { existing.source = source; existing.details = "@source(\"" + source + "\")"; }
            }
            if (source != null) sources.put(target.text, source);
            return;
        }

        if (existing == null) { addError(target, "Cannot apply '" + op.text + "' to undeclared variable '" + target.text + "'."); return; }
        String res = checkBinaryOp(existing.type, op, rhsType);
        if (existing.fixedType && !isAny(res) && !typesMatch(res, existing.type)) {
            addError(op, "Result type '" + res + "' of '" + op.text + "' does not match '" + existing.type + "'.");
        }
    }

    private void skipInput() {
        advance(); advance();
        if (check(TenorLexer.TokenType.F_KW) || check(TenorLexer.TokenType.QUOTATION_DLM)) readString();
        advance();
    }

    private void checkPolicy() {
        advance(); Token pTok = advance(); advance();
        String text = readString();
        if (text.trim().isEmpty()) addError(pTok, "@policy directive cannot be empty.");
        else policies.add(text);
    }

    private String checkSourceTag() {
        if (check(TenorLexer.TokenType.BIND_OP) && peekNext().type == TenorLexer.TokenType.SOURCE_RW) {
            advance(); Token srcTok = advance(); advance();
            String text = readString();
            advance();
            if (text.trim().isEmpty()) { addError(srcTok, "@source label cannot be empty."); return null; }
            return text;
        }
        return null;
    }

    private void checkFunction() {
        Token defTok = advance(), nameTok = advance();
        if (scope.table.containsKey(nameTok.text)) addError(nameTok, "Function '" + nameTok.text + "' is already declared.");

        advance(); // '('
        List<Token> pToks = new ArrayList<>();
        List<String> pTypes = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        if (!check(TenorLexer.TokenType.RPARENTHESIS_DLM)) {
            do {
                Token p = advance();
                String pt = match(TenorLexer.TokenType.COLON_DLM) ? advance().text : "any";
                if (!seen.add(p.text)) addError(p, "Duplicate parameter '" + p.text + "' in function '" + nameTok.text + "'.");
                pToks.add(p); pTypes.add(pt);
            } while (match(TenorLexer.TokenType.COMMA_DLM));
        }
        advance(); // ')'

        String retType = match(TenorLexer.TokenType.ARROW_OP) ? advance().text : null;
        Token colon = advance();

        FuncDef fn = new FuncDef(nameTok.text, retType);
        fn.paramTypes.addAll(pTypes);
        functions.put(nameTok.text, fn);
        addSymbol(nameTok, "FUNCTION", "function", true, null, "(" + pToks.size() + " params)" + (retType != null ? " -> " + retType : ""));

        Scope outer = scope; FuncDef outerFn = currentFunc; boolean outerRet = sawReturn;
        scope = new Scope("func:" + nameTok.text, outer); currentFunc = fn; sawReturn = false;
        for (int i = 0; i < pToks.size(); i++) addSymbol(pToks.get(i), "PARAMETER", pTypes.get(i), !pTypes.get(i).equals("any"), null, "");
        checkBlock(defTok.column, colon.line);
        if (retType != null && !sawReturn) addWarning(defTok, "Function '" + nameTok.text + "' has return type '" + retType + "' but no return statement.");
        scope = outer; currentFunc = outerFn; sawReturn = outerRet;
    }

    private void checkReturn() {
        Token retTok = advance();
        if (currentFunc == null) {
            addError(retTok, "'return' can only be used inside a function.");
            if (!isAtEnd() && peek().line == retTok.line) checkExpression();
            return;
        }
        sawReturn = true;
        if (!isAtEnd() && peek().line == retTok.line) {
            Token vTok = peek();
            String vType = checkExpression();
            if (currentFunc.returnType != null && !typesMatch(vType, currentFunc.returnType)) {
                addError(vTok, "Return type mismatch in '" + currentFunc.name + "': expected '" + currentFunc.returnType + "', got '" + vType + "'.");
            }
        } else if (currentFunc.returnType != null && !currentFunc.returnType.equals("none")) {
            addError(retTok, "Function '" + currentFunc.name + "' must return a value of type '" + currentFunc.returnType + "'.");
        }
    }

    private void checkIf() {
        Token ifTok = advance();
        checkExpression();
        checkBlockInScope("if@" + ifTok.line, ifTok.column, advance().line);
        while (!isAtEnd() && check(TenorLexer.TokenType.ELIF_RW) && peek().column == ifTok.column) {
            Token t = advance(); checkExpression(); checkBlockInScope("elif@" + t.line, t.column, advance().line);
        }
        checkOptionalElse(ifTok.column);
    }

    private void checkMatch() {
        advance();
        String targetType = checkExpression();
        advance(); // ':'
        int caseCol = peek().column;
        while (!isAtEnd() && peek().column == caseCol && check(TenorLexer.TokenType.CASE_KW)) {
            Token cTok = advance();
            if (check(TenorLexer.TokenType.IDENTIFIER) && peek().text.equals("_")) {
                advance();
            } else {
                Token pTok = peek();
                String pType = checkExpression();
                if (!isAny(targetType) && !isAny(pType) && !typesMatch(pType, targetType) && !typesMatch(targetType, pType)) {
                    addError(pTok, "Case pattern type '" + pType + "' does not match target type '" + targetType + "'.");
                }
            }
            checkBlockInScope("case@" + cTok.line, cTok.column, advance().line);
        }
    }

    private void checkFor() {
        Token forTok = advance(), loopVar = advance();
        advance(); // 'in'
        Token iterTok = peek();
        String iterType = checkExpression();
        Token colon = advance();
        if (!isAny(iterType) && !iterType.equals("list") && !iterType.equals("dict") && !iterType.equals("string")) {
            addError(iterTok, "Cannot loop over non-iterable type '" + iterType + "'.");
        }
        Scope outer = scope;
        scope = new Scope("for@" + forTok.line, outer);
        addSymbol(loopVar, "LOOP_VAR", iterTok.text.equals("range") ? "int" : (iterType.equals("string") ? "string" : "any"), false, null, "");
        loopDepth++; checkBlock(forTok.column, colon.line); loopDepth--;
        scope = outer;
        checkOptionalElse(forTok.column);
    }

    private void checkWhile() {
        Token wTok = advance();
        checkExpression();
        loopDepth++; checkBlockInScope("while@" + wTok.line, wTok.column, advance().line); loopDepth--;
        checkOptionalElse(wTok.column);
    }

    private void checkOptionalElse(int parentCol) {
        if (!isAtEnd() && check(TenorLexer.TokenType.ELSE_RW) && peek().column == parentCol) {
            Token eTok = advance();
            checkBlockInScope("else@" + eTok.line, eTok.column, advance().line);
        }
    }

    private void checkPrint() {
        advance(); advance();
        if (!check(TenorLexer.TokenType.RPARENTHESIS_DLM)) {
            do { checkExpression(); } while (match(TenorLexer.TokenType.COMMA_DLM));
        }
        advance();
    }

    private void checkImport() {
        if (match(TenorLexer.TokenType.IMPORT_RW)) {
            Token mod = advance();
            StringBuilder path = new StringBuilder(mod.text);
            while (match(TenorLexer.TokenType.DOT_DLM)) path.append(".").append(advance().text);
            Token bound = match(TenorLexer.TokenType.AS_RW) ? advance() : mod;
            addSymbol(bound, "IMPORT", "module", true, null, "module=" + path);
        } else {
            advance();
            StringBuilder path = new StringBuilder(advance().text);
            while (match(TenorLexer.TokenType.DOT_DLM)) path.append(".").append(advance().text);
            advance(); // 'import'
            do { addSymbol(advance(), "IMPORT", "any", false, null, "from " + path); } while (match(TenorLexer.TokenType.COMMA_DLM));
        }
    }

    private void checkTry() {
        Token tryTok = advance();
        checkBlockInScope("try@" + tryTok.line, tryTok.column, advance().line);
        while (!isAtEnd() && check(TenorLexer.TokenType.EXCEPT_RW) && peek().column == tryTok.column) {
            Token exTok = advance(); advance();
            checkBlockInScope("except@" + exTok.line, exTok.column, advance().line);
        }
        if (!isAtEnd() && check(TenorLexer.TokenType.FINALLY_RW) && peek().column == tryTok.column) {
            Token finTok = advance();
            checkBlockInScope("finally@" + finTok.line, finTok.column, advance().line);
        }
    }

    private void checkTrace() {
        Token traceTok = advance(); advance();
        Token argTok = peek();
        boolean singleId = check(TenorLexer.TokenType.IDENTIFIER) && peekNext().type == TenorLexer.TokenType.RPARENTHESIS_DLM;
        checkExpression(); advance();
        if (singleId) {
            Symbol sym = scope.find(argTok.text);
            if (sym != null && sym.source == null && !sources.containsKey(argTok.text)) {
                addWarning(traceTok, "Variable '" + argTok.text + "' has no @source(...) metadata attached.");
            }
        }
    }

    private void checkBlockInScope(String name, int parentCol, int headerLine) {
        Scope outer = scope; scope = new Scope(name, outer);
        checkBlock(parentCol, headerLine);
        scope = outer;
    }

    private void checkBlock(int parentCol, int headerLine) {
        if (isAtEnd() || peek().line <= headerLine || peek().column <= parentCol) return;
        int col = peek().column;
        while (!isAtEnd() && peek().column >= col) checkStatement();
    }

    // [Expression Checks]: Precedence climbing matching TENOR operator precedence table
    private String checkExpression() { return checkExpression(1); }

    private String checkExpression(int minPrec) {
        // 'not' sits between 'and' (2) and relational comparisons (4)
        String left;
        if (minPrec <= 3 && match(TenorLexer.TokenType.NOT_OP)) {
            checkExpression(3);
            left = "bool";
        } else {
            left = checkUnary();
        }
        while (!isAtEnd()) {
            int prec = opPrecedence(peek().type);
            if (prec < minPrec) break;
            Token op = advance();
            String right = checkExpression(op.type == TenorLexer.TokenType.POWER_OP ? prec : prec + 1);
            left = (op.type == TenorLexer.TokenType.OR_OP || op.type == TenorLexer.TokenType.AND_OP)
                ? "bool" : checkBinaryOp(left, op, right);
        }
        return left;
    }

    private int opPrecedence(TenorLexer.TokenType t) {
        switch (t) {
            case OR_OP: return 1;
            case AND_OP: return 2;
            case EQUALS_OP: case NOT_EQUALS_OP: case LESS_THAN_OP: case GREATER_THAN_OP:
            case LESSTHAN_OR_EQUAL_OP: case GREATERTHAN_OR_EQUAL_OP: return 4;
            case DSHIFTLEFT_OP: case DSHIFTRIGHT_OP: return 5;
            case PLUS_OP: case MINUS_OP: case STEPUP_OP: case STEPDOWN_OP: return 6;
            case MULTIPLY_OP: case DIVIDE_OP: case FLRDIV_OP: case MODULO_OP: case BPS_OP: return 7;
            case POWER_OP: return 8;
            default: return 0;
        }
    }

    private String checkUnary() {
        if (match(TenorLexer.TokenType.PLUS_OP, TenorLexer.TokenType.MINUS_OP)) {
            Token op = tokens.get(current - 1);
            String val = checkUnary();
            if (!isAny(val) && !isNumeric(val) && !isMoney(val)) {
                addError(op, "Unary '" + op.text + "' requires numeric or money operand, found '" + val + "'.");
                return "unknown";
            }
            return val;
        }
        return checkPrimary();
    }

    private boolean isDateLiteral() {
        if (current + 4 >= tokens.size()) return false;
        Token t0 = tokens.get(current), t1 = tokens.get(current + 1), t2 = tokens.get(current + 2),
              t3 = tokens.get(current + 3), t4 = tokens.get(current + 4);
        return t0.type == TenorLexer.TokenType.INT_LITERAL && t1.type == TenorLexer.TokenType.MINUS_OP
            && t2.type == TenorLexer.TokenType.INT_LITERAL && t3.type == TenorLexer.TokenType.MINUS_OP
            && t4.type == TenorLexer.TokenType.INT_LITERAL && t0.line == t4.line
            && t0.text.length() == 2 && t2.text.length() == 2 && t4.text.length() == 4
            && !t0.text.contains("_") && !t2.text.contains("_") && !t4.text.contains("_")
            && t1.column == t0.column + 2 && t2.column == t1.column + 1
            && t3.column == t2.column + 2 && t4.column == t3.column + 1;
    }

    private String checkPrimary() {
        if (isDateLiteral()) {
            Token mm = advance(); advance(); Token dd = advance(); advance(); Token yyyy = advance();
            validateDate(mm, mm.text, dd.text, yyyy.text);
            return "date";
        }
        if (match(TenorLexer.TokenType.INT_LITERAL, TenorLexer.TokenType.FLOAT_LITERAL,
            TenorLexer.TokenType.DURATION_LITERAL, TenorLexer.TokenType.DATE_LITERAL)) {
            Token num = tokens.get(current - 1);
            if (num.type == TenorLexer.TokenType.DATE_LITERAL) return "date";
            if (num.type == TenorLexer.TokenType.DURATION_LITERAL) return "duration";
            if (!isAtEnd() && peek().line == num.line) {
                if (check(TenorLexer.TokenType.CURRENCY_LITERAL)) return "money<" + advance().text + ">";
                if (check(TenorLexer.TokenType.IDENTIFIER) && peek().column == num.column + num.text.length()) {
                    Token u = advance();
                    if (!(u.text.equals("y") || u.text.equals("m") || u.text.equals("d"))) {
                        addError(u, "Invalid duration unit '" + u.text + "'. Use 'y', 'm', or 'd'.");
                    }
                    return "duration";
                }
            }
            return num.type == TenorLexer.TokenType.FLOAT_LITERAL ? "float" : "int";
        }
        if (match(TenorLexer.TokenType.BOOL_LITERAL)) return "bool";
        if (match(TenorLexer.TokenType.NONE_KW)) return "none";
        if (match(TenorLexer.TokenType.CURRENCY_LITERAL)) return "string";
        if (check(TenorLexer.TokenType.F_KW) || check(TenorLexer.TokenType.QUOTATION_DLM)) {
            boolean isF = check(TenorLexer.TokenType.F_KW); Token sTok = peek();
            String text = readString();
            if (isF) checkFStringVars(sTok, text);
            return "string";
        }
        if (match(TenorLexer.TokenType.LPARENTHESIS_DLM)) { String t = checkExpression(); advance(); return t; }
        if (match(TenorLexer.TokenType.LBRACKET_DLM)) {
            if (!check(TenorLexer.TokenType.RBRACKET_DLM)) { do { checkExpression(); } while (match(TenorLexer.TokenType.COMMA_DLM)); }
            advance(); return "list";
        }
        if (match(TenorLexer.TokenType.LBRACE_DLM)) {
            if (!check(TenorLexer.TokenType.RBRACE_DLM)) {
                do {
                    if (check(TenorLexer.TokenType.RBRACE_DLM)) break;
                    checkExpression(); advance(); checkExpression();
                } while (match(TenorLexer.TokenType.COMMA_DLM));
            }
            advance(); return "dict";
        }
        if (match(TenorLexer.TokenType.IDENTIFIER)) return checkIdentifierChain(tokens.get(current - 1));
        return "unknown";
    }

    private String checkIdentifierChain(Token id) {
        String type;
        if (check(TenorLexer.TokenType.LPARENTHESIS_DLM)) {
            type = checkDirectCall(id);
        } else {
            Symbol sym = scope.find(id.text);
            if (sym != null) type = sym.type;
            else if (BUILTINS.contains(id.text)) type = "function";
            else { addError(id, "Undeclared identifier '" + id.text + "' in scope '" + scope.name + "'."); type = "unknown"; }
        }

        while (!isAtEnd()) {
            if (match(TenorLexer.TokenType.DOT_DLM)) {
                Token mem = advance();
                type = check(TenorLexer.TokenType.LPARENTHESIS_DLM) ? checkMethodCall(type, mem) : checkMemberField(type, mem);
            } else if (check(TenorLexer.TokenType.LPARENTHESIS_DLM)) {
                advance();
                if (!check(TenorLexer.TokenType.RPARENTHESIS_DLM)) { do { checkExpression(); } while (match(TenorLexer.TokenType.COMMA_DLM)); }
                advance(); type = "any";
            } else if (match(TenorLexer.TokenType.LBRACKET_DLM)) {
                Token idxTok = peek(); String idxType = checkExpression(); advance();
                if (!isAny(type) && !type.equals("list") && !type.equals("dict") && !type.equals("string")) {
                    addError(idxTok, "Cannot index into type '" + type + "'."); type = "unknown";
                } else {
                    if ((type.equals("list") || type.equals("string")) && !isAny(idxType) && !idxType.equals("int")) {
                        addError(idxTok, "Index for '" + type + "' must be 'int', got '" + idxType + "'.");
                    }
                    type = type.equals("string") ? "string" : "any";
                }
            } else break;
        }
        return type;
    }

    private String checkDirectCall(Token callee) {
        String name = callee.text;
        if (entities.containsKey(name)) return checkStructCall(entities.get(name), callee);
        if (links.containsKey(name)) return checkStructCall(links.get(name), callee);

        advance();
        List<String> argTypes = new ArrayList<>();
        if (!check(TenorLexer.TokenType.RPARENTHESIS_DLM)) {
            do {
                if (check(TenorLexer.TokenType.IDENTIFIER) && peekNext().type == TenorLexer.TokenType.ASSIGN_OP) { advance(); advance(); }
                argTypes.add(checkExpression());
            } while (match(TenorLexer.TokenType.COMMA_DLM));
        }
        advance();

        if (functions.containsKey(name)) {
            FuncDef fn = functions.get(name);
            if (argTypes.size() != fn.paramTypes.size()) {
                addError(callee, "Function '" + name + "' expects " + fn.paramTypes.size() + " argument(s), got " + argTypes.size() + ".");
            } else {
                for (int i = 0; i < argTypes.size(); i++) {
                    if (!typesMatch(argTypes.get(i), fn.paramTypes.get(i))) {
                        addError(callee, "Argument " + (i + 1) + " of '" + name + "' expects '" + fn.paramTypes.get(i) + "', got '" + argTypes.get(i) + "'.");
                    }
                }
            }
            return fn.returnType != null ? fn.returnType : "any";
        }
        if (name.equals("range")) {
            if (argTypes.isEmpty() || argTypes.size() > 3) addError(callee, "'range()' expects 1 to 3 integer arguments.");
            for (String t : argTypes) if (!isAny(t) && !t.equals("int")) addError(callee, "'range()' arguments must be 'int', got '" + t + "'.");
            return "list";
        }
        if (BUILTINS.contains(name)) {
            return (name.equals("int") || name.equals("float") || name.equals("bool") || name.equals("string") || name.equals("list") || name.equals("dict"))
                ? name : (name.equals("len") ? "int" : "any");
        }
        if (scope.find(name) == null) { addError(callee, "Call to undeclared function, entity, or link '" + name + "'."); return "unknown"; }
        return "any";
    }

    private String checkStructCall(StructDef def, Token callee) {
        advance();
        Set<String> provided = new HashSet<>();
        List<String> names = new ArrayList<>(def.fields.keySet());
        int pos = 0;
        if (!check(TenorLexer.TokenType.RPARENTHESIS_DLM)) {
            do {
                if (check(TenorLexer.TokenType.IDENTIFIER) && peekNext().type == TenorLexer.TokenType.ASSIGN_OP) {
                    Token f = advance(); advance(); String vt = checkExpression();
                    if (!def.fields.containsKey(f.text)) addError(f, "Unknown attribute '" + f.text + "' for '" + def.name + "'.");
                    else if (!provided.add(f.text)) addError(f, "Duplicate attribute '" + f.text + "' in '" + def.name + "()'.");
                    else if (!typesMatch(vt, def.fields.get(f.text))) addError(f, "Attribute '" + f.text + "' expects '" + def.fields.get(f.text) + "', got '" + vt + "'.");
                } else {
                    Token vtTok = peek(); String vt = checkExpression();
                    if (pos >= names.size()) addError(vtTok, "Too many arguments for '" + def.name + "()'.");
                    else {
                        String fn = names.get(pos++); provided.add(fn);
                        if (!typesMatch(vt, def.fields.get(fn))) addError(vtTok, "Attribute '" + fn + "' expects '" + def.fields.get(fn) + "', got '" + vt + "'.");
                    }
                }
            } while (match(TenorLexer.TokenType.COMMA_DLM));
        }
        advance();
        for (String fn : def.fields.keySet()) {
            if (!def.hasDefault.contains(fn) && !provided.contains(fn)) {
                addError(callee, "Missing required attribute '" + fn + ": " + def.fields.get(fn) + "' in '" + def.name + "()'.");
            }
        }
        return (def.isLink ? "link<" : "entity<") + def.name + ">";
    }

    private String checkMethodCall(String objType, Token mem) {
        advance(); int count = 0;
        if (!check(TenorLexer.TokenType.RPARENTHESIS_DLM)) { do { checkExpression(); count++; } while (match(TenorLexer.TokenType.COMMA_DLM)); }
        advance();
        if (mem.text.equals("validate")) {
            if (count > 0) addError(mem, "'.validate()' takes 0 arguments.");
            if (!isAny(objType) && !objType.startsWith("entity<") && !objType.startsWith("link<")) {
                addError(mem, "'.validate()' can only be called on an entity or link instance, found '" + objType + "'.");
            }
            return "bool";
        }
        return objType.equals("string") ? "string" : "any";
    }

    private String checkMemberField(String objType, Token mem) {
        if (mem.text.equals("outgoing_links") || mem.text.equals("incoming_links")) {
            if (!isAny(objType) && !objType.startsWith("entity<")) {
                addError(mem, "'." + mem.text + "' is only valid on an entity instance, found '" + objType + "'.");
                return "unknown";
            }
            return "list";
        }
        if (objType.startsWith("entity<") || objType.startsWith("link<")) {
            String tName = objType.substring(objType.indexOf('<') + 1, objType.length() - 1);
            StructDef def = objType.startsWith("link<") ? links.get(tName) : entities.get(tName);
            if (def != null) {
                if (!def.fields.containsKey(mem.text)) { addError(mem, "'" + tName + "' has no attribute '" + mem.text + "'."); return "unknown"; }
                return def.fields.get(mem.text);
            }
        }
        return "any";
    }

    // [Operator & Type Rules]: Currency safety, rate step, BPS, date shift, and standard ops
    private String checkBinaryOp(String left, Token op, String right) {
        if (isAny(left) || isAny(right)) {
            if (isCompareOp(op.type)) return "bool";
            if (op.type == TenorLexer.TokenType.DSHIFTLEFT_OP || op.type == TenorLexer.TokenType.DSHIFTRIGHT_OP
                || op.type == TenorLexer.TokenType.DSHIFTLEFT_ASSIGN_OP || op.type == TenorLexer.TokenType.DSHIFTRIGHT_ASSIGN_OP) return "date";
            return isAny(left) ? right : left;
        }
        switch (op.type) {
            case STEPUP_OP: case STEPUP_ASSIGN_OP: case STEPDOWN_OP: case STEPDOWN_ASSIGN_OP:
                if ((isMoney(left) || isNumeric(left)) && isNumeric(right)) return isMoney(left) ? left : "float";
                addError(op, "Operator '" + op.text + "' requires money/numeric on left and numeric rate on right, found '" + left + "' and '" + right + "'.");
                return "unknown";
            case BPS_OP: case BPS_ASSIGN_OP:
                if ((isNumeric(left) || isMoney(left)) && right.equals("int")) return isMoney(left) ? left : "float";
                addError(op, "Basis point operator '" + op.text + "' requires rate/money on left and 'int' basis points on right, found '" + left + "' and '" + right + "'.");
                return "unknown";
            case DSHIFTLEFT_OP: case DSHIFTLEFT_ASSIGN_OP: case DSHIFTRIGHT_OP: case DSHIFTRIGHT_ASSIGN_OP:
                if (left.equals("date") && (right.equals("int") || right.equals("duration"))) return "date";
                addError(op, "Temporal shift '" + op.text + "' requires 'date' on left and 'int' (or 'duration') on right, found '" + left + "' and '" + right + "'.");
                return "unknown";
            case PLUS_OP: case ADD_ASSIGN_OP:
                if (isNumeric(left) && isNumeric(right)) return numResult(left, right);
                if (left.equals(right) && (left.equals("string") || left.equals("list"))) return left;
                if (isMoney(left) && isMoney(right)) return checkSameCurrency(left, right, op);
                addError(op, "Incompatible types for '" + op.text + "': '" + left + "' and '" + right + "'."); return "unknown";
            case MINUS_OP: case SUB_ASSIGN_OP:
                if (isNumeric(left) && isNumeric(right)) return numResult(left, right);
                if (isMoney(left) && isMoney(right)) return checkSameCurrency(left, right, op);
                addError(op, "Incompatible types for '" + op.text + "': '" + left + "' and '" + right + "'."); return "unknown";
            case MULTIPLY_OP: case MUL_ASSIGN_OP:
                if (isNumeric(left) && isNumeric(right)) return numResult(left, right);
                if (isMoney(left) && isNumeric(right)) return left;
                if (isNumeric(left) && isMoney(right)) return right;
                addError(op, "Incompatible types for '" + op.text + "': '" + left + "' and '" + right + "'."); return "unknown";
            case DIVIDE_OP: case DIV_ASSIGN_OP:
                if (isNumeric(left) && isNumeric(right)) return "float";
                if (isMoney(left) && isNumeric(right)) return left;
                if (isMoney(left) && isMoney(right)) { checkSameCurrency(left, right, op); return "float"; }
                addError(op, "Incompatible types for '" + op.text + "': '" + left + "' and '" + right + "'."); return "unknown";
            case FLRDIV_OP: case FLRDIV_ASSIGN_OP: case MODULO_OP: case MOD_ASSIGN_OP: case POWER_OP: case EXP_ASSIGN_OP:
                if (isNumeric(left) && isNumeric(right)) return numResult(left, right);
                addError(op, "Operator '" + op.text + "' requires numeric operands, found '" + left + "' and '" + right + "'."); return "unknown";
            case LESS_THAN_OP: case GREATER_THAN_OP: case LESSTHAN_OR_EQUAL_OP: case GREATERTHAN_OR_EQUAL_OP:
                if (isNumeric(left) && isNumeric(right)) return "bool";
                if (isMoney(left) && isMoney(right)) { checkSameCurrency(left, right, op); return "bool"; }
                if (left.equals(right) && (left.equals("date") || left.equals("duration") || left.equals("string"))) return "bool";
                addError(op, "Cannot compare '" + left + "' and '" + right + "' with '" + op.text + "'."); return "bool";
            case EQUALS_OP: case NOT_EQUALS_OP:
                if (isMoney(left) && isMoney(right)) checkSameCurrency(left, right, op);
                return "bool";
            case UNION_ASSIGN_OP:
                if (left.equals(right) && (left.equals("dict") || left.equals("list") || left.equals("int"))) return left;
                addError(op, "Operator '|=' requires matching dict, list, or int operands, found '" + left + "' and '" + right + "'."); return "unknown";
            default: return left;
        }
    }

    private String checkSameCurrency(String left, String right, Token op) {
        String c1 = currencyOf(left), c2 = currencyOf(right);
        if (c1 != null && c2 != null && !c1.equals(c2)) {
            addError(op, "Cross-currency operation '" + op.text + "' is not allowed between '" + left + "' and '" + right + "'.");
            return "unknown";
        }
        return c1 != null ? left : right;
    }

    private void validateDate(Token tok, String mm, String dd, String yyyy) {
        int m = Integer.parseInt(mm), d = Integer.parseInt(dd), y = Integer.parseInt(yyyy);
        if (m < 1 || m > 12) { addError(tok, "Invalid month '" + mm + "' in date '" + mm + "-" + dd + "-" + yyyy + "'."); return; }
        int maxDay = (m == 2) ? (((y % 4 == 0 && y % 100 != 0) || y % 400 == 0) ? 29 : 28)
            : ((m == 4 || m == 6 || m == 9 || m == 11) ? 30 : 31);
        if (d < 1 || d > maxDay) addError(tok, "Invalid day '" + dd + "' in date '" + mm + "-" + dd + "-" + yyyy + "'.");
    }

    private void checkFStringVars(Token tok, String text) {
        Matcher m = FSTRING_VAR.matcher(text);
        while (m.find()) if (scope.find(m.group(1)) == null) addError(tok, "Undeclared variable '{" + m.group(1) + "}' inside f-string.");
    }

    // [Helpers]: Type matching, string reading, and token navigation
    private boolean typesMatch(String actual, String expected) {
        if (isAny(actual) || isAny(expected) || actual.equals(expected)) return true;
        if (actual.equals("int") && expected.equals("float")) return true;
        if (isMoney(actual) && isMoney(expected)) {
            String c1 = currencyOf(actual), c2 = currencyOf(expected);
            return c1 == null || c2 == null || c1.equals(c2);
        }
        return false;
    }

    private String numResult(String a, String b) { return (a.equals("float") || b.equals("float")) ? "float" : "int"; }
    private boolean isAny(String t) { return t == null || t.equals("any") || t.equals("unknown"); }
    private boolean isNumeric(String t) { return "int".equals(t) || "float".equals(t); }
    private boolean isMoney(String t) { return t != null && (t.equals("money") || t.startsWith("money<")); }
    private String currencyOf(String t) { return (t != null && t.startsWith("money<") && t.endsWith(">")) ? t.substring(6, t.length() - 1) : null; }

    private String readString() {
        match(TenorLexer.TokenType.F_KW); advance();
        String text = match(TenorLexer.TokenType.STRING_LITERAL) ? tokens.get(current - 1).text : "";
        advance();
        return text;
    }

    private void addSymbol(Token tok, String kind, String type, boolean fixedType, String source, String details) {
        Symbol s = new Symbol(tok.text, kind, type, scope.name, tok.line, tok.column, fixedType, source, details);
        scope.table.put(s.name, s); allSymbols.add(s);
    }

    private void addError(Token tok, String msg) { errors.add("Semantic Error at Line " + tok.line + ", Col " + tok.column + ": " + msg); }
    private void addWarning(Token tok, String msg) { warnings.add("Semantic Warning at Line " + tok.line + ", Col " + tok.column + ": " + msg); }

    private boolean isDataType(TenorLexer.TokenType t) {
        return t == TenorLexer.TokenType.INT_DT || t == TenorLexer.TokenType.FLOAT_DT || t == TenorLexer.TokenType.BOOL_DT
            || t == TenorLexer.TokenType.STRING_DT || t == TenorLexer.TokenType.LIST_DT || t == TenorLexer.TokenType.DICT_DT
            || t == TenorLexer.TokenType.MONEY_DT || t == TenorLexer.TokenType.DURATION_DT || t == TenorLexer.TokenType.DATE_DT;
    }

    private boolean isAssignOp(TenorLexer.TokenType t) {
        return t == TenorLexer.TokenType.ASSIGN_OP || t == TenorLexer.TokenType.ADD_ASSIGN_OP || t == TenorLexer.TokenType.SUB_ASSIGN_OP
            || t == TenorLexer.TokenType.MUL_ASSIGN_OP || t == TenorLexer.TokenType.DIV_ASSIGN_OP || t == TenorLexer.TokenType.FLRDIV_ASSIGN_OP
            || t == TenorLexer.TokenType.MOD_ASSIGN_OP || t == TenorLexer.TokenType.EXP_ASSIGN_OP || t == TenorLexer.TokenType.UNION_ASSIGN_OP
            || t == TenorLexer.TokenType.STEPUP_ASSIGN_OP || t == TenorLexer.TokenType.STEPDOWN_ASSIGN_OP || t == TenorLexer.TokenType.BPS_ASSIGN_OP
            || t == TenorLexer.TokenType.DSHIFTLEFT_ASSIGN_OP || t == TenorLexer.TokenType.DSHIFTRIGHT_ASSIGN_OP;
    }

    private boolean isCompareOp(TenorLexer.TokenType t) {
        return t == TenorLexer.TokenType.EQUALS_OP || t == TenorLexer.TokenType.NOT_EQUALS_OP || t == TenorLexer.TokenType.LESS_THAN_OP
            || t == TenorLexer.TokenType.GREATER_THAN_OP || t == TenorLexer.TokenType.LESSTHAN_OR_EQUAL_OP || t == TenorLexer.TokenType.GREATERTHAN_OR_EQUAL_OP;
    }

    private boolean isAtEnd() { return current >= tokens.size(); }
    private Token peek() {
        if (!isAtEnd()) return tokens.get(current);
        Token last = tokens.isEmpty() ? new Token(TenorLexer.TokenType.INVALID_TOKEN, "EOF", 1, 1) : tokens.get(tokens.size() - 1);
        return new Token(TenorLexer.TokenType.INVALID_TOKEN, "EOF", last.line, last.column);
    }
    private Token peekNext() { return current + 1 >= tokens.size() ? new Token(TenorLexer.TokenType.INVALID_TOKEN, "EOF", peek().line, peek().column) : tokens.get(current + 1); }
    private Token advance() { if (!isAtEnd()) current++; return tokens.get(current - 1); }
    private boolean check(TenorLexer.TokenType type) { return !isAtEnd() && peek().type == type; }
    private boolean match(TenorLexer.TokenType... types) {
        for (TenorLexer.TokenType t : types) if (check(t)) { advance(); return true; }
        return false;
    }
}
