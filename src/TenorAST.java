import java.util.Collections;
import java.util.List;

// [AST]: Program and syntax tree node classes built by TenorParser
public class TenorAST {

    public static class Program {
        public final List<Stmt> statements;

        public Program(List<Stmt> statements) {
            this.statements = Collections.unmodifiableList(statements);
        }
    }

    // [AST Statements]: Statement nodes with line and column positions
    public abstract static class Stmt {
        public final int line;
        public final int column;

        protected Stmt(int line, int column) {
            this.line = line;
            this.column = column;
        }
    }

    public static class LetStmt extends Stmt {
        public final Token name;
        public final Token typeToken;       // optional data type or link type
        public final boolean isLink;        // true when using 'link from ... to ...'
        public final Token fromEntity;      // source entity for link declarations
        public final Token toEntity;        // target entity for link declarations
        public final Expr value;
        public final String sourceName;     // optional @source("...") label
        public final Token sourceToken;

        public LetStmt(
            Token letTok,
            Token name,
            Token typeToken,
            boolean isLink,
            Token fromEntity,
            Token toEntity,
            Expr value,
            String sourceName,
            Token sourceToken
        ) {
            super(letTok.line, letTok.column);
            this.name = name;
            this.typeToken = typeToken;
            this.isLink = isLink;
            this.fromEntity = fromEntity;
            this.toEntity = toEntity;
            this.value = value;
            this.sourceName = sourceName;
            this.sourceToken = sourceToken;
        }
    }

    public static class TypedDeclStmt extends Stmt {
        public final Token name;
        public final Token typeToken;
        public final Expr value;            // null if no '=' value is given
        public final String sourceName;     // optional @source("...") label
        public final Token sourceToken;

        public TypedDeclStmt(
            Token name,
            Token typeToken,
            Expr value,
            String sourceName,
            Token sourceToken
        ) {
            super(name.line, name.column);
            this.name = name;
            this.typeToken = typeToken;
            this.value = value;
            this.sourceName = sourceName;
            this.sourceToken = sourceToken;
        }
    }

    public static class AssignStmt extends Stmt {
        public final Token target;
        public final Token operator;
        public final Expr value;
        public final String sourceName;
        public final Token sourceToken;

        public AssignStmt(
            Token target,
            Token operator,
            Expr value,
            String sourceName,
            Token sourceToken
        ) {
            super(target.line, target.column);
            this.target = target;
            this.operator = operator;
            this.value = value;
            this.sourceName = sourceName;
            this.sourceToken = sourceToken;
        }
    }

    public static class FieldDecl {
        public final Token name;
        public final Token typeToken;
        public final Expr defaultValue; // null if no default value

        public FieldDecl(Token name, Token typeToken, Expr defaultValue) {
            this.name = name;
            this.typeToken = typeToken;
            this.defaultValue = defaultValue;
        }
    }

    public static class EntityOrLinkStmt extends Stmt {
        public final Token keyword; // entity or link keyword
        public final boolean isLink;
        public final Token name;
        public final List<FieldDecl> fields;

        public EntityOrLinkStmt(Token keyword, boolean isLink, Token name, List<FieldDecl> fields) {
            super(keyword.line, keyword.column);
            this.keyword = keyword;
            this.isLink = isLink;
            this.name = name;
            this.fields = Collections.unmodifiableList(fields);
        }
    }

    public static class PolicyStmt extends Stmt {
        public final Token keyword;
        public final String policyText;

        public PolicyStmt(Token keyword, String policyText) {
            super(keyword.line, keyword.column);
            this.keyword = keyword;
            this.policyText = policyText;
        }
    }

    public static class Param {
        public final Token name;
        public final Token typeToken; // null if parameter has no type

        public Param(Token name, Token typeToken) {
            this.name = name;
            this.typeToken = typeToken;
        }
    }

    public static class FuncDefStmt extends Stmt {
        public final Token name;
        public final List<Param> params;
        public final Token returnTypeToken; // null if no return type
        public final List<Stmt> body;

        public FuncDefStmt(Token defTok, Token name, List<Param> params, Token returnTypeToken, List<Stmt> body) {
            super(defTok.line, defTok.column);
            this.name = name;
            this.params = Collections.unmodifiableList(params);
            this.returnTypeToken = returnTypeToken;
            this.body = Collections.unmodifiableList(body);
        }
    }

    public static class ReturnStmt extends Stmt {
        public final Token keyword;
        public final Expr value; // null for empty return

        public ReturnStmt(Token keyword, Expr value) {
            super(keyword.line, keyword.column);
            this.keyword = keyword;
            this.value = value;
        }
    }

    public static class IfBranch {
        public final Token keyword;
        public final Expr condition;
        public final List<Stmt> body;

        public IfBranch(Token keyword, Expr condition, List<Stmt> body) {
            this.keyword = keyword;
            this.condition = condition;
            this.body = Collections.unmodifiableList(body);
        }
    }

    public static class IfStmt extends Stmt {
        public final List<IfBranch> branches;
        public final List<Stmt> elseBody; // null if no else block

        public IfStmt(Token ifTok, List<IfBranch> branches, List<Stmt> elseBody) {
            super(ifTok.line, ifTok.column);
            this.branches = Collections.unmodifiableList(branches);
            this.elseBody = elseBody == null ? null : Collections.unmodifiableList(elseBody);
        }
    }

    public static class CaseClause {
        public final Token keyword;
        public final boolean isWildcard;
        public final Expr pattern; // null when using '_'
        public final List<Stmt> body;

        public CaseClause(Token keyword, boolean isWildcard, Expr pattern, List<Stmt> body) {
            this.keyword = keyword;
            this.isWildcard = isWildcard;
            this.pattern = pattern;
            this.body = Collections.unmodifiableList(body);
        }
    }

    public static class MatchStmt extends Stmt {
        public final Expr target;
        public final List<CaseClause> cases;

        public MatchStmt(Token matchTok, Expr target, List<CaseClause> cases) {
            super(matchTok.line, matchTok.column);
            this.target = target;
            this.cases = Collections.unmodifiableList(cases);
        }
    }

    public static class ForStmt extends Stmt {
        public final Token loopVar;
        public final Expr iterable;
        public final List<Stmt> body;
        public final List<Stmt> elseBody; // null if no else block

        public ForStmt(Token forTok, Token loopVar, Expr iterable, List<Stmt> body, List<Stmt> elseBody) {
            super(forTok.line, forTok.column);
            this.loopVar = loopVar;
            this.iterable = iterable;
            this.body = Collections.unmodifiableList(body);
            this.elseBody = elseBody == null ? null : Collections.unmodifiableList(elseBody);
        }
    }

    public static class WhileStmt extends Stmt {
        public final Expr condition;
        public final List<Stmt> body;
        public final List<Stmt> elseBody; // null if no else block

        public WhileStmt(Token whileTok, Expr condition, List<Stmt> body, List<Stmt> elseBody) {
            super(whileTok.line, whileTok.column);
            this.condition = condition;
            this.body = Collections.unmodifiableList(body);
            this.elseBody = elseBody == null ? null : Collections.unmodifiableList(elseBody);
        }
    }

    public static class LoopControlStmt extends Stmt {
        public final Token keyword; // break, continue, or pass

        public LoopControlStmt(Token keyword) {
            super(keyword.line, keyword.column);
            this.keyword = keyword;
        }
    }

    public static class PrintStmt extends Stmt {
        public final Token keyword;
        public final List<Expr> args;

        public PrintStmt(Token keyword, List<Expr> args) {
            super(keyword.line, keyword.column);
            this.keyword = keyword;
            this.args = Collections.unmodifiableList(args);
        }
    }

    public static class ImportStmt extends Stmt {
        public final Token keyword;
        public final String moduleName;
        public final Token alias;                // null if no 'as' alias
        public final List<Token> importedNames;  // filled for 'from ... import ...'

        public ImportStmt(Token keyword, String moduleName, Token alias, List<Token> importedNames) {
            super(keyword.line, keyword.column);
            this.keyword = keyword;
            this.moduleName = moduleName;
            this.alias = alias;
            this.importedNames = Collections.unmodifiableList(importedNames);
        }
    }

    public static class ExceptClause {
        public final Token keyword;
        public final Token exceptionType;
        public final List<Stmt> body;

        public ExceptClause(Token keyword, Token exceptionType, List<Stmt> body) {
            this.keyword = keyword;
            this.exceptionType = exceptionType;
            this.body = Collections.unmodifiableList(body);
        }
    }

    public static class TryStmt extends Stmt {
        public final List<Stmt> tryBody;
        public final List<ExceptClause> exceptClauses;
        public final List<Stmt> finallyBody; // null if no finally block

        public TryStmt(Token tryTok, List<Stmt> tryBody, List<ExceptClause> exceptClauses, List<Stmt> finallyBody) {
            super(tryTok.line, tryTok.column);
            this.tryBody = Collections.unmodifiableList(tryBody);
            this.exceptClauses = Collections.unmodifiableList(exceptClauses);
            this.finallyBody = finallyBody == null ? null : Collections.unmodifiableList(finallyBody);
        }
    }

    public static class RaiseStmt extends Stmt {
        public final Token exceptionType;
        public final String message;

        public RaiseStmt(Token raiseTok, Token exceptionType, String message) {
            super(raiseTok.line, raiseTok.column);
            this.exceptionType = exceptionType;
            this.message = message;
        }
    }

    public static class TraceStmt extends Stmt {
        public final Token keyword;
        public final Expr target;

        public TraceStmt(Token keyword, Expr target) {
            super(keyword.line, keyword.column);
            this.keyword = keyword;
            this.target = target;
        }
    }

    public static class ManifestStmt extends Stmt {
        public final Token keyword;

        public ManifestStmt(Token keyword) {
            super(keyword.line, keyword.column);
            this.keyword = keyword;
        }
    }

    public static class ExprStmt extends Stmt {
        public final Expr expression;

        public ExprStmt(Expr expression) {
            super(expression.line, expression.column);
            this.expression = expression;
        }
    }

    // [AST Expressions]: Expression nodes with line and column positions
    public abstract static class Expr {
        public final int line;
        public final int column;

        protected Expr(int line, int column) {
            this.line = line;
            this.column = column;
        }
    }

    public enum LiteralKind {
        INT, FLOAT, BOOL, STRING, FSTRING, MONEY, DURATION, DATE, NONE, CURRENCY
    }

    public static class LiteralExpr extends Expr {
        public final LiteralKind kind;
        public final String text;
        public final String currencyOrUnit; // currency code for money, unit letter for duration

        public LiteralExpr(int line, int column, LiteralKind kind, String text, String currencyOrUnit) {
            super(line, column);
            this.kind = kind;
            this.text = text;
            this.currencyOrUnit = currencyOrUnit;
        }
    }

    public static class IdentifierExpr extends Expr {
        public final Token name;

        public IdentifierExpr(Token name) {
            super(name.line, name.column);
            this.name = name;
        }
    }

    public static class UnaryExpr extends Expr {
        public final Token operator;
        public final Expr operand;

        public UnaryExpr(Token operator, Expr operand) {
            super(operator.line, operator.column);
            this.operator = operator;
            this.operand = operand;
        }
    }

    public static class BinaryExpr extends Expr {
        public final Expr left;
        public final Token operator;
        public final Expr right;

        public BinaryExpr(Expr left, Token operator, Expr right) {
            super(operator.line, operator.column);
            this.left = left;
            this.operator = operator;
            this.right = right;
        }
    }

    public static class ListExpr extends Expr {
        public final List<Expr> elements;

        public ListExpr(Token lbracket, List<Expr> elements) {
            super(lbracket.line, lbracket.column);
            this.elements = Collections.unmodifiableList(elements);
        }
    }

    public static class DictEntry {
        public final Expr key;
        public final Expr value;

        public DictEntry(Expr key, Expr value) {
            this.key = key;
            this.value = value;
        }
    }

    public static class DictExpr extends Expr {
        public final List<DictEntry> entries;

        public DictExpr(Token lbrace, List<DictEntry> entries) {
            super(lbrace.line, lbrace.column);
            this.entries = Collections.unmodifiableList(entries);
        }
    }

    public static class Arg {
        public final Token argName; // null for positional argument
        public final Expr value;

        public Arg(Token argName, Expr value) {
            this.argName = argName;
            this.value = value;
        }
    }

    public static class CallExpr extends Expr {
        public final Expr target;
        public final List<Arg> args;

        public CallExpr(Expr target, Token lparen, List<Arg> args) {
            super(lparen.line, lparen.column);
            this.target = target;
            this.args = Collections.unmodifiableList(args);
        }
    }

    public static class MemberExpr extends Expr {
        public final Expr object;
        public final Token member;

        public MemberExpr(Expr object, Token member) {
            super(member.line, member.column);
            this.object = object;
            this.member = member;
        }
    }

    public static class IndexExpr extends Expr {
        public final Expr object;
        public final Expr index;

        public IndexExpr(Expr object, Token lbracket, Expr index) {
            super(lbracket.line, lbracket.column);
            this.object = object;
            this.index = index;
        }
    }

    public static class InputExpr extends Expr {
        public final Token castType; // null for plain input()
        public final String prompt;  // null if no prompt text

        public InputExpr(int line, int column, Token castType, String prompt) {
            super(line, column);
            this.castType = castType;
            this.prompt = prompt;
        }
    }
}
