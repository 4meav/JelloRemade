package com.mentalfrostbyte.jello.script;

import org.jspecify.annotations.Nullable;

import java.util.List;

/** The parsed shape of a script. Every node keeps its 1-based line and column, and its span in the source. */
final class ScriptAst {
    private ScriptAst() {
    }

    record Pos(int line, int column, int start, int end) {
    }

    record Script(@Nullable ModuleDecl module, List<SettingDecl> settings, List<Handler> handlers, String source) {
    }

    record ModuleDecl(String name, String category, Pos pos) {
    }

    /** {@code setting id = kind(args)}, optionally {@code as "Label"}. */
    record SettingDecl(String id, String kind, List<Expr> args, @Nullable String label, Pos pos) {
    }

    /** {@code on event(args) { }} or, with {@code every} above 0, {@code every N ticks { }}. */
    record Handler(String event, List<Expr> args, int every, List<Stmt> body, Pos pos) {
        boolean isEvery() {
            return this.every > 0;
        }
    }

    sealed interface Stmt permits Let, Stop, Guard, If, Do {
        Pos pos();
    }

    record Let(String name, Expr value, Pos pos) implements Stmt {
    }

    record Stop(Pos pos) implements Stmt {
    }

    /** {@code if cond: stop}. */
    record Guard(Expr condition, Pos pos) implements Stmt {
    }

    /** {@code if} with its {@code else if}s: one branch each, and the {@code else} body (empty when there is none). */
    record If(List<Branch> branches, @Nullable List<Stmt> otherwise, Pos pos) implements Stmt {
    }

    record Branch(Expr condition, List<Stmt> body, Pos pos) {
    }

    /** An action as its own line. */
    record Do(Call call, Pos pos) implements Stmt {
    }

    sealed interface Expr permits Num, Text, Bool, Name, Call, Unary, Binary {
        Pos pos();
    }

    record Num(double value, Pos pos) implements Expr {
    }

    record Text(String value, Pos pos) implements Expr {
    }

    record Bool(boolean value, Pos pos) implements Expr {
    }

    /** A setting, a let, an event value ({@code event.amount}) or a read with no arguments ({@code player.health}). */
    record Name(String name, Pos pos) implements Expr {
    }

    /** A read with arguments, a function, or an action. */
    record Call(String name, List<Expr> args, Pos pos) implements Expr {
    }

    /** {@code -} or {@code not}. */
    record Unary(String op, Expr operand, Pos pos) implements Expr {
    }

    record Binary(String op, Expr left, Expr right, Pos pos) implements Expr {
    }
}
