import java.util.HashMap;
import java.util.Map;

public class TenorLexer {
    public enum TokenType {
        // Data Types
        INT_DT, FLOAT_DT, BOOL_DT, STRING_DT, LIST_DT, DICT_DT, MONEY_DT, DURATION_DT, DATE_DT,
        // Assignment Operators
        ASSIGN_OP, ADD_ASSIGN_OP, SUB_ASSIGN_OP, MUL_ASSIGN_OP, DIV_ASSIGN_OP, FLRDIV_ASSIGN_OP, MOD_ASSIGN_OP, EXP_ASSIGN_OP, UNION_ASSIGN_OP, STEPUP_ASSIGN_OP,
        STEPDOWN_ASSIGN_OP, BPS_ASSIGN_OP, DSHIFTLEFT_ASSIGN_OP, DSHIFTRIGHT_ASSIGN_OP,
        // Arithmetic Operators
        PLUS_OP, MINUS_OP, MULTIPLY_OP, DIVIDE_OP, FLRDIV_OP, MODULO_OP, POWER_OP, BPS_OP, STEPUP_OP, STEPDOWN_OP,
        // Temporal Operators
        DSHIFTLEFT_OP, DSHIFTRIGHT_OP,
        // Unary Operators
        INCREMENT_OP, DECREMENT_OP,
        // Logical Operators
        AND_OP, OR_OP, NOT_OP,
        // Relational Operators
        EQUALS_OP, NOT_EQUALS_OP, LESS_THAN_OP, GREATER_THAN_OP, LESSTHAN_OR_EQUAL_OP, GREATERTHAN_OR_EQUAL_OP,
        // Binding Operator
        BIND_OP,
        // Keywords and Currency
        MATCH_KW, CASE_KW, FROM_KW, TO_KW, F_KW, CURRENCY_LITERAL,
        // Reserved Words
        ENTITY_RW, LINK_RW, DEF_RW, LET_RW, IF_RW, ELIF_RW, ELSE_RW, FOR_RW, IN_RW, WHILE_RW, RETURN_RW, POLICY_RW, MANIFEST_RW, SOURCE_RW, TRACE_RW, TRY_RW, EXCEPT_RW,
        FINALLY_RW, RAISE_RW, BREAK_RW, CONTINUE_RW, PASS_RW, WITH_RW, YIELD_RW, LAMBDA_RW, IMPORT_RW, AS_RW, DEL_RW, ASSERT_RW, GLOBAL_RW, NONLOCAL_RW, VALIDATE_RW,
        OUTGOING_LINKS_RW, INCOMING_LINKS_RW, PRINT_RW, INPUT_RW,
        // Delimiters
        LPARENTHESIS_DLM, RPARENTHESIS_DLM, LBRACKET_DLM, RBRACKET_DLM, LBRACE_DLM, RBRACE_DLM, COMMA_DLM, COLON_DLM, SEMICOLON_DLM, DOT_DLM, QUOTATION_DLM,
        // Literals and Identifiers
        IDENTIFIER, INT_LITERAL, FLOAT_LITERAL, BOOL_LITERAL, STRING_LITERAL,
        // Special Tokens
        COMMENT, WILDCARD, INVALID_TOKEN
    }

    private static final Map<String, TokenType> TOKEN_MAP = new HashMap<>();

    static {
        // Data Types
        TOKEN_MAP.put("int", TokenType.INT_DT);
        TOKEN_MAP.put("float", TokenType.FLOAT_DT);
        TOKEN_MAP.put("bool", TokenType.BOOL_DT);
        TOKEN_MAP.put("string", TokenType.STRING_DT);
        TOKEN_MAP.put("list", TokenType.LIST_DT);
        TOKEN_MAP.put("dict", TokenType.DICT_DT);
        TOKEN_MAP.put("money", TokenType.MONEY_DT);
        TOKEN_MAP.put("duration", TokenType.DURATION_DT);
        TOKEN_MAP.put("date", TokenType.DATE_DT);
        // Logical Operators
        TOKEN_MAP.put("and", TokenType.AND_OP);
        TOKEN_MAP.put("or", TokenType.OR_OP);
        TOKEN_MAP.put("not", TokenType.NOT_OP);
        // Reserved Words
        TOKEN_MAP.put("entity", TokenType.ENTITY_RW);
        TOKEN_MAP.put("link", TokenType.LINK_RW);
        TOKEN_MAP.put("def", TokenType.DEF_RW);
        TOKEN_MAP.put("let", TokenType.LET_RW);
        TOKEN_MAP.put("if", TokenType.IF_RW);
        TOKEN_MAP.put("elif", TokenType.ELIF_RW);
        TOKEN_MAP.put("else", TokenType.ELSE_RW);
        TOKEN_MAP.put("for", TokenType.FOR_RW);
        TOKEN_MAP.put("in", TokenType.IN_RW);
        TOKEN_MAP.put("while", TokenType.WHILE_RW);
        TOKEN_MAP.put("return", TokenType.RETURN_RW);
        TOKEN_MAP.put("policy", TokenType.POLICY_RW);
        TOKEN_MAP.put("manifest", TokenType.MANIFEST_RW);
        TOKEN_MAP.put("source", TokenType.SOURCE_RW);
        TOKEN_MAP.put("trace", TokenType.TRACE_RW);
        TOKEN_MAP.put("try", TokenType.TRY_RW);
        TOKEN_MAP.put("except", TokenType.EXCEPT_RW);
        TOKEN_MAP.put("finally", TokenType.FINALLY_RW);
        TOKEN_MAP.put("raise", TokenType.RAISE_RW);
        TOKEN_MAP.put("break", TokenType.BREAK_RW);
        TOKEN_MAP.put("continue", TokenType.CONTINUE_RW);
        TOKEN_MAP.put("pass", TokenType.PASS_RW);
        TOKEN_MAP.put("with", TokenType.WITH_RW);
        TOKEN_MAP.put("yield", TokenType.YIELD_RW);
        TOKEN_MAP.put("lambda", TokenType.LAMBDA_RW);
        TOKEN_MAP.put("import", TokenType.IMPORT_RW);
        TOKEN_MAP.put("as", TokenType.AS_RW);
        TOKEN_MAP.put("del", TokenType.DEL_RW);
        TOKEN_MAP.put("assert", TokenType.ASSERT_RW);
        TOKEN_MAP.put("global", TokenType.GLOBAL_RW);
        TOKEN_MAP.put("nonlocal", TokenType.NONLOCAL_RW);
        TOKEN_MAP.put("validate", TokenType.VALIDATE_RW);
        TOKEN_MAP.put("outgoing_links", TokenType.OUTGOING_LINKS_RW);
        TOKEN_MAP.put("incoming_links", TokenType.INCOMING_LINKS_RW);
        TOKEN_MAP.put("print", TokenType.PRINT_RW);
        TOKEN_MAP.put("input", TokenType.INPUT_RW);
        // Boolean Literals
        TOKEN_MAP.put("True", TokenType.BOOL_LITERAL);
        TOKEN_MAP.put("False", TokenType.BOOL_LITERAL);
        TOKEN_MAP.put("true", TokenType.BOOL_LITERAL);
        TOKEN_MAP.put("false", TokenType.BOOL_LITERAL);
        // Keywords
        TOKEN_MAP.put("match", TokenType.MATCH_KW);
        TOKEN_MAP.put("case", TokenType.CASE_KW);
        TOKEN_MAP.put("from", TokenType.FROM_KW);
        TOKEN_MAP.put("to", TokenType.TO_KW);
        // Assignment Operators
        TOKEN_MAP.put("=", TokenType.ASSIGN_OP);
        TOKEN_MAP.put("+=", TokenType.ADD_ASSIGN_OP);
        TOKEN_MAP.put("-=", TokenType.SUB_ASSIGN_OP);
        TOKEN_MAP.put("*=", TokenType.MUL_ASSIGN_OP);
        TOKEN_MAP.put("/=", TokenType.DIV_ASSIGN_OP);
        TOKEN_MAP.put("//=", TokenType.FLRDIV_ASSIGN_OP);
        TOKEN_MAP.put("%=", TokenType.MOD_ASSIGN_OP);
        TOKEN_MAP.put("**=", TokenType.EXP_ASSIGN_OP);
        TOKEN_MAP.put("^=", TokenType.STEPUP_ASSIGN_OP);
        TOKEN_MAP.put("~=", TokenType.STEPDOWN_ASSIGN_OP);
        TOKEN_MAP.put("&=", TokenType.BPS_ASSIGN_OP);
        TOKEN_MAP.put("|=", TokenType.UNION_ASSIGN_OP);
        TOKEN_MAP.put("<<=", TokenType.DSHIFTLEFT_ASSIGN_OP);
        TOKEN_MAP.put(">>=", TokenType.DSHIFTRIGHT_ASSIGN_OP);
        // Arithmetic Operators
        TOKEN_MAP.put("+", TokenType.PLUS_OP);
        TOKEN_MAP.put("-", TokenType.MINUS_OP);
        TOKEN_MAP.put("*", TokenType.MULTIPLY_OP);
        TOKEN_MAP.put("/", TokenType.DIVIDE_OP);
        TOKEN_MAP.put("//", TokenType.FLRDIV_OP);
        TOKEN_MAP.put("%", TokenType.MODULO_OP);
        TOKEN_MAP.put("**", TokenType.POWER_OP);
        TOKEN_MAP.put("&", TokenType.BPS_OP);
        TOKEN_MAP.put("^", TokenType.STEPUP_OP);
        TOKEN_MAP.put("~", TokenType.STEPDOWN_OP);
        // Unary Operators
        TOKEN_MAP.put("++", TokenType.INCREMENT_OP);
        TOKEN_MAP.put("--", TokenType.DECREMENT_OP);
        // Temporal Operators
        TOKEN_MAP.put("<<", TokenType.DSHIFTLEFT_OP);
        TOKEN_MAP.put(">>", TokenType.DSHIFTRIGHT_OP);
        // Relational Operators
        TOKEN_MAP.put("==", TokenType.EQUALS_OP);
        TOKEN_MAP.put("!=", TokenType.NOT_EQUALS_OP);
        TOKEN_MAP.put("<", TokenType.LESS_THAN_OP);
        TOKEN_MAP.put(">", TokenType.GREATER_THAN_OP);
        TOKEN_MAP.put("<=", TokenType.LESSTHAN_OR_EQUAL_OP);
        TOKEN_MAP.put(">=", TokenType.GREATERTHAN_OR_EQUAL_OP);
        // Binding Operator
        TOKEN_MAP.put("@", TokenType.BIND_OP);
        // Delimiters
        TOKEN_MAP.put("(", TokenType.LPARENTHESIS_DLM);
        TOKEN_MAP.put(")", TokenType.RPARENTHESIS_DLM);
        TOKEN_MAP.put("[", TokenType.LBRACKET_DLM);
        TOKEN_MAP.put("]", TokenType.RBRACKET_DLM);
        TOKEN_MAP.put("{", TokenType.LBRACE_DLM);
        TOKEN_MAP.put("}", TokenType.RBRACE_DLM);
        TOKEN_MAP.put(",", TokenType.COMMA_DLM);
        TOKEN_MAP.put(":", TokenType.COLON_DLM);
        TOKEN_MAP.put(".", TokenType.DOT_DLM);
        TOKEN_MAP.put(";", TokenType.SEMICOLON_DLM);

        // ISO 4217 Currency Codes
        String[] currencies = {
            "AED", "AFN", "ALL", "AMD", "ANG", "AOA", "ARS", "AUD", "AWG", "AZN", "BAM", "BBD", "BDT", "BGN", "BHD",
            "BIF", "BMD", "BND", "BOB", "BRL", "BSD", "BTN", "BWP", "BYN", "BZD", "CAD", "CDF", "CHF", "CLP", "CNY",
            "COP", "CRC", "CUP", "CVE", "CZK", "DJF", "DKK", "DOP", "DZD", "EGP", "ERN", "ETB", "EUR", "FJD", "FKP",
            "GBP", "GEL", "GHS", "GIP", "GMD", "GNF", "GTQ", "GYD", "HKD", "HNL", "HTG", "HUF", "IDR", "ILS", "INR",
            "IQD", "IRR", "ISK", "JMD", "JOD", "JPY", "KES", "KGS", "KHR", "KMF", "KPW", "KRW", "KWD", "KYD", "KZT",
            "LAK", "LBP", "LKR", "LRD", "LSL", "LYD", "MAD", "MDL", "MGA", "MKD", "MMK", "MNT", "MOP", "MRU", "MUR",
            "MVR", "MWK", "MXN", "MYR", "MZN", "NAD", "NGN", "NIO", "NOK", "NPR", "NZD", "OMR", "PAB", "PEN", "PGK",
            "PHP", "PKR", "PLN", "PYG", "QAR", "RON", "RSD", "RUB", "RWF", "SAR", "SBD", "SCR", "SDG", "SEK", "SGD",
            "SHP", "SLL", "SOS", "SRD", "SSP", "STN", "SYP", "SZL", "THB", "TJS", "TMT", "TND", "TOP", "TRY", "TTD",
            "TWD", "TZS", "UAH", "UGX", "USD", "UYU", "UZS", "VES", "VND", "VUV", "WST", "XAF", "XCD", "XOF", "XPF",
            "YER", "ZAR", "ZMW", "ZWL"
        };

        for (String c : currencies) {
            TOKEN_MAP.put(c, TokenType.CURRENCY_LITERAL);
        }
    }

    public static TokenType getTokenType(Lexeme lexeme) {
        if (lexeme == null || lexeme.type == null || lexeme.text == null || lexeme.text.isEmpty()) {
            return TokenType.INVALID_TOKEN;
        }

        switch (lexeme.type) {
            case "COMMENT":
                return TokenType.COMMENT;
            case "WILDCARD":
                return TokenType.WILDCARD;
            case "INT":
                return TokenType.INT_LITERAL;
            case "FLOAT":
                return TokenType.FLOAT_LITERAL;
            case "STRING":
                return TokenType.STRING_LITERAL;
            case "FSTRING_PREFIX":
                return TokenType.F_KW;
            case "DLM":
                return TokenType.QUOTATION_DLM;
            case "WORD":
                return TOKEN_MAP.getOrDefault(lexeme.text, TokenType.IDENTIFIER);
            case "OPERATOR":
                return TOKEN_MAP.getOrDefault(lexeme.text, TokenType.INVALID_TOKEN);
            default:
                return TokenType.INVALID_TOKEN;
        }
    }
}