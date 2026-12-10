import java.awt.*;
import java.awt.event.*;
import java.io.*;
import java.nio.file.*;
import javax.swing.*;
import javax.swing.border.*;
import javax.swing.filechooser.*;
import javax.swing.table.*;

public class SemanticUI extends JFrame {
    private final JTextArea inputArea;
    private final JTextArea semanticOutputArea;
    private final JLabel statusLabel;
    private final DefaultTableModel tableModel;

    private static final Color COLOR_BG_YELLOW = new Color(0xFF, 0xF2, 0xC6);
    private static final Color COLOR_GREEN = new Color(0x8D, 0xBC, 0x72);
    private static final Color COLOR_PASS_DARK = new Color(0x2E, 0x7D, 0x32);
    private static final Color COLOR_ERROR_RED = new Color(0xC6, 0x28, 0x28);
    private static final Color COLOR_WARN_ORANGE = new Color(0xB4, 0x53, 0x09);
    private static final Color COLOR_LOAD_YELLOW = new Color(0xFF, 0xE4, 0x8A);
    private static final Color COLOR_CLEAR_RED = new Color(0xFF, 0x9B, 0x94);
    private static final Color COLOR_TEXT_DARK = new Color(60, 60, 60);
    private static final Color COLOR_PLACEHOLDER = new Color(130, 130, 130);
    private static final Color COLOR_TABLE_BG = new Color(245, 245, 245);
    private static final String FONT_FAMILY = "SansSerif";

    private static final String PLACEHOLDER_TEXT = "Type a TENOR block of code here or load a .tnr file.";

    public SemanticUI() {
        setTitle("TENOR Semantic Analyzer");
        setSize(1300, 780);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout(15, 15));
        getContentPane().setBackground(COLOR_BG_YELLOW);

        // [UI/Header]: Logo and title bar matching LexicalUI and SyntaxUI
        JPanel headerPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 20, 20));
        headerPanel.setBackground(COLOR_BG_YELLOW);
        headerPanel.setBorder(new EmptyBorder(5, 10, 5, 10));

        JLabel logoLabel = new JLabel();
        File logoFile = new File("logo.png");
        if (logoFile.exists()) {
            ImageIcon icon = new ImageIcon("logo.png");
            Image scaledImage = icon.getImage().getScaledInstance(64, 64, Image.SCALE_SMOOTH);
            logoLabel.setIcon(new ImageIcon(scaledImage));
        } else {
            logoLabel.setText(" $$Logo$$ ");
            logoLabel.setFont(new Font(FONT_FAMILY, Font.BOLD, 18));
            logoLabel.setForeground(COLOR_GREEN);
        }

        JLabel titleLabel = new JLabel("TENOR Semantic Analyzer");
        titleLabel.setFont(new Font(FONT_FAMILY, Font.BOLD, 36));
        titleLabel.setForeground(COLOR_GREEN);

        headerPanel.add(logoLabel);
        headerPanel.add(titleLabel);
        add(headerPanel, BorderLayout.NORTH);

        // [UI/Center]: Split pane for source input and semantic analysis output
        JPanel centerPanel = new JPanel(new GridLayout(1, 2, 20, 0));
        centerPanel.setBackground(COLOR_BG_YELLOW);
        centerPanel.setBorder(new EmptyBorder(0, 20, 0, 20));

        // [UI/Left]: TENOR source code editor
        inputArea = new JTextArea(15, 30) {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                if (getText().isEmpty() && !isFocusOwner()) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(
                        RenderingHints.KEY_TEXT_ANTIALIASING,
                        RenderingHints.VALUE_TEXT_ANTIALIAS_ON
                    );
                    g2.setColor(COLOR_PLACEHOLDER);
                    g2.setFont(new Font("Monospaced", Font.ITALIC, 14));
                    Insets ins = getInsets();
                    g2.drawString(PLACEHOLDER_TEXT, ins.left + 5, ins.top + 20);
                    g2.dispose();
                }
            }
        };

        inputArea.setFont(new Font("Monospaced", Font.PLAIN, 14));
        inputArea.setTabSize(4);
        inputArea.setLineWrap(false);
        inputArea.setBackground(Color.WHITE);
        inputArea.setForeground(COLOR_TEXT_DARK);
        inputArea.setCaretColor(COLOR_TEXT_DARK);
        inputArea.addFocusListener(new FocusAdapter() {
            @Override
            public void focusGained(FocusEvent e) { inputArea.repaint(); }
            @Override
            public void focusLost(FocusEvent e) { inputArea.repaint(); }
        });

        JScrollPane inputScroll = new JScrollPane(inputArea);
        inputScroll.setBorder(BorderFactory.createEmptyBorder());
        inputScroll.getViewport().setBackground(Color.WHITE);
        JPanel sourceWrapper = createSectionPanel("SOURCE CODE", inputScroll);

        // [UI/Right]: Stacked analysis diagnostics and semantic symbol table
        JPanel rightPanel = new JPanel(new GridLayout(2, 1, 0, 15));
        rightPanel.setBackground(COLOR_BG_YELLOW);

        // [UI/Top-Right]: Pipeline status and diagnostic output area
        JPanel resultInner = new JPanel(new BorderLayout(0, 8));
        resultInner.setBackground(Color.WHITE);

        statusLabel = new JLabel("Status: Ready");
        statusLabel.setFont(new Font(FONT_FAMILY, Font.BOLD, 14));
        statusLabel.setForeground(COLOR_TEXT_DARK);

        semanticOutputArea = new JTextArea();
        semanticOutputArea.setEditable(false);
        semanticOutputArea.setFont(new Font("Monospaced", Font.PLAIN, 13));
        semanticOutputArea.setLineWrap(true);
        semanticOutputArea.setWrapStyleWord(true);
        semanticOutputArea.setBackground(COLOR_TABLE_BG);
        semanticOutputArea.setForeground(COLOR_TEXT_DARK);
        semanticOutputArea.setBorder(new EmptyBorder(8, 8, 8, 8));

        JScrollPane outputScroll = new JScrollPane(semanticOutputArea);
        outputScroll.setBorder(BorderFactory.createLineBorder(new Color(220, 225, 220)));

        resultInner.add(statusLabel, BorderLayout.NORTH);
        resultInner.add(outputScroll, BorderLayout.CENTER);
        JPanel resultWrapper = createSectionPanel("SEMANTIC ANALYSIS RESULT", resultInner);

        // [UI/Bottom-Right]: Resolved semantic symbol table
        String[] columnNames = {"Line:Col", "Symbol", "Kind", "Type", "Scope", "Details / Source"};
        tableModel = new DefaultTableModel(columnNames, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };

        JTable symbolJTable = new JTable(tableModel);
        symbolJTable.setFont(new Font("Monospaced", Font.PLAIN, 12));
        symbolJTable.setRowHeight(24);
        symbolJTable.setShowGrid(true);
        symbolJTable.setGridColor(new Color(230, 235, 230));
        symbolJTable.setBackground(COLOR_TABLE_BG);

        DefaultTableCellRenderer centerRenderer = new DefaultTableCellRenderer();
        centerRenderer.setHorizontalAlignment(JLabel.CENTER);
        for (int i = 0; i < symbolJTable.getColumnCount(); i++) {
            symbolJTable.getColumnModel().getColumn(i).setCellRenderer(centerRenderer);
        }

        JTableHeader tableHeader = symbolJTable.getTableHeader();
        tableHeader.setDefaultRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(
                JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column
            ) {
                JLabel headerLabel = (JLabel) super.getTableCellRendererComponent(
                    table, value, isSelected, hasFocus, row, column
                );
                headerLabel.setBackground(COLOR_GREEN);
                headerLabel.setForeground(Color.WHITE);
                headerLabel.setHorizontalAlignment(JLabel.CENTER);
                headerLabel.setFont(new Font(FONT_FAMILY, Font.BOLD, 12));
                headerLabel.setOpaque(true);
                headerLabel.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
                return headerLabel;
            }
        });

        JScrollPane tableScroll = new JScrollPane(symbolJTable);
        tableScroll.setBorder(BorderFactory.createEmptyBorder());
        tableScroll.getViewport().setBackground(COLOR_TABLE_BG);
        JPanel tableWrapper = createSectionPanel("SEMANTIC SYMBOL TABLE", tableScroll);

        rightPanel.add(resultWrapper);
        rightPanel.add(tableWrapper);

        centerPanel.add(sourceWrapper);
        centerPanel.add(rightPanel);
        add(centerPanel, BorderLayout.CENTER);

        // [UI/Footer]: Action buttons for file loading, analysis, and reset
        JButton loadFileButton = createStandardButton("LOAD .tnr FILE", COLOR_LOAD_YELLOW, COLOR_TEXT_DARK);
        loadFileButton.addActionListener(e -> loadTnrFile());

        JButton analyzeButton = createStandardButton("ANALYZE SEMANTICS", COLOR_GREEN, COLOR_TEXT_DARK);
        analyzeButton.addActionListener(e -> processInput());

        JButton clearButton = createStandardButton("CLEAR", COLOR_CLEAR_RED, COLOR_TEXT_DARK);
        clearButton.addActionListener(e -> {
            inputArea.setText("");
            tableModel.setRowCount(0);
            statusLabel.setText("Status: Ready");
            statusLabel.setForeground(COLOR_TEXT_DARK);
            semanticOutputArea.setForeground(COLOR_TEXT_DARK);
            semanticOutputArea.setText("");
        });

        JPanel bottomPanel = new JPanel(new FlowLayout(FlowLayout.CENTER, 25, 20));
        bottomPanel.setBackground(COLOR_BG_YELLOW);
        bottomPanel.add(loadFileButton);
        bottomPanel.add(analyzeButton);
        bottomPanel.add(clearButton);
        add(bottomPanel, BorderLayout.SOUTH);
    }

    private JPanel createSectionPanel(String title, JComponent content) {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setBackground(Color.WHITE);
        panel.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(COLOR_GREEN, 2),
            new EmptyBorder(10, 10, 10, 10)
        ));

        JLabel headerLabel = new JLabel(title);
        headerLabel.setFont(new Font(FONT_FAMILY, Font.BOLD, 14));
        headerLabel.setForeground(COLOR_GREEN);
        headerLabel.setBorder(new EmptyBorder(0, 0, 10, 0));

        panel.add(headerLabel, BorderLayout.NORTH);
        panel.add(content, BorderLayout.CENTER);
        return panel;
    }

    private JButton createStandardButton(String text, Color bg, Color fg) {
        JButton button = new JButton(text);
        button.setFont(new Font(FONT_FAMILY, Font.BOLD, 13));
        button.setBackground(bg);
        button.setForeground(fg);
        button.setFocusPainted(false);
        button.setCursor(new Cursor(Cursor.HAND_CURSOR));
        button.setPreferredSize(new Dimension(170, 42));
        button.setBorder(BorderFactory.createLineBorder(bg.darker(), 1));

        button.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent evt) { button.setBackground(bg.brighter()); }
            @Override
            public void mouseExited(MouseEvent evt) { button.setBackground(bg); }
        });
        return button;
    }

    private void loadTnrFile() {
        JFileChooser chooser = new JFileChooser(new File("."));
        chooser.setDialogTitle("Select TENOR Source File (.tnr)");
        chooser.setFileFilter(new FileNameExtensionFilter("TENOR Files (*.tnr, *.txt)", "tnr", "txt"));
        int result = chooser.showOpenDialog(this);

        if (result == JFileChooser.APPROVE_OPTION) {
            File selectedFile = chooser.getSelectedFile();
            try {
                String fileCode = Files.readString(selectedFile.toPath());
                inputArea.setText(fileCode);
                processInput();
            } catch (IOException ex) {
                JOptionPane.showMessageDialog(
                    this,
                    "Could not read file: " + ex.getMessage(),
                    "File Read Error",
                    JOptionPane.ERROR_MESSAGE
                );
            }
        }
    }

    private void processInput() {
        String rawText = inputArea.getText();
        if (rawText == null || rawText.trim().isEmpty()) {
            tableModel.setRowCount(0);
            statusLabel.setText("Status: Ready");
            statusLabel.setForeground(COLOR_TEXT_DARK);
            semanticOutputArea.setForeground(COLOR_TEXT_DARK);
            semanticOutputArea.setText("");
            return;
        }

        TenorPipeline.PipelineResult result = TenorPipeline.run(rawText);
        tableModel.setRowCount(0);

        // [Stage 1/Lexical]: Stop on lexical errors and show messages
        if (result.failedStage == TenorPipeline.Stage.LEXICAL) {
            statusLabel.setText("Status: LEXICAL ERROR (" + result.lexicalErrors.size() + " error(s))");
            statusLabel.setForeground(COLOR_ERROR_RED);
            semanticOutputArea.setForeground(COLOR_ERROR_RED);

            StringBuilder sb = new StringBuilder();
            sb.append("[1/3] Lexical Analysis: FAILED\n");
            sb.append("[2/3] Syntax Analysis:  SKIPPED\n");
            sb.append("[3/3] Semantic Analysis: SKIPPED\n\n");
            for (String err : result.lexicalErrors) {
                sb.append("• ").append(err).append("\n");
            }
            semanticOutputArea.setText(sb.toString());
            return;
        }

        // [Stage 2/Syntax]: Stop on syntax errors and skip semantic checks
        if (result.failedStage == TenorPipeline.Stage.SYNTAX) {
            statusLabel.setText("Status: SYNTAX ERROR (" + result.syntaxErrors.size() + " error(s))");
            statusLabel.setForeground(COLOR_ERROR_RED);
            semanticOutputArea.setForeground(COLOR_ERROR_RED);

            StringBuilder sb = new StringBuilder();
            sb.append("[1/3] Lexical Analysis: PASSED (").append(result.tokens.size()).append(" tokens)\n");
            sb.append("[2/3] Syntax Analysis:  FAILED\n");
            sb.append("[3/3] Semantic Analysis: SKIPPED\n\n");
            for (String err : result.syntaxErrors) {
                sb.append("• ").append(err).append("\n");
            }
            semanticOutputArea.setText(sb.toString());
            return;
        }

        // [Stage 3/Semantic]: Fill symbol table rows from semantic results
        TenorSemanticAnalyzer.AnalysisResult sem = result.semanticResult;
        for (TenorSemanticAnalyzer.SymbolEntry sym : sem.symbols) {
            String notes = (sym.notes == null || sym.notes.isEmpty()) ? "-" : sym.notes;
            tableModel.addRow(new Object[]{
                sym.line + ":" + sym.column,
                sym.name,
                sym.kind,
                sym.type.toString(),
                sym.scope,
                notes
            });
        }

        // [Stage 3/Semantic]: Show overall status, summary counts, and any errors/warnings
        StringBuilder sb = new StringBuilder();
        sb.append("[1/3] Lexical Analysis:  PASSED (").append(result.tokens.size()).append(" tokens)\n");
        sb.append("[2/3] Syntax Analysis:   PASSED (").append(result.ast.statements.size()).append(" top-level statements)\n");

        if (sem.passed()) {
            if (sem.warnings.isEmpty()) {
                statusLabel.setText("Status: PASSED (0 errors, 0 warnings)");
                statusLabel.setForeground(COLOR_PASS_DARK);
                semanticOutputArea.setForeground(COLOR_PASS_DARK);
                sb.append("[3/3] Semantic Analysis: PASSED\n\n");
            } else {
                statusLabel.setText("Status: PASSED WITH WARNINGS (" + sem.warnings.size() + " warning(s))");
                statusLabel.setForeground(COLOR_WARN_ORANGE);
                semanticOutputArea.setForeground(COLOR_TEXT_DARK);
                sb.append("[3/3] Semantic Analysis: PASSED WITH ").append(sem.warnings.size()).append(" WARNING(S)\n\n");
            }

            sb.append("Summary:\n");
            sb.append("  • Symbols resolved:  ").append(sem.symbols.size()).append("\n");
            sb.append("  • Entities defined:  ").append(sem.entities.size()).append("\n");
            sb.append("  • Links defined:     ").append(sem.links.size()).append("\n");
            sb.append("  • Graph edges:       ").append(sem.linkConnections.size()).append("\n");
            sb.append("  • @policy directives: ").append(sem.policies.size()).append("\n");
            sb.append("  • @source bindings:  ").append(sem.sourceBindings.size()).append("\n");

            if (!sem.linkConnections.isEmpty()) {
                sb.append("\nDirected Financial Graph:\n");
                for (TenorSemanticAnalyzer.LinkConnection edge : sem.linkConnections) {
                    sb.append("  • ").append(edge).append("\n");
                }
            }

            if (!sem.warnings.isEmpty()) {
                sb.append("\nWarnings:\n");
                for (TenorSemanticAnalyzer.SemanticIssue warn : sem.warnings) {
                    sb.append("  • ").append(warn).append("\n");
                }
            }
        } else {
            statusLabel.setText("Status: SEMANTIC ERROR (" + sem.errors.size() + " error(s))");
            statusLabel.setForeground(COLOR_ERROR_RED);
            semanticOutputArea.setForeground(COLOR_ERROR_RED);
            sb.append("[3/3] Semantic Analysis: FAILED (").append(sem.errors.size()).append(" error(s))\n\n");

            for (TenorSemanticAnalyzer.SemanticIssue err : sem.errors) {
                sb.append("• ").append(err).append("\n");
            }
            if (!sem.warnings.isEmpty()) {
                sb.append("\nWarnings:\n");
                for (TenorSemanticAnalyzer.SemanticIssue warn : sem.warnings) {
                    sb.append("• ").append(warn).append("\n");
                }
            }
        }

        semanticOutputArea.setText(sb.toString());
        semanticOutputArea.setCaretPosition(0);
    }

    public static void main(String[] args) {
        try {
            UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName());
        } catch (Exception ignored) {
        }
        SwingUtilities.invokeLater(() -> new SemanticUI().setVisible(true));
    }
}
