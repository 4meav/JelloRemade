package com.mentalfrostbyte.jello.script;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Splits Jello script into tokens. Newlines are tokens: a statement ends at the end of its line. */
final class ScriptLexer {
    enum Kind {
        NAME,
        KEYWORD,
        NUMBER,
        TEXT,
        SYMBOL,
        NEWLINE,
        END
    }

    record Token(Kind kind, String text, double number, int line, int column, int start, int end) {
        boolean is(String s) {
            return (this.kind == Kind.KEYWORD || this.kind == Kind.SYMBOL) && this.text.equals(s);
        }

        String shown() {
            return switch (this.kind) {
                case NEWLINE -> ScriptText.tokenEndOfLine();
                case END -> ScriptText.tokenEndOfScript();
                case TEXT -> ScriptText.tokenText(this.text);
                default -> ScriptText.tokenSymbol(this.text);
            };
        }
    }

    static final Set<String> KEYWORDS = Set.of("module", "in", "setting", "on", "every", "ticks", "tick", "let", "if", "else",
            "stop", "and", "or", "not", "true", "false", "as");

    private static final String[] SYMBOLS = {"==", "!=", "<=", ">=", "{", "}", "(", ")", ",", ":", "=", "<", ">", "+", "-", "*", "/", "%", "."};

    private ScriptLexer() {
    }

    /** The tokens of {@code source}; problems (a stray character, an unclosed text) go to {@code problems}. */
    static List<Token> lex(String source, List<ScriptModules.Problem> problems) {
        List<Token> out = new ArrayList<>();
        int i = 0;
        int line = 1;
        int lineStart = 0;
        int n = source.length();
        while (i < n) {
            char c = source.charAt(i);
            int column = i - lineStart + 1;
            if (c == '\n') {
                out.add(new Token(Kind.NEWLINE, "\n", 0, line, column, i, i + 1));
                i++;
                line++;
                lineStart = i;
            } else if (c == ' ' || c == '\t' || c == '\r') {
                i++;
            } else if (c == '#' || c == '/' && i + 1 < n && source.charAt(i + 1) == '/') {
                while (i < n && source.charAt(i) != '\n') {
                    i++;
                }
            } else if (Character.isDigit(c) || c == '.' && i + 1 < n && Character.isDigit(source.charAt(i + 1))) {
                int s = i;
                while (i < n && Character.isDigit(source.charAt(i))) {
                    i++;
                }
                if (i < n && source.charAt(i) == '.' && i + 1 < n && Character.isDigit(source.charAt(i + 1))) {
                    i++;
                    while (i < n && Character.isDigit(source.charAt(i))) {
                        i++;
                    }
                }
                String text = source.substring(s, i);
                double value;
                try {
                    value = Double.parseDouble(text);
                } catch (NumberFormatException e) {
                    value = 0;
                }
                if (text.length() > 12) {
                    problems.add(new ScriptModules.Problem(line, column, ScriptText.numberTooLong()));
                }
                out.add(new Token(Kind.NUMBER, text, value, line, column, s, i));
            } else if (Character.isLetter(c) || c == '_') {
                int s = i;
                while (i < n && (Character.isLetterOrDigit(source.charAt(i)) || source.charAt(i) == '_')) {
                    i++;
                }
                String text = source.substring(s, i);
                out.add(new Token(KEYWORDS.contains(text) ? Kind.KEYWORD : Kind.NAME, text, 0, line, column, s, i));
            } else if (c == '"') {
                int s = i;
                StringBuilder text = new StringBuilder();
                i++;
                boolean closed = false;
                while (i < n && source.charAt(i) != '\n') {
                    char ch = source.charAt(i);
                    if (ch == '\\' && i + 1 < n && (source.charAt(i + 1) == '"' || source.charAt(i + 1) == '\\')) {
                        text.append(source.charAt(i + 1));
                        i += 2;
                    } else if (ch == '"') {
                        i++;
                        closed = true;
                        break;
                    } else {
                        text.append(ch);
                        i++;
                    }
                }
                if (!closed) {
                    problems.add(new ScriptModules.Problem(line, column, ScriptText.textNotClosed()));
                }
                out.add(new Token(Kind.TEXT, text.toString(), 0, line, column, s, i));
            } else {
                String symbol = null;
                for (String sym : SYMBOLS) {
                    if (source.startsWith(sym, i)) {
                        symbol = sym;
                        break;
                    }
                }
                if (symbol == null) {
                    problems.add(new ScriptModules.Problem(line, column, ScriptText.strayCharacter(String.valueOf(c))));
                    i++;
                } else {
                    out.add(new Token(Kind.SYMBOL, symbol, 0, line, column, i, i + symbol.length()));
                    i += symbol.length();
                }
            }
        }
        out.add(new Token(Kind.END, "", 0, line, n - lineStart + 1, n, n));
        return out;
    }
}
