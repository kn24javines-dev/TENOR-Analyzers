import java.util.List;

public class SyntaxTest {
    public static void main(String[] args) {
        String sampleCode =
            "import math\n" +
            "from datetime import date\n\n" +
            "let rate: float = 0.05\n" +
            "rate ^= 0.005\n\n" +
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
            "try:\n" +
            "    ratio = revenue / debt\n" +
            "except ZeroDivisionError:\n" +
            "    print(\"Error: Debt is zero.\")\n" +
            "finally:\n" +
            "    print(\"Done!\")\n";

        try {
            List<Token> tokens = TenorParser.tokenize(sampleCode);
            TenorParser parser = new TenorParser(tokens);
            boolean valid = parser.parseProgram();

            if (valid) {
                System.out.println("Syntax Analysis PASSED! (" + tokens.size() + " tokens verified)");
            } else {
                System.out.println("Syntax Analysis FAILED:");
                for (String err : parser.getErrors()) {
                    System.out.println("  - " + err);
                }
            }
        } catch (RuntimeException e) {
            System.out.println(e.getMessage());
        }
    }
}