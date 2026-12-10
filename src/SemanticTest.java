// [Semantic Test]: Runs sample TENOR programs through Lexical -> Syntax -> Semantic
public class SemanticTest {
    private static int passedCount = 0;
    private static int failedCount = 0;

    public static void main(String[] args) {
        System.out.println("=== TENOR Lexical -> Syntax -> Semantic Pipeline Tests ===\n");

        testValidBaselineFinancialModel();
        testValidControlFlowAndFunctions();
        testCrossCurrencyError();
        testBpsAndTemporalOperatorErrors();
        testEntityLinkGraphErrors();
        testScopeAndControlFlowErrors();
        testSyntaxAndLexicalStageSeparation();

        System.out.println("\n=== Summary: " + passedCount + " passed, " + failedCount + " failed ===");
        if (failedCount > 0) {
            System.exit(1);
        }
    }

    private static void testValidBaselineFinancialModel() {
        String code =
            "entity Bank:\n" +
            "    capital: money\n" +
            "    reserves: money\n\n" +
            "entity Firm:\n" +
            "    valuation: money\n\n" +
            "link Loan:\n" +
            "    principal: money\n" +
            "    interest_rate: float\n" +
            "    term: duration\n" +
            "    settlement_date: date\n\n" +
            "let bdo = Bank(capital = 450_000_000_000 PHP, reserves = 90_000_000_000 PHP)\n" +
            "let bpi = Bank(capital = 350_000_000_000 PHP, reserves = 70_000_000_000 PHP)\n" +
            "let ayala = Firm(valuation = 950_000_000_000 PHP)\n\n" +
            "benchmark_rate = 0.045 @source(\"BSP Reference Rate DB\")\n" +
            "adjusted_bdo_rate = benchmark_rate ^ 0.005\n" +
            "spread_rate = benchmark_rate & 25\n\n" +
            "let settle_date = 06-15-2026\n" +
            "settle_date >>= 2\n\n" +
            "let loan_bdo_ayala: Loan link from bdo to ayala = Loan(\n" +
            "    principal = 1_000_000_000 PHP,\n" +
            "    interest_rate = adjusted_bdo_rate,\n" +
            "    term = 5y,\n" +
            "    settlement_date = settle_date\n" +
            ")\n\n" +
            "settle_date <<= 2\n" +
            "let loan_bpi_ayala: Loan link from bpi to ayala = Loan(\n" +
            "    principal = 500_000_000 PHP,\n" +
            "    interest_rate = 0.060,\n" +
            "    term = 3y,\n" +
            "    settlement_date = settle_date\n" +
            ")\n\n" +
            "let total_exposure = loan_bdo_ayala.principal + loan_bpi_ayala.principal @source(\"Loan Ledger\")\n" +
            "@policy: \"Verify total institutional loan exposure against capital reserves.\"\n\n" +
            "print(\"bdo.validate():\", bdo.validate())\n" +
            "print(\"bdo.outgoing_links:\", bdo.outgoing_links)\n" +
            "print(\"ayala.incoming_links:\", ayala.incoming_links)\n" +
            "trace(total_exposure)\n" +
            "manifest\n";

        TenorPipeline.PipelineResult res = TenorPipeline.run(code);
        boolean ok = res.isPassed()
            && res.semanticResult.entities.size() == 2
            && res.semanticResult.links.size() == 1
            && res.semanticResult.linkConnections.size() == 2
            && res.semanticResult.policies.size() == 1
            && res.semanticResult.sourceBindings.size() == 2
            && res.semanticResult.warnings.isEmpty();

        report("Valid TENOR Baseline Financial Model (BDO/BPI/Ayala)", ok, res);
    }

    private static void testValidControlFlowAndFunctions() {
        String code =
            "import math\n" +
            "from datetime import date\n\n" +
            "let rate: float = 0.05\n" +
            "rate ^= 0.005\n" +
            "rate &= 25\n\n" +
            "if rate > 0.05:\n" +
            "    print(rate)\n" +
            "else:\n" +
            "    pass\n\n" +
            "match rate:\n" +
            "    case 0.055:\n" +
            "        print(\"Matched\")\n" +
            "    case _:\n" +
            "        pass\n\n" +
            "for yr in range(0, 5):\n" +
            "    print(yr)\n\n" +
            "def get_spread(r: float) -> float:\n" +
            "    return r + 0.0025\n\n" +
            "let final_rate: float = get_spread(rate)\n" +
            "let revenue = 10_000 PHP\n" +
            "let debt = 2_000 PHP\n" +
            "try:\n" +
            "    ratio = revenue / debt\n" +
            "except ZeroDivisionError:\n" +
            "    print(\"Error: Debt is zero.\")\n" +
            "finally:\n" +
            "    print(\"Done!\")\n";

        TenorPipeline.PipelineResult res = TenorPipeline.run(code);
        report("Valid Control Flow, Functions & Exception Handling", res.isPassed(), res);
    }

    private static void testCrossCurrencyError() {
        String code =
            "let usd_bal = 100_000 USD\n" +
            "let php_bal = 50_000 PHP\n" +
            "let mixed = usd_bal + php_bal\n";

        TenorPipeline.PipelineResult res = TenorPipeline.run(code);
        boolean ok = res.failedStage == TenorPipeline.Stage.SEMANTIC
            && hasErrorContaining(res, "Cross-currency");
        report("Cross-Currency Money Arithmetic Rejected", ok, res);
    }

    private static void testBpsAndTemporalOperatorErrors() {
        String code =
            "let rate: float = 0.05\n" +
            "let bad_bps = rate & 2.5\n" +
            "let count: int = 10\n" +
            "let bad_shift = count >> 2\n" +
            "let bad_date = 13-45-2026\n" +
            "let bad_dur = 5w\n";

        TenorPipeline.PipelineResult res = TenorPipeline.run(code);
        boolean ok = res.failedStage == TenorPipeline.Stage.SEMANTIC
            && hasErrorContaining(res, "Basis point")
            && hasErrorContaining(res, "Temporal shift")
            && hasErrorContaining(res, "Invalid month")
            && hasErrorContaining(res, "Invalid duration unit");
        report("BPS, Temporal Shift, Date & Duration Semantic Checks", ok, res);
    }

    private static void testEntityLinkGraphErrors() {
        String code =
            "entity Bank:\n" +
            "    capital: money\n\n" +
            "link Loan:\n" +
            "    principal: money\n\n" +
            "let bdo = Bank(capital = 100_000 PHP, extra_field = 5)\n" +
            "let not_an_entity = 500\n" +
            "let bad_link: Loan link from bdo to not_an_entity = Loan()\n" +
            "print(not_an_entity.outgoing_links)\n" +
            "print(not_an_entity.validate())\n";

        TenorPipeline.PipelineResult res = TenorPipeline.run(code);
        boolean ok = res.failedStage == TenorPipeline.Stage.SEMANTIC
            && hasErrorContaining(res, "Unknown attribute 'extra_field'")
            && hasErrorContaining(res, "must be an entity instance")
            && hasErrorContaining(res, "Missing required attribute 'principal")
            && hasErrorContaining(res, ".outgoing_links")
            && hasErrorContaining(res, ".validate()");
        report("Entity/Link Instantiation, Graph Endpoints & Built-in Member Checks", ok, res);
    }

    private static void testScopeAndControlFlowErrors() {
        String code =
            "let x: int = 10\n" +
            "let x: int = 20\n" +
            "let y = unknown_var + 1\n" +
            "break\n" +
            "return 5\n" +
            "def f(a: int) -> int:\n" +
            "    return \"wrong\"\n" +
            "let z = f(1, 2)\n";

        TenorPipeline.PipelineResult res = TenorPipeline.run(code);
        boolean ok = res.failedStage == TenorPipeline.Stage.SEMANTIC
            && hasErrorContaining(res, "Redeclaration of 'x'")
            && hasErrorContaining(res, "Undeclared identifier 'unknown_var'")
            && hasErrorContaining(res, "'break'")
            && hasErrorContaining(res, "'return'")
            && hasErrorContaining(res, "Return type mismatch")
            && hasErrorContaining(res, "expects 1 argument");
        report("Scope, Redeclaration, Loop/Return Context & Function Checks", ok, res);
    }

    private static void testSyntaxAndLexicalStageSeparation() {
        TenorPipeline.PipelineResult lexRes = TenorPipeline.run("let x = 100 $ 5\n");
        boolean lexOk = lexRes.failedStage == TenorPipeline.Stage.LEXICAL
            && lexRes.hasLexicalErrors()
            && !lexRes.hasSyntaxErrors()
            && lexRes.semanticResult == null;

        TenorPipeline.PipelineResult synRes = TenorPipeline.run("let = 100\n");
        boolean synOk = synRes.failedStage == TenorPipeline.Stage.SYNTAX
            && !synRes.hasLexicalErrors()
            && synRes.hasSyntaxErrors()
            && synRes.semanticResult == null;

        report("Lexical / Syntax / Semantic Stage Separation", lexOk && synOk, synRes);
    }

    private static boolean hasErrorContaining(TenorPipeline.PipelineResult res, String text) {
        if (res.semanticResult == null) return false;
        for (TenorSemanticAnalyzer.SemanticIssue issue : res.semanticResult.errors) {
            if (issue.toString().contains(text)) return true;
        }
        return false;
    }

    private static void report(String name, boolean ok, TenorPipeline.PipelineResult res) {
        if (ok) {
            passedCount++;
            System.out.println("[PASS] " + name);
        } else {
            failedCount++;
            System.out.println("[FAIL] " + name + " (failedStage=" + res.failedStage + ")");
            for (String e : res.lexicalErrors) System.out.println("  LEX: " + e);
            for (String e : res.syntaxErrors) System.out.println("  SYN: " + e);
            if (res.semanticResult != null) {
                for (TenorSemanticAnalyzer.SemanticIssue issue : res.semanticResult.errors) {
                    System.out.println("  SEM-ERR: " + issue);
                }
                for (TenorSemanticAnalyzer.SemanticIssue issue : res.semanticResult.warnings) {
                    System.out.println("  SEM-WARN: " + issue);
                }
            }
        }
    }
}
