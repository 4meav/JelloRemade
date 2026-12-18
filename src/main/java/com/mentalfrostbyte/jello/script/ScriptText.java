package com.mentalfrostbyte.jello.script;

import com.mentalfrostbyte.jello.i18n.JelloText;

/** Every line the script engine shows: problems, the card's When/If/Do rows, test outcomes, safety checks, toasts. */
final class ScriptText {
    private ScriptText() {
    }

    // ---- problems: reading the script ------------------------------------------------------------------------------

    static String numberTooLong() {
        return JelloText.t("script.problem.numberTooLong", "That number is too long");
    }

    static String textNotClosed() {
        return JelloText.t("script.problem.textNotClosed", "This text has no closing \" on its line");
    }

    static String strayCharacter(String c) {
        return JelloText.t("script.problem.stray", "Jello script has no {0} character", c);
    }

    static String moduleFirst() {
        return JelloText.t("script.problem.moduleFirst", "Start with the module line: module \"Name\" in Category");
    }

    static String oneModuleLine() {
        return JelloText.t("script.problem.oneModule", "A script has one module line, at the top");
    }

    static String strayBrace() {
        return JelloText.t("script.problem.strayBrace", "This } closes nothing");
    }

    static String topLevel(String found) {
        return JelloText.t("script.problem.topLevel", "Expected setting, on or every, not {0}", found);
    }

    static String moduleName() {
        return JelloText.t("script.problem.moduleName", "The module's name goes in quotes: module \"Auto Apple\" in Player");
    }

    static String moduleIn() {
        return JelloText.t("script.problem.moduleIn", "Expected in and a category after the name");
    }

    static String moduleCategory() {
        return JelloText.t("script.problem.moduleCategory", "Expected a category after in, like Player");
    }

    static String settingName() {
        return JelloText.t("script.problem.settingName", "Expected the setting's name: setting below = slider(6, 1, 19)");
    }

    static String settingKind() {
        return JelloText.t("script.problem.settingKind", "A setting is a slider(...), toggle(...) or choice(...)");
    }

    static String settingLabel() {
        return JelloText.t("script.problem.settingLabel", "Expected the label in quotes after as");
    }

    static String everyNumber() {
        return JelloText.t("script.problem.everyNumber", "Expected a number: every 20 ticks");
    }

    static String everyTicks() {
        return JelloText.t("script.problem.everyTicks", "Expected ticks after the number: every 20 ticks");
    }

    static String everyRange(int max) {
        return JelloText.t("script.problem.everyRange", "every takes a whole number of ticks from 1 to {0}", max);
    }

    static String onEvent() {
        return JelloText.t("script.problem.onEvent", "Expected an event after on, like health.changed");
    }

    static String expected(String what, String found) {
        return JelloText.t("script.problem.expected", "Expected {0}, not {1}", what, found);
    }

    static String missingBrace() {
        return JelloText.t("script.problem.missingBrace", "This { has no closing }");
    }

    static String letName() {
        return JelloText.t("script.problem.letName", "Expected a name after let: let low = player.health < 6");
    }

    static String elseWithoutIf() {
        return JelloText.t("script.problem.elseWithoutIf", "else goes right after an if's closing }");
    }

    static String notAStatement() {
        return JelloText.t("script.problem.notAStatement", "A line does something: an action like toast(\"Hi\"), let, if or stop");
    }

    static String statementStart(String found) {
        return JelloText.t("script.problem.statementStart", "A line can't start with {0}", found);
    }

    static String afterColon() {
        return JelloText.t("script.problem.afterColon", "After if ...: comes stop or one action");
    }

    static String chainedComparison() {
        return JelloText.t("script.problem.chained", "Compare two things at a time; join comparisons with and");
    }

    static String singleEquals() {
        return JelloText.t("script.problem.singleEquals", "To compare, use == (= only gives a setting or let its value)");
    }

    static String expectedValue(String found) {
        return JelloText.t("script.problem.expectedValue", "Expected a value, not {0}", found);
    }

    static String expressionTooLong() {
        return JelloText.t("script.problem.expressionLong", "This is too long to follow in one go: split it up with let");
    }

    static String afterDot() {
        return JelloText.t("script.problem.afterDot", "Expected a name after the dot");
    }

    static String endOfLine(String found) {
        return JelloText.t("script.problem.endOfLine", "Expected the end of the line, not {0}", found);
    }

    // ---- problems: checking it -------------------------------------------------------------------------------------

    static String unknownCategory(String found, String list) {
        return JelloText.t("script.problem.category", "{0} isn't a category for script modules: use {1}", found, list);
    }

    static String nameBlank() {
        return JelloText.t("script.problem.nameBlank", "The module needs a name");
    }

    static String nameTooLong(int max) {
        return JelloText.t("script.problem.nameLong", "Keep the name to {0} characters", max);
    }

    static String nameCharacters() {
        return JelloText.t("script.problem.nameChars", "Use letters, digits and spaces in the name");
    }

    static String unknownEvent(String name, String hint) {
        return JelloText.t("script.problem.unknownEvent", "There is no event {0}{1}", name, hint);
    }

    static String unknownName(String name, String hint) {
        return JelloText.t("script.problem.unknownName", "Nothing is called {0}{1}", name, hint);
    }

    static String didYouMean(String name) {
        return JelloText.t("script.problem.didYouMean", ": did you mean {0}?", name);
    }

    static String notAnEvent(String name) {
        return JelloText.t("script.problem.notAnEvent", "{0} isn't an event; on takes an event like health.changed", name);
    }

    static String isAnAction(String name) {
        return JelloText.t("script.problem.isAction", "{0} is an action: use it as its own line, not as a value", name);
    }

    static String notAnAction(String name) {
        return JelloText.t("script.problem.notAction", "{0} is a value, not an action: use it in a condition or a let", name);
    }

    static String needsArgs(String name) {
        return JelloText.t("script.problem.needsArgs", "{0} needs its value in brackets: {0}(...)", name);
    }

    static String noArgs(String name) {
        return JelloText.t("script.problem.noArgs", "{0} takes nothing in brackets", name);
    }

    static String argCount(String name, int count) {
        return JelloText.t("script.problem.argCount", "{0} takes {1} value(s)", name, count);
    }

    // ---- words inside problems ---------------------------------------------------------------------------------------

    static String tokenEndOfLine() {
        return JelloText.t("script.token.endOfLine", "the end of the line");
    }

    static String tokenEndOfScript() {
        return JelloText.t("script.token.endOfScript", "the end of the script");
    }

    static String tokenText(String text) {
        return JelloText.t("script.token.text", "\"{0}\"", text);
    }

    static String tokenSymbol(String symbol) {
        return JelloText.t("script.token.symbol", "'{0}'", symbol);
    }

    /** What a value is, in a problem ("inventory.eat: item should be text"); the catalogue keeps its English for Jello AI. */
    static String type(ScriptCatalogue.Type type) {
        return switch (type) {
            case NUMBER -> JelloText.t("script.type.number", "number");
            case BOOL -> JelloText.t("script.type.bool", "true/false");
            case TEXT -> JelloText.t("script.type.text", "text");
            case NONE -> JelloText.t("script.type.none", "nothing");
        };
    }

    /** Text the script wrote, in the language's quotes: “hello”. */
    static String quoted(String text) {
        return JelloText.t("script.words.quoted", "“{0}”", text);
    }

    static String argType(String name, String arg, String type) {
        return JelloText.t("script.problem.argType", "{0}: {1} should be {2}", name, arg, type);
    }

    static String constantArg(String name) {
        return JelloText.t("script.problem.constantArg", "{0} takes a plain value here, not a calculation", name);
    }

    static String eventValue(String value, String event) {
        return JelloText.t("script.problem.eventValue", "{0} has no value event.{1}", event, value);
    }

    static String eventValueOutside() {
        return JelloText.t("script.problem.eventOutside", "every blocks have no event values");
    }

    static String unknownKey(String key) {
        return JelloText.t("script.problem.unknownKey", "{0} isn't a key name: use a letter, a digit, or a name like space, tab or f6", key);
    }

    static String nearRange() {
        return JelloText.t("script.problem.nearRange", "player.near takes 1 to 64 blocks");
    }

    static String conditionType() {
        return JelloText.t("script.problem.condition", "A condition must be true or false, like player.health < 6");
    }

    static String compareTypes() {
        return JelloText.t("script.problem.compareTypes", "These two can't be compared: one is a number and the other isn't");
    }

    static String orderNumbers() {
        return JelloText.t("script.problem.orderNumbers", "< and > compare numbers");
    }

    static String arithmetic(String op) {
        return JelloText.t("script.problem.arithmetic", "{0} works on numbers", op);
    }

    static String logic(String op) {
        return JelloText.t("script.problem.logic", "{0} joins conditions that are true or false", op);
    }

    static String settingKindUnknown(String kind) {
        return JelloText.t("script.problem.settingKindUnknown", "{0} isn't a kind of setting: use slider, toggle or choice", kind);
    }

    static String slider() {
        return JelloText.t("script.problem.slider", "slider takes three numbers: the start value, the lowest and the highest");
    }

    static String sliderRange() {
        return JelloText.t("script.problem.sliderRange", "The lowest must be below the highest, with the start value between them");
    }

    static String toggle() {
        return JelloText.t("script.problem.toggle", "toggle takes true or false");
    }

    static String choice() {
        return JelloText.t("script.problem.choice", "choice takes two or more different texts in quotes");
    }

    static String duplicateSetting(String id) {
        return JelloText.t("script.problem.duplicateSetting", "There is already a setting called {0}", id);
    }

    static String reservedName(String id) {
        return JelloText.t("script.problem.reserved", "{0} is taken by Jello script: pick another name", id);
    }

    static String letTaken(String id) {
        return JelloText.t("script.problem.letTaken", "{0} already names something here: pick another name", id);
    }

    static String afterStop() {
        return JelloText.t("script.problem.afterStop", "Nothing after stop runs");
    }

    static String tooMany(String what, int max) {
        return JelloText.t("script.problem.tooMany", "At most {1} {0} in one script", what, max);
    }

    static String tooLong(int lines) {
        return JelloText.t("script.problem.tooLong", "Keep a script to {0} lines", lines);
    }

    static String textTooLong(int max) {
        return JelloText.t("script.problem.textLong", "Keep text to {0} characters", max);
    }

    static String doesNothing() {
        return JelloText.t("script.problem.doesNothing", "Add an on or every block: this module doesn't do anything yet");
    }

    static String commandInChat() {
        return JelloText.t("script.problem.command", "chat.send sends chat, not commands: it can't start with /");
    }

    static String itself() {
        return JelloText.t("script.problem.itself", "A module can't switch itself on or off");
    }

    static String settingsWord() {
        return JelloText.t("script.problem.word.settings", "settings");
    }

    static String blocksWord() {
        return JelloText.t("script.problem.word.blocks", "on and every blocks");
    }

    // ---- problems: running it --------------------------------------------------------------------------------------

    static String overBudget(int steps) {
        return JelloText.t("script.run.budget", "It took over {0} steps in one go", steps);
    }

    static String overTime() {
        return JelloText.t("script.run.time", "It took too long in one tick");
    }

    static String divideByZero() {
        return JelloText.t("script.run.divide", "It divided by zero");
    }
}
