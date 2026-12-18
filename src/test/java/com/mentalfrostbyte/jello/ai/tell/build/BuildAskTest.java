package com.mentalfrostbyte.jello.ai.tell.build;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Which words Build a module takes from Tell Jello and the Spotlight. */
class BuildAskTest {
    @Test
    void aRequestForAModuleGoesToTheBuilder() {
        assertTrue(BuildAsk.isRequest("make a module that eats when my health is low"));
        assertTrue(BuildAsk.isRequest("Build me a module: show my ping in a corner"));
        assertTrue(BuildAsk.isRequest("please create a new module to tell me when a player comes near"));
        assertTrue(BuildAsk.isRequest("write a jello module   which  sorts my hotbar"));
        assertTrue(BuildAsk.isRequest("Make a mod that eats golden apples"));
    }

    @Test
    void otherWordsStayWithTellJello() {
        assertFalse(BuildAsk.isRequest("make a module"));
        assertFalse(BuildAsk.isRequest("make a module."));
        assertFalse(BuildAsk.isRequest("mine 20 iron then go home"));
        assertFalse(BuildAsk.isRequest("build a house near the module"));
        assertFalse(BuildAsk.isRequest("make a modern house"));
        assertFalse(BuildAsk.isRequest("turn on the Auto Apple module"));
    }

    @Test
    void typingTheBuildersNameOffersIt() {
        assertTrue(BuildAsk.namesBuilder("build"));
        assertTrue(BuildAsk.namesBuilder("Build a mod"));
        assertTrue(BuildAsk.namesBuilder("new module"));
        assertTrue(BuildAsk.namesBuilder("module b"));
        assertFalse(BuildAsk.namesBuilder("new"));
        assertFalse(BuildAsk.namesBuilder("modu"));
        assertFalse(BuildAsk.namesBuilder("module"));
        assertFalse(BuildAsk.namesBuilder("build a house"));
        assertFalse(BuildAsk.namesBuilder("killaura"));
    }
}
