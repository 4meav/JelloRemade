package com.mentalfrostbyte.jello.script;

import com.mentalfrostbyte.jello.script.ScriptAst.Pos;
import com.mentalfrostbyte.jello.script.ScriptLexer.Kind;
import com.mentalfrostbyte.jello.script.ScriptLexer.Token;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Jello script's parser: recursive descent over {@link ScriptLexer}'s tokens. A problem ends the line it is on and the
 * parse goes on from the next, so one call reports several.
 */
final class ScriptParser {
    /** Problems past this many stop the parse: the rest would mostly follow from them. */
    private static final int MAX_PROBLEMS = 20;
    /** Operators and brackets in one expression: past this it is too long to follow, and too deep to walk safely. */
    static final int MAX_EXPRESSION = 128;

    private final List<Token> tokens;
    private final List<ScriptModules.Problem> problems;
    private int at;
    private int depth;
    private int parts;

    private ScriptParser(List<Token> tokens, List<ScriptModules.Problem> problems) {
        this.tokens = tokens;
        this.problems = problems;
    }

    /** Thrown to abandon the current line. */
    private static final class Bail extends RuntimeException {
        Bail() {
            super(null, null, false, false);
        }
    }

    static ScriptAst.Script parse(String source, List<ScriptModules.Problem> problems) {
        List<Token> tokens = ScriptLexer.lex(source, problems);
        return new ScriptParser(tokens, problems).script(source);
    }

    // ---- the script ------------------------------------------------------------------------------------------------

    private ScriptAst.Script script(String source) {
        ScriptAst.ModuleDecl module = null;
        List<ScriptAst.SettingDecl> settings = new ArrayList<>();
        List<ScriptAst.Handler> handlers = new ArrayList<>();
        this.newlines();
        if (this.peek().is("module")) {
            module = this.attempt(this::moduleDecl);
        } else {
            this.problem(this.peek(), ScriptText.moduleFirst());
        }
        while (this.peek().kind() != Kind.END && this.problems.size() < MAX_PROBLEMS) {
            this.newlines();
            Token t = this.peek();
            if (t.kind() == Kind.END) {
                break;
            }
            if (t.is("setting")) {
                ScriptAst.SettingDecl s = this.attempt(this::settingDecl);
                if (s != null) {
                    settings.add(s);
                }
            } else if (t.is("on") || t.is("every")) {
                ScriptAst.Handler h = this.attempt(this::handler);
                if (h != null) {
                    handlers.add(h);
                }
            } else if (t.is("module")) {
                this.problem(t, ScriptText.oneModuleLine());
                this.skipLine();
            } else if (t.is("}")) {
                this.problem(t, ScriptText.strayBrace());
                this.next();
            } else {
                this.problem(t, ScriptText.topLevel(t.shown()));
                this.skipLine();
            }
        }
        return new ScriptAst.Script(module, settings, handlers, source);
    }

    private ScriptAst.ModuleDecl moduleDecl() {
        Token start = this.expect("module");
        Token name = this.peek();
        if (name.kind() != Kind.TEXT) {
            throw this.fail(name, ScriptText.moduleName());
        }
        this.next();
        if (!this.peek().is("in")) {
            throw this.fail(this.peek(), ScriptText.moduleIn());
        }
        this.next();
        Token category = this.peek();
        if (category.kind() != Kind.NAME) {
            throw this.fail(category, ScriptText.moduleCategory());
        }
        this.next();
        this.endOfLine();
        return new ScriptAst.ModuleDecl(name.text(), category.text(), this.pos(start, category));
    }

    private ScriptAst.SettingDecl settingDecl() {
        Token start = this.expect("setting");
        Token id = this.peek();
        if (id.kind() != Kind.NAME) {
            throw this.fail(id, ScriptText.settingName());
        }
        this.next();
        this.expect("=");
        Token kind = this.peek();
        if (kind.kind() != Kind.NAME) {
            throw this.fail(kind, ScriptText.settingKind());
        }
        this.next();
        this.expect("(");
        List<ScriptAst.Expr> args = this.args(")");
        Token end = this.expect(")");
        String label = null;
        if (this.peek().is("as")) {
            this.next();
            Token l = this.peek();
            if (l.kind() != Kind.TEXT) {
                throw this.fail(l, ScriptText.settingLabel());
            }
            this.next();
            label = l.text();
            end = l;
        }
        this.endOfLine();
        return new ScriptAst.SettingDecl(id.text(), kind.text(), args, label, this.pos(start, end));
    }

    private ScriptAst.Handler handler() {
        Token start = this.next();
        if (start.is("every")) {
            Token n = this.peek();
            if (n.kind() != Kind.NUMBER) {
                throw this.fail(n, ScriptText.everyNumber());
            }
            this.next();
            if (!this.peek().is("ticks") && !this.peek().is("tick")) {
                throw this.fail(this.peek(), ScriptText.everyTicks());
            }
            Token ticks = this.next();
            int every = n.number() == Math.rint(n.number()) && n.number() >= 1 && n.number() <= ScriptCatalogue.MAX_EVERY
                    ? (int) n.number() : -1;
            if (every < 0) {
                this.problem(n, ScriptText.everyRange(ScriptCatalogue.MAX_EVERY));
                every = 1;
            }
            List<ScriptAst.Stmt> body = this.block();
            return new ScriptAst.Handler("every", List.of(), every, body, this.pos(start, ticks));
        }
        Token first = this.peek();
        if (first.kind() != Kind.NAME && first.kind() != Kind.KEYWORD) {
            throw this.fail(first, ScriptText.onEvent());
        }
        String event = this.qualifiedName();
        Token last = this.tokens.get(this.at - 1);
        List<ScriptAst.Expr> args = List.of();
        if (this.peek().is("(")) {
            this.next();
            args = this.args(")");
            last = this.expect(")");
        }
        List<ScriptAst.Stmt> body = this.block();
        return new ScriptAst.Handler(event, args, 0, body, this.pos(start, last));
    }

    // ---- statements ------------------------------------------------------------------------------------------------

    /** {@code { statements }}; the braces may hold one statement per line, or none. */
    private List<ScriptAst.Stmt> block() {
        Token open = this.peek();
        if (!open.is("{")) {
            throw this.fail(open, ScriptText.expected("{", open.shown()));
        }
        this.next();
        List<ScriptAst.Stmt> body = new ArrayList<>();
        while (true) {
            this.newlines();
            Token t = this.peek();
            if (t.is("}")) {
                this.next();
                return body;
            }
            if (t.kind() == Kind.END || t.is("on") || t.is("every") || t.is("setting") || t.is("module") && !this.startsName()) {
                this.problem(open, ScriptText.missingBrace());
                return body;
            }
            if (this.problems.size() >= MAX_PROBLEMS) {
                return body;
            }
            ScriptAst.Stmt s = this.attempt(this::statement);
            if (s != null) {
                body.add(s);
            }
        }
    }

    private ScriptAst.Stmt statement() {
        Token t = this.peek();
        if (t.is("let")) {
            this.next();
            Token name = this.peek();
            if (name.kind() != Kind.NAME) {
                throw this.fail(name, ScriptText.letName());
            }
            this.next();
            this.expect("=");
            ScriptAst.Expr value = this.expression();
            this.endOfStatement();
            return new ScriptAst.Let(name.text(), value, this.pos(t, this.tokens.get(this.at - 1)));
        }
        if (t.is("stop")) {
            this.next();
            this.endOfStatement();
            return new ScriptAst.Stop(this.pos(t, t));
        }
        if (t.is("if")) {
            return this.ifStatement();
        }
        if (t.is("else")) {
            throw this.fail(t, ScriptText.elseWithoutIf());
        }
        if (t.kind() == Kind.NAME || this.startsName()) {
            ScriptAst.Expr e = this.expression();
            if (e instanceof ScriptAst.Call call) {
                this.endOfStatement();
                return new ScriptAst.Do(call, call.pos());
            }
            throw this.fail(t, ScriptText.notAStatement());
        }
        throw this.fail(t, ScriptText.statementStart(t.shown()));
    }

    private ScriptAst.Stmt ifStatement() {
        Token start = this.expect("if");
        ScriptAst.Expr condition = this.expression();
        if (this.peek().is(":")) {
            this.next();
            Token after = this.peek();
            if (after.is("stop")) {
                this.next();
                this.endOfStatement();
                return new ScriptAst.Guard(condition, this.pos(start, after));
            }
            // if cond: action(...)
            ScriptAst.Stmt one = this.statement();
            if (one instanceof ScriptAst.Do || one instanceof ScriptAst.Stop) {
                return new ScriptAst.If(List.of(new ScriptAst.Branch(condition, List.of(one), this.pos(start, after))), null,
                        this.pos(start, after));
            }
            throw this.fail(after, ScriptText.afterColon());
        }
        List<ScriptAst.Branch> branches = new ArrayList<>();
        branches.add(new ScriptAst.Branch(condition, this.block(), this.pos(start, start)));
        List<ScriptAst.Stmt> otherwise = null;
        while (this.peek().is("else")) {
            Token e = this.next();
            if (this.peek().is("if")) {
                Token i = this.next();
                ScriptAst.Expr c = this.expression();
                branches.add(new ScriptAst.Branch(c, this.block(), this.pos(e, i)));
            } else {
                otherwise = this.block();
                break;
            }
        }
        this.endOfStatement();
        return new ScriptAst.If(branches, otherwise, this.pos(start, start));
    }

    // ---- expressions -----------------------------------------------------------------------------------------------

    ScriptAst.Expr expression() {
        if (this.depth == 0) {
            this.parts = 0;
        }
        this.depth++;
        try {
            return this.or();
        } finally {
            this.depth--;
        }
    }

    /** One more operator or bracket in this expression. */
    private void part(Token at) {
        if (++this.parts > MAX_EXPRESSION) {
            throw this.fail(at, ScriptText.expressionTooLong());
        }
    }

    private ScriptAst.Expr or() {
        ScriptAst.Expr left = this.and();
        while (this.peek().is("or")) {
            this.part(this.next());
            ScriptAst.Expr right = this.and();
            left = new ScriptAst.Binary("or", left, right, this.span(left, right));
        }
        return left;
    }

    private ScriptAst.Expr and() {
        ScriptAst.Expr left = this.not();
        while (this.peek().is("and")) {
            this.part(this.next());
            ScriptAst.Expr right = this.not();
            left = new ScriptAst.Binary("and", left, right, this.span(left, right));
        }
        return left;
    }

    private ScriptAst.Expr not() {
        if (this.peek().is("not")) {
            Token t = this.next();
            this.part(t);
            ScriptAst.Expr operand = this.not();
            return new ScriptAst.Unary("not", operand, new Pos(t.line(), t.column(), t.start(), operand.pos().end()));
        }
        return this.comparison();
    }

    private ScriptAst.Expr comparison() {
        ScriptAst.Expr left = this.additive();
        Token t = this.peek();
        if (t.is("==") || t.is("!=") || t.is("<") || t.is("<=") || t.is(">") || t.is(">=")) {
            this.next();
            ScriptAst.Expr right = this.additive();
            Token again = this.peek();
            if (again.is("==") || again.is("!=") || again.is("<") || again.is("<=") || again.is(">") || again.is(">=")) {
                throw this.fail(again, ScriptText.chainedComparison());
            }
            return new ScriptAst.Binary(t.text(), left, right, this.span(left, right));
        }
        if (t.is("=")) {
            throw this.fail(t, ScriptText.singleEquals());
        }
        return left;
    }

    private ScriptAst.Expr additive() {
        ScriptAst.Expr left = this.multiplicative();
        while (this.peek().is("+") || this.peek().is("-")) {
            Token o = this.next();
            this.part(o);
            String op = o.text();
            ScriptAst.Expr right = this.multiplicative();
            left = new ScriptAst.Binary(op, left, right, this.span(left, right));
        }
        return left;
    }

    private ScriptAst.Expr multiplicative() {
        ScriptAst.Expr left = this.unary();
        while (this.peek().is("*") || this.peek().is("/") || this.peek().is("%")) {
            Token o = this.next();
            this.part(o);
            String op = o.text();
            ScriptAst.Expr right = this.unary();
            left = new ScriptAst.Binary(op, left, right, this.span(left, right));
        }
        return left;
    }

    private ScriptAst.Expr unary() {
        if (this.peek().is("-")) {
            Token t = this.next();
            this.part(t);
            ScriptAst.Expr operand = this.unary();
            if (operand instanceof ScriptAst.Num num) {
                return new ScriptAst.Num(-num.value(), new Pos(t.line(), t.column(), t.start(), num.pos().end()));
            }
            return new ScriptAst.Unary("-", operand, new Pos(t.line(), t.column(), t.start(), operand.pos().end()));
        }
        return this.primary();
    }

    private ScriptAst.Expr primary() {
        Token t = this.peek();
        if (t.kind() == Kind.KEYWORD && this.startsName()) {
            return this.nameOrCall(t);
        }
        switch (t.kind()) {
            case NUMBER -> {
                this.next();
                return new ScriptAst.Num(t.number(), this.pos(t, t));
            }
            case TEXT -> {
                this.next();
                return new ScriptAst.Text(t.text(), this.pos(t, t));
            }
            case NAME -> {
                return this.nameOrCall(t);
            }
            default -> {
            }
        }
        if (t.is("true") || t.is("false")) {
            this.next();
            return new ScriptAst.Bool(t.is("true"), this.pos(t, t));
        }
        if (t.is("(")) {
            this.part(this.next());
            ScriptAst.Expr inner = this.expression();
            this.expect(")");
            return inner;
        }
        throw this.fail(t, ScriptText.expectedValue(t.shown()));
    }

    private ScriptAst.Expr nameOrCall(Token t) {
        String name = this.qualifiedName();
        Token last = this.tokens.get(this.at - 1);
        if (this.peek().is("(")) {
            this.next();
            List<ScriptAst.Expr> args = this.args(")");
            Token close = this.expect(")");
            return new ScriptAst.Call(name, args, this.pos(t, close));
        }
        return new ScriptAst.Name(name, this.pos(t, last));
    }

    /** A keyword with a dot after it starts a name ({@code module.on}), not its own line. */
    private boolean startsName() {
        return this.peek().kind() == Kind.KEYWORD && this.at + 1 < this.tokens.size() && this.tokens.get(this.at + 1).is(".");
    }

    /** {@code a.b.c}: names and keywords may follow a dot ({@code key.pressed}, {@code world.time}). */
    private String qualifiedName() {
        StringBuilder name = new StringBuilder(this.next().text());
        while (this.peek().is(".")) {
            this.next();
            Token part = this.peek();
            if (part.kind() != Kind.NAME && part.kind() != Kind.KEYWORD) {
                throw this.fail(part, ScriptText.afterDot());
            }
            this.next();
            name.append('.').append(part.text());
        }
        return name.toString();
    }

    private List<ScriptAst.Expr> args(String close) {
        List<ScriptAst.Expr> args = new ArrayList<>();
        if (this.peek().is(close)) {
            return args;
        }
        args.add(this.expression());
        while (this.peek().is(",")) {
            this.next();
            args.add(this.expression());
        }
        return args;
    }

    // ---- tokens ----------------------------------------------------------------------------------------------------

    private <T> @Nullable T attempt(java.util.function.Supplier<T> rule) {
        try {
            return rule.get();
        } catch (Bail bail) {
            this.skipLine();
            return null;
        }
    }

    private Token peek() {
        return this.tokens.get(this.at);
    }

    private Token next() {
        Token t = this.tokens.get(this.at);
        if (t.kind() != Kind.END) {
            this.at++;
        }
        return t;
    }

    private Token expect(String symbol) {
        Token t = this.peek();
        if (!t.is(symbol)) {
            throw this.fail(t, ScriptText.expected(symbol, t.shown()));
        }
        return this.next();
    }

    private void newlines() {
        while (this.peek().kind() == Kind.NEWLINE) {
            this.next();
        }
    }

    private void endOfLine() {
        Token t = this.peek();
        if (t.kind() != Kind.NEWLINE && t.kind() != Kind.END) {
            throw this.fail(t, ScriptText.endOfLine(t.shown()));
        }
    }

    /** A statement ends its line, or the block when a {@code }} follows on the same line. */
    private void endOfStatement() {
        Token t = this.peek();
        if (t.kind() != Kind.NEWLINE && t.kind() != Kind.END && !t.is("}")) {
            throw this.fail(t, ScriptText.endOfLine(t.shown()));
        }
    }

    /** Skips to the start of the next line; a {@code }} on the way ends the skip so the block can close. */
    private void skipLine() {
        while (true) {
            Token t = this.peek();
            if (t.kind() == Kind.END || t.is("}")) {
                return;
            }
            this.next();
            if (t.kind() == Kind.NEWLINE) {
                return;
            }
        }
    }

    private Bail fail(Token at, String message) {
        this.problem(at, message);
        return new Bail();
    }

    private void problem(Token at, String message) {
        if (this.problems.size() < MAX_PROBLEMS) {
            this.problems.add(new ScriptModules.Problem(at.line(), at.column(), message));
        }
    }

    private Pos pos(Token from, Token to) {
        return new Pos(from.line(), from.column(), from.start(), Math.max(from.end(), to.end()));
    }

    private Pos span(ScriptAst.Expr left, ScriptAst.Expr right) {
        return new Pos(left.pos().line(), left.pos().column(), left.pos().start(), right.pos().end());
    }
}
