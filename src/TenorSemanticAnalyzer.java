import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// [Semantic Analyzer]: Checks variable scopes, types, currencies, dates, entities, links, and policies
public class TenorSemanticAnalyzer {

    // [Type System]: Built-in, financial, date, entity, and link types
    public static final class TenorType {
        public enum Kind {
            INT, FLOAT, BOOL, STRING, LIST, DICT, MONEY, DURATION, DATE, NONE,
            ENTITY_INSTANCE, LINK_INSTANCE, ENTITY_TYPE, LINK_TYPE,
            FUNCTION, MODULE, ANY, UNKNOWN
        }

        public final Kind kind;
        public final String extraName; // currency code for money, or entity/link name

        private TenorType(Kind kind, String extraName) {
            this.kind = kind;
            this.extraName = extraName;
        }

        public static final TenorType INT = new TenorType(Kind.INT, null);
        public static final TenorType FLOAT = new TenorType(Kind.FLOAT, null);
        public static final TenorType BOOL = new TenorType(Kind.BOOL, null);
        public static final TenorType STRING = new TenorType(Kind.STRING, null);
        public static final TenorType LIST = new TenorType(Kind.LIST, null);
        public static final TenorType DICT = new TenorType(Kind.DICT, null);
        public static final TenorType MONEY_ANY = new TenorType(Kind.MONEY, null);
        public static final TenorType DURATION = new TenorType(Kind.DURATION, null);
        public static final TenorType DATE = new TenorType(Kind.DATE, null);
        public static final TenorType NONE = new TenorType(Kind.NONE, null);
        public static final TenorType FUNCTION = new TenorType(Kind.FUNCTION, null);
        public static final TenorType MODULE = new TenorType(Kind.MODULE, null);
        public static final TenorType ANY = new TenorType(Kind.ANY, null);
        public static final TenorType UNKNOWN = new TenorType(Kind.UNKNOWN, null);

        public static TenorType money(String currency) {
            return new TenorType(Kind.MONEY, currency);
        }

        public static TenorType entityInstance(String entityName) {
            return new TenorType(Kind.ENTITY_INSTANCE, entityName);
        }

        public static TenorType linkInstance(String linkName) {
            return new TenorType(Kind.LINK_INSTANCE, linkName);
        }

        public static TenorType entityType(String entityName) {
            return new TenorType(Kind.ENTITY_TYPE, entityName);
        }

        public static TenorType linkType(String linkName) {
            return new TenorType(Kind.LINK_TYPE, linkName);
        }

        public static TenorType fromTypeName(String name) {
            if (name == null) return UNKNOWN;
            switch (name) {
                case "int": return INT;
                case "float": return FLOAT;
                case "bool": return BOOL;
                case "string": return STRING;
                case "list": return LIST;
                case "dict": return DICT;
                case "money": return MONEY_ANY;
                case "duration": return DURATION;
                case "date": return DATE;
                default: return UNKNOWN;
            }
        }

        public boolean isNumeric() {
            return kind == Kind.INT || kind == Kind.FLOAT;
        }

        public boolean isMoney() {
            return kind == Kind.MONEY;
        }

        public boolean isAnyOrUnknown() {
            return kind == Kind.UNKNOWN || kind == Kind.ANY;
        }

        public boolean canAssignTo(TenorType target) {
            if (this.isAnyOrUnknown() || target.isAnyOrUnknown()) return true;
            if (this.kind == target.kind) {
                if (this.kind == Kind.MONEY) {
                    return target.extraName == null || this.extraName == null || target.extraName.equals(this.extraName);
                }
                if (this.kind == Kind.ENTITY_INSTANCE || this.kind == Kind.LINK_INSTANCE) {
                    return target.extraName == null || target.extraName.equals(this.extraName);
                }
                return true;
            }
            // int can fit into float
            if (this.kind == Kind.INT && target.kind == Kind.FLOAT) {
                return true;
            }
            return false;
        }

        @Override
        public String toString() {
            switch (kind) {
                case INT: return "int";
                case FLOAT: return "float";
                case BOOL: return "bool";
                case STRING: return "string";
                case LIST: return "list";
                case DICT: return "dict";
                case MONEY: return extraName == null ? "money" : "money<" + extraName + ">";
                case DURATION: return "duration";
                case DATE: return "date";
                case NONE: return "none";
                case ENTITY_INSTANCE: return "entity<" + extraName + ">";
                case LINK_INSTANCE: return "link<" + extraName + ">";
                case ENTITY_TYPE: return "entity_def<" + extraName + ">";
                case LINK_TYPE: return "link_def<" + extraName + ">";
                case FUNCTION: return "function";
                case MODULE: return "module";
                case ANY: return "any";
                default: return "unknown";
            }
        }
    }

    // [Results & Records]: Errors, warnings, symbols, entity/link definitions, and graph links
    public enum IssueLevel {
        ERROR, WARNING
    }

    public static class SemanticIssue {
        public final IssueLevel level;
        public final int line;
        public final int column;
        public final String section;
        public final String message;

        public SemanticIssue(IssueLevel level, int line, int column, String section, String message) {
            this.level = level;
            this.line = line;
            this.column = column;
            this.section = section;
            this.message = message;
        }

        @Override
        public String toString() {
            String prefix = level == IssueLevel.ERROR ? "Semantic Error" : "Semantic Warning";
            return prefix + " at Line " + line + ", Col " + column + " [" + section + "]: " + message;
        }
    }

    public static class SymbolEntry {
        public final String name;
        public final String kind;
        public TenorType type;
        public final String scope;
        public final int line;
        public final int column;
        public final boolean hasFixedType;
        public String sourceName;
        public String notes;

        public SymbolEntry(
            String name,
            String kind,
            TenorType type,
            String scope,
            int line,
            int column,
            boolean hasFixedType,
            String sourceName,
            String notes
        ) {
            this.name = name;
            this.kind = kind;
            this.type = type;
            this.scope = scope;
            this.line = line;
            this.column = column;
            this.hasFixedType = hasFixedType;
            this.sourceName = sourceName;
            this.notes = notes;
        }
    }

    public static class FieldInfo {
        public final String name;
        public final TenorType type;
        public final boolean hasDefault;

        public FieldInfo(String name, TenorType type, boolean hasDefault) {
            this.name = name;
            this.type = type;
            this.hasDefault = hasDefault;
        }
    }

    public static class EntityOrLinkDef {
        public final String name;
        public final boolean isLink;
        public final Map<String, FieldInfo> fields = new LinkedHashMap<>();

        public EntityOrLinkDef(String name, boolean isLink) {
            this.name = name;
            this.isLink = isLink;
        }
    }

    public static class FunctionInfo {
        public final String name;
        public final List<String> paramNames;
        public final List<TenorType> paramTypes;
        public final TenorType returnType; // null if not specified

        public FunctionInfo(String name, List<String> paramNames, List<TenorType> paramTypes, TenorType returnType) {
            this.name = name;
            this.paramNames = paramNames;
            this.paramTypes = paramTypes;
            this.returnType = returnType;
        }
    }

    public static class LinkConnection {
        public final String linkName;
        public final String linkType;
        public final String fromEntity;
        public final String toEntity;

        public LinkConnection(String linkName, String linkType, String fromEntity, String toEntity) {
            this.linkName = linkName;
            this.linkType = linkType;
            this.fromEntity = fromEntity;
            this.toEntity = toEntity;
        }

        @Override
        public String toString() {
            return linkName + ": " + linkType + " (" + fromEntity + " -> " + toEntity + ")";
        }
    }

    public static class AnalysisResult {
        public final List<SemanticIssue> errors;
        public final List<SemanticIssue> warnings;
        public final List<SymbolEntry> symbols;
        public final Map<String, EntityOrLinkDef> entities;
        public final Map<String, EntityOrLinkDef> links;
        public final List<LinkConnection> linkConnections;
        public final List<String> policies;
        public final Map<String, String> sourceBindings;

        public AnalysisResult(
            List<SemanticIssue> errors,
            List<SemanticIssue> warnings,
            List<SymbolEntry> symbols,
            Map<String, EntityOrLinkDef> entities,
            Map<String, EntityOrLinkDef> links,
            List<LinkConnection> linkConnections,
            List<String> policies,
            Map<String, String> sourceBindings
        ) {
            this.errors = Collections.unmodifiableList(errors);
            this.warnings = Collections.unmodifiableList(warnings);
            this.symbols = Collections.unmodifiableList(symbols);
            this.entities = Collections.unmodifiableMap(entities);
            this.links = Collections.unmodifiableMap(links);
            this.linkConnections = Collections.unmodifiableList(linkConnections);
            this.policies = Collections.unmodifiableList(policies);
            this.sourceBindings = Collections.unmodifiableMap(sourceBindings);
        }

        public boolean passed() {
            return errors.isEmpty();
        }
    }

    // [Scope Table]: Holds variables for one block and links to its parent block
    private static class ScopeTable {
        final String name;
        final ScopeTable parent;
        final Map<String, SymbolEntry> symbols = new LinkedHashMap<>();

        ScopeTable(String name, ScopeTable parent) {
            this.name = name;
            this.parent = parent;
        }

        SymbolEntry find(String name) {
            SymbolEntry local = symbols.get(name);
            if (local != null) return local;
            return parent != null ? parent.find(name) : null;
        }

        SymbolEntry findInCurrentScope(String name) {
            return symbols.get(name);
        }

        void add(SymbolEntry symbol) {
            symbols.put(symbol.name, symbol);
        }
    }

    // [Analyzer State]: Built-in names and tables collected during semantic checking
    private static final Pattern FSTRING_VAR_PATTERN = Pattern.compile("\\{\\s*([A-Za-z_][A-Za-z0-9_]*)\\s*}");
    private static final Set<String> BUILTIN_FUNCTIONS = new HashSet<>();
    private static final Set<String> BUILTIN_EXCEPTIONS = new HashSet<>();

    static {
        Collections.addAll(
            BUILTIN_FUNCTIONS,
            "range", "len", "abs", "min", "max", "sum", "round", "open", "str", "type",
            "int", "float", "bool", "string", "list", "dict", "print", "input"
        );
        Collections.addAll(
            BUILTIN_EXCEPTIONS,
            "Exception", "ValueError", "TypeError", "ZeroDivisionError", "KeyError",
            "IndexError", "IOError", "RuntimeError", "ArithmeticError", "CurrencyError",
            "ValidationError", "PolicyError"
        );
    }

    private final List<SemanticIssue> errors = new ArrayList<>();
    private final List<SemanticIssue> warnings = new ArrayList<>();
    private final List<SymbolEntry> allSymbols = new ArrayList<>();
    private final Map<String, EntityOrLinkDef> entityDefs = new LinkedHashMap<>();
    private final Map<String, EntityOrLinkDef> linkDefs = new LinkedHashMap<>();
    private final Map<String, FunctionInfo> functions = new LinkedHashMap<>();
    private final List<LinkConnection> linkConnections = new ArrayList<>();
    private final List<String> policies = new ArrayList<>();
    private final Map<String, String> sourceBindings = new LinkedHashMap<>();

    private ScopeTable currentScope;
    private int loopDepth = 0;
    private FunctionInfo currentFunction = null;
    private boolean foundReturnInFunction = false;

    public AnalysisResult analyze(TenorAST.Program program) {
        errors.clear();
        warnings.clear();
        allSymbols.clear();
        entityDefs.clear();
        linkDefs.clear();
        functions.clear();
        linkConnections.clear();
        policies.clear();
        sourceBindings.clear();

        currentScope = new ScopeTable("global", null);
        loopDepth = 0;
        currentFunction = null;
        foundReturnInFunction = false;

        if (program != null) {
            for (TenorAST.Stmt stmt : program.statements) {
                checkStatement(stmt);
            }
        }

        return new AnalysisResult(
            new ArrayList<>(errors),
            new ArrayList<>(warnings),
            new ArrayList<>(allSymbols),
            new LinkedHashMap<>(entityDefs),
            new LinkedHashMap<>(linkDefs),
            new ArrayList<>(linkConnections),
            new ArrayList<>(policies),
            new LinkedHashMap<>(sourceBindings)
        );
    }

    // [Statement Checks]: Route each statement node to its semantic check
    private void checkStatement(TenorAST.Stmt stmt) {
        if (stmt instanceof TenorAST.EntityOrLinkStmt) {
            checkEntityOrLink((TenorAST.EntityOrLinkStmt) stmt);
        } else if (stmt instanceof TenorAST.LetStmt) {
            checkLet((TenorAST.LetStmt) stmt);
        } else if (stmt instanceof TenorAST.TypedDeclStmt) {
            checkTypedVar((TenorAST.TypedDeclStmt) stmt);
        } else if (stmt instanceof TenorAST.AssignStmt) {
            checkAssignment((TenorAST.AssignStmt) stmt);
        } else if (stmt instanceof TenorAST.PolicyStmt) {
            checkPolicy((TenorAST.PolicyStmt) stmt);
        } else if (stmt instanceof TenorAST.FuncDefStmt) {
            checkFunction((TenorAST.FuncDefStmt) stmt);
        } else if (stmt instanceof TenorAST.ReturnStmt) {
            checkReturn((TenorAST.ReturnStmt) stmt);
        } else if (stmt instanceof TenorAST.IfStmt) {
            checkIf((TenorAST.IfStmt) stmt);
        } else if (stmt instanceof TenorAST.MatchStmt) {
            checkMatch((TenorAST.MatchStmt) stmt);
        } else if (stmt instanceof TenorAST.ForStmt) {
            checkFor((TenorAST.ForStmt) stmt);
        } else if (stmt instanceof TenorAST.WhileStmt) {
            checkWhile((TenorAST.WhileStmt) stmt);
        } else if (stmt instanceof TenorAST.LoopControlStmt) {
            checkLoopControl((TenorAST.LoopControlStmt) stmt);
        } else if (stmt instanceof TenorAST.PrintStmt) {
            for (TenorAST.Expr arg : ((TenorAST.PrintStmt) stmt).args) {
                checkExpression(arg);
            }
        } else if (stmt instanceof TenorAST.ImportStmt) {
            checkImport((TenorAST.ImportStmt) stmt);
        } else if (stmt instanceof TenorAST.TryStmt) {
            checkTry((TenorAST.TryStmt) stmt);
        } else if (stmt instanceof TenorAST.RaiseStmt) {
            checkRaise((TenorAST.RaiseStmt) stmt);
        } else if (stmt instanceof TenorAST.TraceStmt) {
            checkTrace((TenorAST.TraceStmt) stmt);
        } else if (stmt instanceof TenorAST.ManifestStmt) {
            checkManifest((TenorAST.ManifestStmt) stmt);
        } else if (stmt instanceof TenorAST.ExprStmt) {
            checkExpression(((TenorAST.ExprStmt) stmt).expression);
        }
    }

    private void checkEntityOrLink(TenorAST.EntityOrLinkStmt stmt) {
        String section = stmt.isLink ? "link" : "entity";
        String name = stmt.name.text;

        if (entityDefs.containsKey(name) || linkDefs.containsKey(name) || currentScope.findInCurrentScope(name) != null) {
            addError(stmt.name.line, stmt.name.column, section,
                "Duplicate declaration: '" + name + "' is already defined in scope '" + currentScope.name + "'.");
            return;
        }

        EntityOrLinkDef def = new EntityOrLinkDef(name, stmt.isLink);
        for (TenorAST.FieldDecl field : stmt.fields) {
            String fieldName = field.name.text;
            if (def.fields.containsKey(fieldName)) {
                addError(field.name.line, field.name.column, section + " " + name,
                    "Duplicate field '" + fieldName + "' in " + section + " '" + name + "'.");
                continue;
            }
            TenorType fieldType = TenorType.fromTypeName(field.typeToken.text);
            if (field.defaultValue != null) {
                TenorType defaultType = checkExpression(field.defaultValue);
                if (!defaultType.canAssignTo(fieldType)) {
                    addError(field.defaultValue.line, field.defaultValue.column, section + " " + name,
                        "Default value of type '" + defaultType + "' is incompatible with field '"
                            + fieldName + ": " + fieldType + "'.");
                }
            }
            def.fields.put(fieldName, new FieldInfo(fieldName, fieldType, field.defaultValue != null));
        }

        if (stmt.isLink) {
            linkDefs.put(name, def);
            addSymbol(name, "LINK_DEF", TenorType.linkType(name), stmt.name.line, stmt.name.column,
                true, null, "fields=" + def.fields.keySet());
        } else {
            entityDefs.put(name, def);
            addSymbol(name, "ENTITY_DEF", TenorType.entityType(name), stmt.name.line, stmt.name.column,
                true, null, "fields=" + def.fields.keySet());
        }
    }

    private void checkLet(TenorAST.LetStmt stmt) {
        String varName = stmt.name.text;
        if (currentScope.findInCurrentScope(varName) != null) {
            addError(stmt.name.line, stmt.name.column, "let",
                "Redeclaration of '" + varName + "' in scope '" + currentScope.name + "'.");
        }

        if (stmt.sourceName != null && stmt.sourceName.trim().isEmpty()) {
            addError(stmt.sourceToken.line, stmt.sourceToken.column, "@source",
                "@source metadata label cannot be empty.");
        }

        // Link creation with 'from <entity1> to <entity2>'
        if (stmt.isLink) {
            String linkTypeName = stmt.typeToken.text;
            EntityOrLinkDef linkDef = linkDefs.get(linkTypeName);
            if (linkDef == null) {
                if (entityDefs.containsKey(linkTypeName)) {
                    addError(stmt.typeToken.line, stmt.typeToken.column, "link instantiation",
                        "'" + linkTypeName + "' is an entity, not a link type.");
                } else {
                    addError(stmt.typeToken.line, stmt.typeToken.column, "link instantiation",
                        "Undeclared link type '" + linkTypeName + "'.");
                }
            }

            // Check that both 'from' and 'to' refer to declared entity instances
            SymbolEntry fromSym = currentScope.find(stmt.fromEntity.text);
            if (fromSym == null) {
                addError(stmt.fromEntity.line, stmt.fromEntity.column, "link instantiation",
                    "Undeclared source entity '" + stmt.fromEntity.text + "' in 'from' clause.");
            } else if (fromSym.type.kind != TenorType.Kind.ENTITY_INSTANCE) {
                addError(stmt.fromEntity.line, stmt.fromEntity.column, "link instantiation",
                    "Source '" + stmt.fromEntity.text + "' must be an entity instance, found '" + fromSym.type + "'.");
            }

            SymbolEntry toSym = currentScope.find(stmt.toEntity.text);
            if (toSym == null) {
                addError(stmt.toEntity.line, stmt.toEntity.column, "link instantiation",
                    "Undeclared target entity '" + stmt.toEntity.text + "' in 'to' clause.");
            } else if (toSym.type.kind != TenorType.Kind.ENTITY_INSTANCE) {
                addError(stmt.toEntity.line, stmt.toEntity.column, "link instantiation",
                    "Target '" + stmt.toEntity.text + "' must be an entity instance, found '" + toSym.type + "'.");
            }

            if (stmt.fromEntity.text.equals(stmt.toEntity.text)) {
                addWarning(stmt.toEntity.line, stmt.toEntity.column, "link instantiation",
                    "Self-referential link from '" + stmt.fromEntity.text + "' to itself.");
            }

            TenorType valueType = checkExpression(stmt.value);
            TenorType expectedType = TenorType.linkInstance(linkTypeName);
            if (linkDef != null && !valueType.canAssignTo(expectedType)) {
                addError(stmt.value.line, stmt.value.column, "link instantiation",
                    "Link '" + varName + "' declared as '" + expectedType + "' cannot be initialized with '" + valueType + "'.");
            }

            String notes = stmt.fromEntity.text + " -> " + stmt.toEntity.text;
            addSymbol(varName, "LINK_INSTANCE", expectedType, stmt.name.line, stmt.name.column,
                true, stmt.sourceName, notes);
            linkConnections.add(new LinkConnection(varName, linkTypeName, stmt.fromEntity.text, stmt.toEntity.text));
            if (stmt.sourceName != null) {
                sourceBindings.put(varName, stmt.sourceName);
            }
            return;
        }

        // Normal let variable declaration with optional type
        TenorType valueType = checkExpression(stmt.value);
        TenorType finalType = valueType;
        boolean hasFixedType = false;

        if (stmt.typeToken != null) {
            hasFixedType = true;
            TenorType declaredType = getTypeFromToken(stmt.typeToken);
            if (declaredType.kind == TenorType.Kind.UNKNOWN) {
                addError(stmt.typeToken.line, stmt.typeToken.column, "let",
                    "Unknown type '" + stmt.typeToken.text + "' in declaration of '" + varName + "'.");
            } else if (!valueType.canAssignTo(declaredType)) {
                addError(stmt.value.line, stmt.value.column, "let",
                    "Type mismatch for '" + varName + "': declared '" + declaredType + "' but initialized with '" + valueType + "'.");
                finalType = declaredType;
            } else {
                // Keep currency code when a specific money value is stored in a money variable
                finalType = (declaredType.kind == TenorType.Kind.MONEY && valueType.kind == TenorType.Kind.MONEY && valueType.extraName != null)
                    ? valueType : declaredType;
            }
        }

        String kind = "VARIABLE";
        if (finalType.kind == TenorType.Kind.ENTITY_INSTANCE) kind = "ENTITY_INSTANCE";
        else if (finalType.kind == TenorType.Kind.LINK_INSTANCE) kind = "LINK_INSTANCE";

        String notes = stmt.sourceName != null ? "@source(\"" + stmt.sourceName + "\")" : "";
        addSymbol(varName, kind, finalType, stmt.name.line, stmt.name.column,
            hasFixedType || finalType.kind == TenorType.Kind.ENTITY_INSTANCE || finalType.kind == TenorType.Kind.LINK_INSTANCE,
            stmt.sourceName, notes);

        if (stmt.sourceName != null) {
            sourceBindings.put(varName, stmt.sourceName);
        }
    }

    private void checkTypedVar(TenorAST.TypedDeclStmt stmt) {
        String varName = stmt.name.text;
        if (currentScope.findInCurrentScope(varName) != null) {
            addError(stmt.name.line, stmt.name.column, "typed declaration",
                "Redeclaration of '" + varName + "' in scope '" + currentScope.name + "'.");
        }

        TenorType declaredType = TenorType.fromTypeName(stmt.typeToken.text);
        TenorType finalType = declaredType;

        if (stmt.value != null) {
            TenorType valueType = checkExpression(stmt.value);
            if (!valueType.canAssignTo(declaredType)) {
                addError(stmt.value.line, stmt.value.column, "typed declaration",
                    "Type mismatch for '" + varName + "': declared '" + declaredType + "' but assigned '" + valueType + "'.");
            } else if (declaredType.kind == TenorType.Kind.MONEY && valueType.kind == TenorType.Kind.MONEY && valueType.extraName != null) {
                finalType = valueType;
            }
        }

        if (stmt.sourceName != null && stmt.sourceName.trim().isEmpty()) {
            addError(stmt.sourceToken.line, stmt.sourceToken.column, "@source",
                "@source metadata label cannot be empty.");
        }

        String notes = stmt.sourceName != null ? "@source(\"" + stmt.sourceName + "\")" : "";
        addSymbol(varName, "VARIABLE", finalType, stmt.name.line, stmt.name.column,
            true, stmt.sourceName, notes);
        if (stmt.sourceName != null) {
            sourceBindings.put(varName, stmt.sourceName);
        }
    }

    private void checkAssignment(TenorAST.AssignStmt stmt) {
        String varName = stmt.target.text;
        TenorLexer.TokenType op = stmt.operator.type;
        TenorType rightType = checkExpression(stmt.value);

        if (stmt.sourceName != null && stmt.sourceName.trim().isEmpty()) {
            addError(stmt.sourceToken.line, stmt.sourceToken.column, "@source",
                "@source metadata label cannot be empty.");
        }

        SymbolEntry existing = currentScope.find(varName);

        if (op == TenorLexer.TokenType.ASSIGN_OP) {
            if (existing == null) {
                String kind = "VARIABLE";
                if (rightType.kind == TenorType.Kind.ENTITY_INSTANCE) kind = "ENTITY_INSTANCE";
                else if (rightType.kind == TenorType.Kind.LINK_INSTANCE) kind = "LINK_INSTANCE";
                String notes = stmt.sourceName != null ? "@source(\"" + stmt.sourceName + "\")" : "";
                addSymbol(varName, kind, rightType, stmt.target.line, stmt.target.column,
                    false, stmt.sourceName, notes);
            } else {
                if (existing.kind.equals("ENTITY_DEF") || existing.kind.equals("LINK_DEF") || existing.kind.equals("FUNCTION")) {
                    addError(stmt.target.line, stmt.target.column, "assignment",
                        "Cannot assign to " + existing.kind.toLowerCase() + " '" + varName + "'.");
                } else if (existing.hasFixedType && !rightType.canAssignTo(existing.type)) {
                    addError(stmt.value.line, stmt.value.column, "assignment",
                        "Cannot assign value of type '" + rightType + "' to typed variable '" + varName
                            + "' of type '" + existing.type + "'.");
                } else {
                    if (!existing.hasFixedType && !rightType.isAnyOrUnknown()) {
                        existing.type = rightType;
                    }
                    if (stmt.sourceName != null) {
                        existing.sourceName = stmt.sourceName;
                        existing.notes = "@source(\"" + stmt.sourceName + "\")";
                    }
                }
            }
            if (stmt.sourceName != null) {
                sourceBindings.put(varName, stmt.sourceName);
            }
            return;
        }

        // Compound assignment needs the variable to exist already
        if (existing == null) {
            addError(stmt.target.line, stmt.target.column, "compound assignment",
                "Cannot apply '" + stmt.operator.text + "' to undeclared variable '" + varName + "'.");
            return;
        }

        TenorType leftType = existing.type;
        TenorType resultType = checkCompoundAssignment(leftType, stmt.operator, rightType);
        if (existing.hasFixedType && !resultType.isAnyOrUnknown() && !resultType.canAssignTo(existing.type)) {
            addError(stmt.operator.line, stmt.operator.column, "compound assignment",
                "Result type '" + resultType + "' of '" + stmt.operator.text + "' is incompatible with variable '"
                    + varName + "' of type '" + existing.type + "'.");
        }
    }

    private TenorType checkCompoundAssignment(TenorType left, Token op, TenorType right) {
        switch (op.type) {
            case ADD_ASSIGN_OP:
                return checkBinaryOp(left, new Token(TenorLexer.TokenType.PLUS_OP, "+", op.line, op.column), right);
            case SUB_ASSIGN_OP:
                return checkBinaryOp(left, new Token(TenorLexer.TokenType.MINUS_OP, "-", op.line, op.column), right);
            case MUL_ASSIGN_OP:
                return checkBinaryOp(left, new Token(TenorLexer.TokenType.MULTIPLY_OP, "*", op.line, op.column), right);
            case DIV_ASSIGN_OP:
                return checkBinaryOp(left, new Token(TenorLexer.TokenType.DIVIDE_OP, "/", op.line, op.column), right);
            case FLRDIV_ASSIGN_OP:
                return checkBinaryOp(left, new Token(TenorLexer.TokenType.FLRDIV_OP, "//", op.line, op.column), right);
            case MOD_ASSIGN_OP:
                return checkBinaryOp(left, new Token(TenorLexer.TokenType.MODULO_OP, "%", op.line, op.column), right);
            case EXP_ASSIGN_OP:
                return checkBinaryOp(left, new Token(TenorLexer.TokenType.POWER_OP, "**", op.line, op.column), right);
            case STEPUP_ASSIGN_OP:
                return checkBinaryOp(left, new Token(TenorLexer.TokenType.STEPUP_OP, "^", op.line, op.column), right);
            case STEPDOWN_ASSIGN_OP:
                return checkBinaryOp(left, new Token(TenorLexer.TokenType.STEPDOWN_OP, "~", op.line, op.column), right);
            case BPS_ASSIGN_OP:
                return checkBinaryOp(left, new Token(TenorLexer.TokenType.BPS_OP, "&", op.line, op.column), right);
            case DSHIFTLEFT_ASSIGN_OP:
                return checkBinaryOp(left, new Token(TenorLexer.TokenType.DSHIFTLEFT_OP, "<<", op.line, op.column), right);
            case DSHIFTRIGHT_ASSIGN_OP:
                return checkBinaryOp(left, new Token(TenorLexer.TokenType.DSHIFTRIGHT_OP, ">>", op.line, op.column), right);
            case UNION_ASSIGN_OP:
                if (left.isAnyOrUnknown() || right.isAnyOrUnknown()) return left;
                if ((left.kind == TenorType.Kind.DICT && right.kind == TenorType.Kind.DICT)
                    || (left.kind == TenorType.Kind.LIST && right.kind == TenorType.Kind.LIST)
                    || (left.kind == TenorType.Kind.INT && right.kind == TenorType.Kind.INT)) {
                    return left;
                }
                addError(op.line, op.column, "operator '|='",
                    "Operator '|=' requires matching dict, list, or int operands, found '" + left + "' and '" + right + "'.");
                return TenorType.UNKNOWN;
            default:
                return TenorType.UNKNOWN;
        }
    }

    private void checkPolicy(TenorAST.PolicyStmt stmt) {
        if (stmt.policyText == null || stmt.policyText.trim().isEmpty()) {
            addError(stmt.line, stmt.column, "@policy",
                "@policy directive must contain a non-empty compliance policy string.");
            return;
        }
        policies.add(stmt.policyText);
    }

    private void checkFunction(TenorAST.FuncDefStmt stmt) {
        String funcName = stmt.name.text;
        if (currentScope.findInCurrentScope(funcName) != null) {
            addError(stmt.name.line, stmt.name.column, "def",
                "Redeclaration of function '" + funcName + "' in scope '" + currentScope.name + "'.");
        }

        List<String> paramNames = new ArrayList<>();
        List<TenorType> paramTypes = new ArrayList<>();
        Set<String> seenParams = new HashSet<>();

        for (TenorAST.Param p : stmt.params) {
            if (!seenParams.add(p.name.text)) {
                addError(p.name.line, p.name.column, "def " + funcName,
                    "Duplicate parameter name '" + p.name.text + "' in function '" + funcName + "'.");
            }
            paramNames.add(p.name.text);
            paramTypes.add(p.typeToken != null ? TenorType.fromTypeName(p.typeToken.text) : TenorType.ANY);
        }

        TenorType returnType = stmt.returnTypeToken != null
            ? TenorType.fromTypeName(stmt.returnTypeToken.text)
            : null;

        FunctionInfo info = new FunctionInfo(funcName, paramNames, paramTypes, returnType);
        functions.put(funcName, info);

        String signatureText = "(" + String.join(", ", paramNames) + ")" + (returnType != null ? " -> " + returnType : "");
        addSymbol(funcName, "FUNCTION", TenorType.FUNCTION, stmt.name.line, stmt.name.column, true, null, signatureText);

        // Check function body inside its own local scope
        ScopeTable outerScope = currentScope;
        FunctionInfo outerFunc = currentFunction;
        boolean outerFoundReturn = foundReturnInFunction;

        currentScope = new ScopeTable("func:" + funcName, outerScope);
        currentFunction = info;
        foundReturnInFunction = false;

        for (int i = 0; i < stmt.params.size(); i++) {
            TenorAST.Param p = stmt.params.get(i);
            TenorType pType = paramTypes.get(i);
            addSymbol(p.name.text, "PARAMETER", pType, p.name.line, p.name.column, p.typeToken != null, null, "");
        }

        for (TenorAST.Stmt bodyStmt : stmt.body) {
            checkStatement(bodyStmt);
        }

        if (returnType != null && !foundReturnInFunction) {
            addWarning(stmt.line, stmt.column, "def " + funcName,
                "Function '" + funcName + "' declares return type '" + returnType + "' but contains no return statement.");
        }

        currentScope = outerScope;
        currentFunction = outerFunc;
        foundReturnInFunction = outerFoundReturn;
    }

    private void checkReturn(TenorAST.ReturnStmt stmt) {
        if (currentFunction == null) {
            addError(stmt.line, stmt.column, "return",
                "'return' statement is only allowed inside a function definition.");
            return;
        }
        foundReturnInFunction = true;

        if (stmt.value == null) {
            if (currentFunction.returnType != null && currentFunction.returnType.kind != TenorType.Kind.NONE) {
                addError(stmt.line, stmt.column, "return",
                    "Function '" + currentFunction.name + "' expects a return value of type '"
                        + currentFunction.returnType + "'.");
            }
            return;
        }

        TenorType valueType = checkExpression(stmt.value);
        if (currentFunction.returnType != null && !valueType.canAssignTo(currentFunction.returnType)) {
            addError(stmt.value.line, stmt.value.column, "return",
                "Return type mismatch in '" + currentFunction.name + "': expected '"
                    + currentFunction.returnType + "', found '" + valueType + "'.");
        }
    }

    private void checkIf(TenorAST.IfStmt stmt) {
        for (TenorAST.IfBranch branch : stmt.branches) {
            TenorType condType = checkExpression(branch.condition);
            checkConditionType(condType, branch.condition, branch.keyword.text);
            checkBlockInNewScope(branch.keyword.text + "@" + branch.keyword.line, branch.body);
        }
        if (stmt.elseBody != null) {
            checkBlockInNewScope("else@" + stmt.line, stmt.elseBody);
        }
    }

    private void checkMatch(TenorAST.MatchStmt stmt) {
        TenorType targetType = checkExpression(stmt.target);
        boolean seenWildcard = false;

        for (TenorAST.CaseClause cc : stmt.cases) {
            if (seenWildcard) {
                addWarning(cc.keyword.line, cc.keyword.column, "match/case",
                    "Unreachable 'case' clause after wildcard 'case _'.");
            }
            if (cc.isWildcard) {
                seenWildcard = true;
            } else if (cc.pattern != null) {
                TenorType patternType = checkExpression(cc.pattern);
                if (!targetType.isAnyOrUnknown() && !patternType.isAnyOrUnknown()
                    && !patternType.canAssignTo(targetType) && !targetType.canAssignTo(patternType)) {
                    addError(cc.pattern.line, cc.pattern.column, "match/case",
                        "Case pattern of type '" + patternType + "' is incompatible with match target of type '" + targetType + "'.");
                }
            }
            checkBlockInNewScope("case@" + cc.keyword.line, cc.body);
        }
    }

    private void checkFor(TenorAST.ForStmt stmt) {
        TenorType listType = checkExpression(stmt.iterable);
        if (!listType.isAnyOrUnknown()
            && listType.kind != TenorType.Kind.LIST
            && listType.kind != TenorType.Kind.DICT
            && listType.kind != TenorType.Kind.STRING) {
            addError(stmt.iterable.line, stmt.iterable.column, "for",
                "Cannot iterate over non-iterable type '" + listType + "'. Expected list, dict, string, or range().");
        }

        // Loop variable is int when looping over range(), string when looping over string
        TenorType loopVarType = TenorType.ANY;
        if (stmt.iterable instanceof TenorAST.CallExpr) {
            TenorAST.CallExpr call = (TenorAST.CallExpr) stmt.iterable;
            if (call.target instanceof TenorAST.IdentifierExpr
                && ((TenorAST.IdentifierExpr) call.target).name.text.equals("range")) {
                loopVarType = TenorType.INT;
            }
        } else if (listType.kind == TenorType.Kind.STRING) {
            loopVarType = TenorType.STRING;
        }

        ScopeTable outerScope = currentScope;
        currentScope = new ScopeTable("for@" + stmt.line, outerScope);
        addSymbol(stmt.loopVar.text, "LOOP_VAR", loopVarType, stmt.loopVar.line, stmt.loopVar.column, false, null, "");

        loopDepth++;
        for (TenorAST.Stmt s : stmt.body) {
            checkStatement(s);
        }
        loopDepth--;
        currentScope = outerScope;

        if (stmt.elseBody != null) {
            checkBlockInNewScope("for-else@" + stmt.line, stmt.elseBody);
        }
    }

    private void checkWhile(TenorAST.WhileStmt stmt) {
        TenorType condType = checkExpression(stmt.condition);
        checkConditionType(condType, stmt.condition, "while");

        loopDepth++;
        checkBlockInNewScope("while@" + stmt.line, stmt.body);
        loopDepth--;

        if (stmt.elseBody != null) {
            checkBlockInNewScope("while-else@" + stmt.line, stmt.elseBody);
        }
    }

    private void checkLoopControl(TenorAST.LoopControlStmt stmt) {
        if ((stmt.keyword.type == TenorLexer.TokenType.BREAK_RW || stmt.keyword.type == TenorLexer.TokenType.CONTINUE_RW)
            && loopDepth <= 0) {
            addError(stmt.line, stmt.column, stmt.keyword.text,
                "'" + stmt.keyword.text + "' statement is only allowed inside a 'for' or 'while' loop.");
        }
    }

    private void checkImport(TenorAST.ImportStmt stmt) {
        if (stmt.importedNames.isEmpty()) {
            String name = stmt.alias != null ? stmt.alias.text : stmt.moduleName.split("\\.")[0];
            int line = stmt.alias != null ? stmt.alias.line : stmt.line;
            int col = stmt.alias != null ? stmt.alias.column : stmt.column;
            if (currentScope.findInCurrentScope(name) != null) {
                addWarning(line, col, "import", "Import '" + name + "' shadows an existing symbol in scope.");
            }
            addSymbol(name, "IMPORT", TenorType.MODULE, line, col, true, null, "module=" + stmt.moduleName);
        } else {
            for (Token sym : stmt.importedNames) {
                TenorType symType = TenorType.ANY;
                if (sym.text.equals("date")) {
                    symType = TenorType.FUNCTION;
                }
                addSymbol(sym.text, "IMPORT", symType, sym.line, sym.column, false, null, "from " + stmt.moduleName);
            }
        }
    }

    private void checkTry(TenorAST.TryStmt stmt) {
        checkBlockInNewScope("try@" + stmt.line, stmt.tryBody);
        Set<String> caughtTypes = new HashSet<>();
        for (TenorAST.ExceptClause ec : stmt.exceptClauses) {
            String excName = ec.exceptionType.text;
            if (!caughtTypes.add(excName)) {
                addWarning(ec.exceptionType.line, ec.exceptionType.column, "except",
                    "Duplicate 'except " + excName + "' handler in the same try block.");
            }
            if (!BUILTIN_EXCEPTIONS.contains(excName) && currentScope.find(excName) == null) {
                addWarning(ec.exceptionType.line, ec.exceptionType.column, "except",
                    "Unrecognized exception type '" + excName + "'.");
            }
            checkBlockInNewScope("except:" + excName + "@" + ec.keyword.line, ec.body);
        }
        if (stmt.finallyBody != null) {
            checkBlockInNewScope("finally@" + stmt.line, stmt.finallyBody);
        }
    }

    private void checkRaise(TenorAST.RaiseStmt stmt) {
        String excName = stmt.exceptionType.text;
        if (!BUILTIN_EXCEPTIONS.contains(excName) && currentScope.find(excName) == null) {
            addWarning(stmt.exceptionType.line, stmt.exceptionType.column, "raise",
                "Raising unrecognized exception type '" + excName + "'.");
        }
        if (stmt.message == null || stmt.message.trim().isEmpty()) {
            addWarning(stmt.line, stmt.column, "raise",
                "'raise " + excName + "(...)' has an empty error message.");
        }
    }

    private void checkTrace(TenorAST.TraceStmt stmt) {
        checkExpression(stmt.target);
        if (stmt.target instanceof TenorAST.IdentifierExpr) {
            String varName = ((TenorAST.IdentifierExpr) stmt.target).name.text;
            SymbolEntry sym = currentScope.find(varName);
            if (sym != null && sym.sourceName == null && !sourceBindings.containsKey(varName)) {
                addWarning(stmt.line, stmt.column, "trace()",
                    "Variable '" + varName + "' has no direct @source(...) metadata attached; audit trail may be partial.");
            }
        }
    }

    private void checkManifest(TenorAST.ManifestStmt stmt) {
        if (policies.isEmpty()) {
            addWarning(stmt.line, stmt.column, "manifest",
                "'manifest' invoked with no preceding @policy: directives registered.");
        }
    }

    private void checkBlockInNewScope(String scopeName, List<TenorAST.Stmt> stmts) {
        ScopeTable outerScope = currentScope;
        currentScope = new ScopeTable(scopeName, outerScope);
        for (TenorAST.Stmt s : stmts) {
            checkStatement(s);
        }
        currentScope = outerScope;
    }

    // [Expression Checks]: Figure out expression types and validate operators/calls
    private TenorType checkExpression(TenorAST.Expr expr) {
        if (expr == null) return TenorType.UNKNOWN;

        if (expr instanceof TenorAST.LiteralExpr) {
            return checkLiteral((TenorAST.LiteralExpr) expr);
        }
        if (expr instanceof TenorAST.IdentifierExpr) {
            return checkIdentifier((TenorAST.IdentifierExpr) expr);
        }
        if (expr instanceof TenorAST.UnaryExpr) {
            return checkUnary((TenorAST.UnaryExpr) expr);
        }
        if (expr instanceof TenorAST.BinaryExpr) {
            return checkBinary((TenorAST.BinaryExpr) expr);
        }
        if (expr instanceof TenorAST.ListExpr) {
            for (TenorAST.Expr el : ((TenorAST.ListExpr) expr).elements) {
                checkExpression(el);
            }
            return TenorType.LIST;
        }
        if (expr instanceof TenorAST.DictExpr) {
            for (TenorAST.DictEntry entry : ((TenorAST.DictExpr) expr).entries) {
                checkExpression(entry.key);
                checkExpression(entry.value);
            }
            return TenorType.DICT;
        }
        if (expr instanceof TenorAST.CallExpr) {
            return checkCall((TenorAST.CallExpr) expr);
        }
        if (expr instanceof TenorAST.MemberExpr) {
            return checkMemberAccess((TenorAST.MemberExpr) expr);
        }
        if (expr instanceof TenorAST.IndexExpr) {
            return checkIndexing((TenorAST.IndexExpr) expr);
        }
        if (expr instanceof TenorAST.InputExpr) {
            TenorAST.InputExpr in = (TenorAST.InputExpr) expr;
            if (in.castType != null) {
                return TenorType.fromTypeName(in.castType.text);
            }
            return TenorType.STRING;
        }
        return TenorType.UNKNOWN;
    }

    private TenorType checkLiteral(TenorAST.LiteralExpr lit) {
        switch (lit.kind) {
            case INT:
                return TenorType.INT;
            case FLOAT:
                return TenorType.FLOAT;
            case BOOL:
                return TenorType.BOOL;
            case STRING:
                return TenorType.STRING;
            case FSTRING:
                checkFStringVars(lit);
                return TenorType.STRING;
            case CURRENCY:
                return TenorType.STRING;
            case NONE:
                return TenorType.NONE;
            case MONEY:
                return TenorType.money(lit.currencyOrUnit);
            case DURATION:
                if (lit.currencyOrUnit == null
                    || !(lit.currencyOrUnit.equals("y") || lit.currencyOrUnit.equals("m") || lit.currencyOrUnit.equals("d"))) {
                    addError(lit.line, lit.column, "duration literal",
                        "Invalid duration unit '" + lit.currencyOrUnit + "' in '" + lit.text
                            + "'. Valid TENOR duration units are 'y' (years), 'm' (months), or 'd' (days).");
                }
                return TenorType.DURATION;
            case DATE:
                checkDateFormat(lit);
                return TenorType.DATE;
            default:
                return TenorType.UNKNOWN;
        }
    }

    private void checkFStringVars(TenorAST.LiteralExpr lit) {
        if (lit.text == null) return;
        Matcher m = FSTRING_VAR_PATTERN.matcher(lit.text);
        while (m.find()) {
            String varName = m.group(1);
            if (currentScope.find(varName) == null) {
                addError(lit.line, lit.column, "f-string",
                    "Undeclared identifier '{" + varName + "}' referenced in formatted string.");
            }
        }
    }

    private void checkDateFormat(TenorAST.LiteralExpr lit) {
        String[] parts = lit.text.split("-");
        if (parts.length != 3) {
            addError(lit.line, lit.column, "date literal",
                "Invalid date literal '" + lit.text + "'. Expected MM-DD-YYYY format.");
            return;
        }
        try {
            int month = Integer.parseInt(parts[0]);
            int day = Integer.parseInt(parts[1]);
            int year = Integer.parseInt(parts[2]);

            if (month < 1 || month > 12) {
                addError(lit.line, lit.column, "date literal",
                    "Invalid month '" + parts[0] + "' in date '" + lit.text + "' (must be 01..12).");
                return;
            }
            int maxDay;
            switch (month) {
                case 2:
                    boolean leap = (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0);
                    maxDay = leap ? 29 : 28;
                    break;
                case 4: case 6: case 9: case 11:
                    maxDay = 30;
                    break;
                default:
                    maxDay = 31;
                    break;
            }
            if (day < 1 || day > maxDay) {
                addError(lit.line, lit.column, "date literal",
                    "Invalid day '" + parts[1] + "' for month " + month + " in date '" + lit.text + "'.");
            }
        } catch (NumberFormatException ex) {
            addError(lit.line, lit.column, "date literal",
                "Malformed date literal '" + lit.text + "'.");
        }
    }

    private TenorType checkIdentifier(TenorAST.IdentifierExpr id) {
        String name = id.name.text;
        SymbolEntry sym = currentScope.find(name);
        if (sym != null) {
            return sym.type;
        }
        if (BUILTIN_FUNCTIONS.contains(name)) {
            return TenorType.FUNCTION;
        }
        addError(id.line, id.column, "identifier",
            "Undeclared identifier '" + name + "' in scope '" + currentScope.name + "'.");
        return TenorType.UNKNOWN;
    }

    private TenorType checkUnary(TenorAST.UnaryExpr expr) {
        TenorType opType = checkExpression(expr.operand);
        if (opType.isAnyOrUnknown()) return opType;

        switch (expr.operator.type) {
            case NOT_OP:
                return TenorType.BOOL;
            case PLUS_OP:
            case MINUS_OP:
                if (opType.isNumeric() || opType.isMoney()) {
                    return opType;
                }
                addError(expr.line, expr.column, "unary '" + expr.operator.text + "'",
                    "Unary '" + expr.operator.text + "' requires numeric or money operand, found '" + opType + "'.");
                return TenorType.UNKNOWN;
            default:
                return opType;
        }
    }

    private TenorType checkBinary(TenorAST.BinaryExpr expr) {
        TenorType left = checkExpression(expr.left);
        TenorType right = checkExpression(expr.right);

        // Warn when dividing or taking modulo by a literal 0
        if ((expr.operator.type == TenorLexer.TokenType.DIVIDE_OP
            || expr.operator.type == TenorLexer.TokenType.FLRDIV_OP
            || expr.operator.type == TenorLexer.TokenType.MODULO_OP)
            && isZeroLiteral(expr.right)) {
            addWarning(expr.operator.line, expr.operator.column, "division",
                "Potential division by zero detected.");
        }

        return checkBinaryOp(left, expr.operator, right);
    }

    private TenorType checkBinaryOp(TenorType left, Token op, TenorType right) {
        if (left.isAnyOrUnknown() || right.isAnyOrUnknown()) {
            switch (op.type) {
                case EQUALS_OP: case NOT_EQUALS_OP:
                case LESS_THAN_OP: case GREATER_THAN_OP:
                case LESSTHAN_OR_EQUAL_OP: case GREATERTHAN_OR_EQUAL_OP:
                case AND_OP: case OR_OP:
                    return TenorType.BOOL;
                case DSHIFTLEFT_OP: case DSHIFTRIGHT_OP:
                    return TenorType.DATE;
                default:
                    return left.isAnyOrUnknown() ? right : left;
            }
        }

        switch (op.type) {
            // Financial operators (^, ~, &)
            case STEPUP_OP:
            case STEPDOWN_OP:
                if ((left.isMoney() || left.isNumeric()) && right.isNumeric()) {
                    return left.isMoney() ? left : TenorType.FLOAT;
                }
                addError(op.line, op.column, "operator '" + op.text + "'",
                    "Rate step operator '" + op.text + "' requires (money or numeric) on left and numeric rate on right; found '"
                        + left + "' and '" + right + "'.");
                return TenorType.UNKNOWN;

            case BPS_OP:
                if ((left.isNumeric() || left.isMoney()) && right.kind == TenorType.Kind.INT) {
                    return left.isMoney() ? left : TenorType.FLOAT;
                }
                addError(op.line, op.column, "operator '&' (BPS)",
                    "Basis point adjustment '&' requires (numeric rate or money) on left and 'int' basis points on right; found '"
                        + left + "' and '" + right + "'.");
                return TenorType.UNKNOWN;

            // Date shift operators (<<, >>)
            case DSHIFTLEFT_OP:
            case DSHIFTRIGHT_OP:
                if (left.kind == TenorType.Kind.DATE
                    && (right.kind == TenorType.Kind.INT || right.kind == TenorType.Kind.DURATION)) {
                    return TenorType.DATE;
                }
                addError(op.line, op.column, "temporal shift '" + op.text + "'",
                    "Temporal shift '" + op.text + "' requires 'date' on left and 'int' (or 'duration') on right; found '"
                        + left + "' and '" + right + "'.");
                return TenorType.UNKNOWN;

            // Standard arithmetic operators
            case PLUS_OP:
                if (left.isNumeric() && right.isNumeric()) {
                    return (left.kind == TenorType.Kind.FLOAT || right.kind == TenorType.Kind.FLOAT)
                        ? TenorType.FLOAT : TenorType.INT;
                }
                if (left.kind == TenorType.Kind.STRING && right.kind == TenorType.Kind.STRING) {
                    return TenorType.STRING;
                }
                if (left.kind == TenorType.Kind.LIST && right.kind == TenorType.Kind.LIST) {
                    return TenorType.LIST;
                }
                if (left.isMoney() && right.isMoney()) {
                    return checkSameCurrency(left, right, op);
                }
                addError(op.line, op.column, "operator '+'",
                    "Incompatible operand types for '+': '" + left + "' and '" + right + "'.");
                return TenorType.UNKNOWN;

            case MINUS_OP:
                if (left.isNumeric() && right.isNumeric()) {
                    return (left.kind == TenorType.Kind.FLOAT || right.kind == TenorType.Kind.FLOAT)
                        ? TenorType.FLOAT : TenorType.INT;
                }
                if (left.isMoney() && right.isMoney()) {
                    return checkSameCurrency(left, right, op);
                }
                addError(op.line, op.column, "operator '-'",
                    "Incompatible operand types for '-': '" + left + "' and '" + right + "'.");
                return TenorType.UNKNOWN;

            case MULTIPLY_OP:
                if (left.isNumeric() && right.isNumeric()) {
                    return (left.kind == TenorType.Kind.FLOAT || right.kind == TenorType.Kind.FLOAT)
                        ? TenorType.FLOAT : TenorType.INT;
                }
                if (left.isMoney() && right.isNumeric()) return left;
                if (left.isNumeric() && right.isMoney()) return right;
                addError(op.line, op.column, "operator '*'",
                    "Incompatible operand types for '*': '" + left + "' and '" + right + "'.");
                return TenorType.UNKNOWN;

            case DIVIDE_OP:
                if (left.isNumeric() && right.isNumeric()) return TenorType.FLOAT;
                if (left.isMoney() && right.isNumeric()) return left;
                if (left.isMoney() && right.isMoney()) {
                    checkSameCurrency(left, right, op);
                    return TenorType.FLOAT; // dividing two money values produces a float ratio
                }
                addError(op.line, op.column, "operator '/'",
                    "Incompatible operand types for '/': '" + left + "' and '" + right + "'.");
                return TenorType.UNKNOWN;

            case FLRDIV_OP:
            case MODULO_OP:
            case POWER_OP:
                if (left.isNumeric() && right.isNumeric()) {
                    if (op.type == TenorLexer.TokenType.FLRDIV_OP) {
                        return (left.kind == TenorType.Kind.INT && right.kind == TenorType.Kind.INT)
                            ? TenorType.INT : TenorType.FLOAT;
                    }
                    return (left.kind == TenorType.Kind.FLOAT || right.kind == TenorType.Kind.FLOAT)
                        ? TenorType.FLOAT : TenorType.INT;
                }
                addError(op.line, op.column, "operator '" + op.text + "'",
                    "Operator '" + op.text + "' requires numeric operands, found '" + left + "' and '" + right + "'.");
                return TenorType.UNKNOWN;

            // Comparison operators
            case LESS_THAN_OP:
            case GREATER_THAN_OP:
            case LESSTHAN_OR_EQUAL_OP:
            case GREATERTHAN_OR_EQUAL_OP:
                if (left.isNumeric() && right.isNumeric()) return TenorType.BOOL;
                if (left.isMoney() && right.isMoney()) {
                    checkSameCurrency(left, right, op);
                    return TenorType.BOOL;
                }
                if (left.kind == right.kind
                    && (left.kind == TenorType.Kind.DATE || left.kind == TenorType.Kind.DURATION || left.kind == TenorType.Kind.STRING)) {
                    return TenorType.BOOL;
                }
                addError(op.line, op.column, "comparison '" + op.text + "'",
                    "Cannot compare '" + left + "' and '" + right + "' with '" + op.text + "'.");
                return TenorType.BOOL;

            case EQUALS_OP:
            case NOT_EQUALS_OP:
                if (left.isMoney() && right.isMoney()) {
                    checkSameCurrency(left, right, op);
                }
                return TenorType.BOOL;

            // Logical operators
            case AND_OP:
            case OR_OP:
                return TenorType.BOOL;

            default:
                return TenorType.UNKNOWN;
        }
    }

    private TenorType checkSameCurrency(TenorType left, TenorType right, Token op) {
        if (left.extraName != null && right.extraName != null && !left.extraName.equals(right.extraName)) {
            addError(op.line, op.column, "currency safety",
                "Cross-currency operation '" + op.text + "' prohibited between '" + left + "' and '" + right + "'.");
            return TenorType.UNKNOWN;
        }
        return left.extraName != null ? left : right;
    }

    private TenorType checkCall(TenorAST.CallExpr call) {
        // Method call on an object (like entity.validate())
        if (call.target instanceof TenorAST.MemberExpr) {
            TenorAST.MemberExpr mem = (TenorAST.MemberExpr) call.target;
            TenorType objType = checkExpression(mem.object);
            String memberName = mem.member.text;

            if (memberName.equals("validate")) {
                if (!call.args.isEmpty()) {
                    addError(call.line, call.column, ".validate()",
                        "'.validate()' expects 0 arguments, found " + call.args.size() + ".");
                }
                if (!objType.isAnyOrUnknown()
                    && objType.kind != TenorType.Kind.ENTITY_INSTANCE
                    && objType.kind != TenorType.Kind.LINK_INSTANCE) {
                    addError(mem.member.line, mem.member.column, ".validate()",
                        "'.validate()' can only be called on an entity or link instance, found '" + objType + "'.");
                }
                return TenorType.BOOL;
            }

            // Other method calls (module functions or string methods)
            for (TenorAST.Arg arg : call.args) {
                checkExpression(arg.value);
            }
            if (objType.kind == TenorType.Kind.STRING && (memberName.equals("upper") || memberName.equals("lower") || memberName.equals("strip"))) {
                return TenorType.STRING;
            }
            return TenorType.ANY;
        }

        // Direct call to entity/link constructor, user function, or built-in function
        if (call.target instanceof TenorAST.IdentifierExpr) {
            String targetName = ((TenorAST.IdentifierExpr) call.target).name.text;

            // Entity or link constructor
            if (entityDefs.containsKey(targetName)) {
                return checkEntityOrLinkCall(entityDefs.get(targetName), call);
            }
            if (linkDefs.containsKey(targetName)) {
                return checkEntityOrLinkCall(linkDefs.get(targetName), call);
            }

            // User-defined function
            if (functions.containsKey(targetName)) {
                FunctionInfo info = functions.get(targetName);
                List<TenorType> argTypes = new ArrayList<>();
                for (TenorAST.Arg arg : call.args) {
                    argTypes.add(checkExpression(arg.value));
                }
                if (call.args.size() != info.paramNames.size()) {
                    addError(call.line, call.column, "call " + targetName + "()",
                        "Function '" + targetName + "' expects " + info.paramNames.size()
                            + " argument(s), got " + call.args.size() + ".");
                } else {
                    for (int i = 0; i < argTypes.size(); i++) {
                        TenorType expected = info.paramTypes.get(i);
                        TenorType actual = argTypes.get(i);
                        if (!actual.canAssignTo(expected)) {
                            addError(call.args.get(i).value.line, call.args.get(i).value.column, "call " + targetName + "()",
                                "Argument " + (i + 1) + " ('" + info.paramNames.get(i) + "') expects '"
                                    + expected + "', got '" + actual + "'.");
                        }
                    }
                }
                return info.returnType != null ? info.returnType : TenorType.ANY;
            }

            // Built-in functions
            if (BUILTIN_FUNCTIONS.contains(targetName)) {
                return checkBuiltinCall(targetName, call);
            }

            // Imported function or variable holding a callable
            SymbolEntry sym = currentScope.find(targetName);
            if (sym != null) {
                for (TenorAST.Arg arg : call.args) {
                    checkExpression(arg.value);
                }
                if (sym.type.kind == TenorType.Kind.FUNCTION || sym.type.kind == TenorType.Kind.ANY) {
                    return TenorType.ANY;
                }
                addError(call.line, call.column, "call",
                    "Identifier '" + targetName + "' of type '" + sym.type + "' is not callable.");
                return TenorType.UNKNOWN;
            }

            for (TenorAST.Arg arg : call.args) {
                checkExpression(arg.value);
            }
            addError(call.line, call.column, "call",
                "Call to undeclared function, entity, or link '" + targetName + "'.");
            return TenorType.UNKNOWN;
        }

        // Other callable expressions
        checkExpression(call.target);
        for (TenorAST.Arg arg : call.args) {
            checkExpression(arg.value);
        }
        return TenorType.ANY;
    }

    private TenorType checkEntityOrLinkCall(EntityOrLinkDef def, TenorAST.CallExpr call) {
        String section = (def.isLink ? "link " : "entity ") + def.name + "()";
        Set<String> filledFields = new HashSet<>();
        List<FieldInfo> fieldList = new ArrayList<>(def.fields.values());
        int posIndex = 0;

        for (TenorAST.Arg arg : call.args) {
            TenorType argType = checkExpression(arg.value);
            if (arg.argName != null) {
                String fieldName = arg.argName.text;
                FieldInfo field = def.fields.get(fieldName);
                if (field == null) {
                    addError(arg.argName.line, arg.argName.column, section,
                        "Unknown attribute '" + fieldName + "' for " + (def.isLink ? "link" : "entity") + " '" + def.name + "'.");
                    continue;
                }
                if (!filledFields.add(fieldName)) {
                    addError(arg.argName.line, arg.argName.column, section,
                        "Duplicate attribute '" + fieldName + "' in instantiation of '" + def.name + "'.");
                    continue;
                }
                if (!argType.canAssignTo(field.type)) {
                    addError(arg.value.line, arg.value.column, section,
                        "Attribute '" + fieldName + "' expects '" + field.type + "', got '" + argType + "'.");
                }
            } else {
                if (posIndex >= fieldList.size()) {
                    addError(arg.value.line, arg.value.column, section,
                        "Too many arguments for '" + def.name + "' (expected at most " + fieldList.size() + ").");
                    continue;
                }
                FieldInfo field = fieldList.get(posIndex++);
                filledFields.add(field.name);
                if (!argType.canAssignTo(field.type)) {
                    addError(arg.value.line, arg.value.column, section,
                        "Attribute '" + field.name + "' expects '" + field.type + "', got '" + argType + "'.");
                }
            }
        }

        for (FieldInfo field : def.fields.values()) {
            if (!field.hasDefault && !filledFields.contains(field.name)) {
                addError(call.line, call.column, section,
                    "Missing required attribute '" + field.name + ": " + field.type + "' in '" + def.name + "(...)'.");
            }
        }

        return def.isLink ? TenorType.linkInstance(def.name) : TenorType.entityInstance(def.name);
    }

    private TenorType checkBuiltinCall(String name, TenorAST.CallExpr call) {
        List<TenorType> argTypes = new ArrayList<>();
        for (TenorAST.Arg arg : call.args) {
            argTypes.add(checkExpression(arg.value));
        }

        switch (name) {
            case "range":
                if (argTypes.isEmpty() || argTypes.size() > 3) {
                    addError(call.line, call.column, "range()",
                        "'range()' expects 1 to 3 integer arguments, got " + argTypes.size() + ".");
                }
                for (int i = 0; i < argTypes.size(); i++) {
                    if (!argTypes.get(i).isAnyOrUnknown() && argTypes.get(i).kind != TenorType.Kind.INT) {
                        addError(call.args.get(i).value.line, call.args.get(i).value.column, "range()",
                            "Argument " + (i + 1) + " of 'range()' must be 'int', got '" + argTypes.get(i) + "'.");
                    }
                }
                return TenorType.LIST;
            case "len":
                if (argTypes.size() != 1) {
                    addError(call.line, call.column, "len()", "'len()' expects 1 argument, got " + argTypes.size() + ".");
                }
                return TenorType.INT;
            case "int": return TenorType.INT;
            case "float": return TenorType.FLOAT;
            case "bool": return TenorType.BOOL;
            case "string":
            case "str": return TenorType.STRING;
            case "list": return TenorType.LIST;
            case "dict": return TenorType.DICT;
            case "input": return TenorType.STRING;
            case "print": return TenorType.NONE;
            default: return TenorType.ANY;
        }
    }

    private TenorType checkMemberAccess(TenorAST.MemberExpr mem) {
        TenorType objType = checkExpression(mem.object);
        String memberName = mem.member.text;

        if (memberName.equals("outgoing_links") || memberName.equals("incoming_links")) {
            if (!objType.isAnyOrUnknown() && objType.kind != TenorType.Kind.ENTITY_INSTANCE) {
                addError(mem.member.line, mem.member.column, "." + memberName,
                    "'." + memberName + "' is only valid on an entity instance, found '" + objType + "'.");
                return TenorType.UNKNOWN;
            }
            return TenorType.LIST;
        }

        if (memberName.equals("validate")) {
            if (!objType.isAnyOrUnknown()
                && objType.kind != TenorType.Kind.ENTITY_INSTANCE
                && objType.kind != TenorType.Kind.LINK_INSTANCE) {
                addError(mem.member.line, mem.member.column, ".validate",
                    "'.validate' is only valid on an entity or link instance, found '" + objType + "'.");
            }
            return TenorType.FUNCTION;
        }

        if (objType.kind == TenorType.Kind.ENTITY_INSTANCE) {
            EntityOrLinkDef def = entityDefs.get(objType.extraName);
            if (def != null) {
                FieldInfo field = def.fields.get(memberName);
                if (field == null) {
                    addError(mem.member.line, mem.member.column, "member access",
                        "Entity '" + def.name + "' has no attribute '" + memberName + "'.");
                    return TenorType.UNKNOWN;
                }
                return field.type;
            }
        }

        if (objType.kind == TenorType.Kind.LINK_INSTANCE) {
            EntityOrLinkDef def = linkDefs.get(objType.extraName);
            if (def != null) {
                FieldInfo field = def.fields.get(memberName);
                if (field == null) {
                    addError(mem.member.line, mem.member.column, "member access",
                        "Link '" + def.name + "' has no attribute '" + memberName + "'.");
                    return TenorType.UNKNOWN;
                }
                return field.type;
            }
        }

        if (objType.kind == TenorType.Kind.MODULE || objType.isAnyOrUnknown()) {
            return TenorType.ANY;
        }

        return TenorType.ANY;
    }

    private TenorType checkIndexing(TenorAST.IndexExpr idx) {
        TenorType objType = checkExpression(idx.object);
        TenorType indexType = checkExpression(idx.index);

        if (!objType.isAnyOrUnknown()
            && objType.kind != TenorType.Kind.LIST
            && objType.kind != TenorType.Kind.DICT
            && objType.kind != TenorType.Kind.STRING) {
            addError(idx.line, idx.column, "indexing",
                "Cannot index into value of type '" + objType + "'.");
            return TenorType.UNKNOWN;
        }
        if ((objType.kind == TenorType.Kind.LIST || objType.kind == TenorType.Kind.STRING)
            && !indexType.isAnyOrUnknown() && indexType.kind != TenorType.Kind.INT) {
            addError(idx.index.line, idx.index.column, "indexing",
                "Index for '" + objType + "' must be 'int', found '" + indexType + "'.");
        }
        return objType.kind == TenorType.Kind.STRING ? TenorType.STRING : TenorType.ANY;
    }

    // [Helpers]: Type lookup, condition checks, and error/warning recording
    private TenorType getTypeFromToken(Token typeTok) {
        TenorType basicType = TenorType.fromTypeName(typeTok.text);
        if (basicType.kind != TenorType.Kind.UNKNOWN) return basicType;
        if (entityDefs.containsKey(typeTok.text)) return TenorType.entityInstance(typeTok.text);
        if (linkDefs.containsKey(typeTok.text)) return TenorType.linkInstance(typeTok.text);
        return TenorType.UNKNOWN;
    }

    private void checkConditionType(TenorType condType, TenorAST.Expr expr, String section) {
        if (condType.isAnyOrUnknown() || condType.kind == TenorType.Kind.BOOL) {
            return;
        }
        if (condType.kind == TenorType.Kind.ENTITY_INSTANCE
            || condType.kind == TenorType.Kind.LINK_INSTANCE
            || condType.kind == TenorType.Kind.NONE) {
            addError(expr.line, expr.column, section + " condition",
                "Condition in '" + section + "' should evaluate to 'bool', found '" + condType + "'.");
        }
    }

    private boolean isZeroLiteral(TenorAST.Expr expr) {
        if (expr instanceof TenorAST.LiteralExpr) {
            TenorAST.LiteralExpr lit = (TenorAST.LiteralExpr) expr;
            if (lit.kind == TenorAST.LiteralKind.INT || lit.kind == TenorAST.LiteralKind.FLOAT || lit.kind == TenorAST.LiteralKind.MONEY) {
                try {
                    return Double.parseDouble(lit.text.replace("_", "")) == 0.0;
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return false;
    }

    private void addSymbol(
        String name,
        String kind,
        TenorType type,
        int line,
        int column,
        boolean hasFixedType,
        String sourceName,
        String notes
    ) {
        SymbolEntry sym = new SymbolEntry(
            name, kind, type, currentScope.name, line, column, hasFixedType, sourceName, notes
        );
        currentScope.add(sym);
        allSymbols.add(sym);
    }

    private void addError(int line, int column, String section, String message) {
        errors.add(new SemanticIssue(IssueLevel.ERROR, line, column, section, message));
    }

    private void addWarning(int line, int column, String section, String message) {
        warnings.add(new SemanticIssue(IssueLevel.WARNING, line, column, section, message));
    }
}
