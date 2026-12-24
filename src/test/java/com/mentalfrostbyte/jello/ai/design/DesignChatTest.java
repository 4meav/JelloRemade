package com.mentalfrostbyte.jello.ai.design;

import com.mentalfrostbyte.jello.ai.api.JobSpec.Design.Action;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** {@code .ai design …} and which plain words are for the designer. */
class DesignChatTest {
    private static void line(String line, DesignChat.Verb verb, String text) {
        assertEquals(new DesignChat.Line(verb, text), DesignChat.read(line), line);
    }

    @Test
    void lines() {
        line("design a small Oak cabin", DesignChat.Verb.DESIGN, "a small Oak cabin");
        line("Design change make it taller", DesignChat.Verb.CHANGE, "make it taller");
        line("design build", DesignChat.Verb.BUILD, "");
        line("design build a tower", DesignChat.Verb.DESIGN, "a tower");
        line("design discard", DesignChat.Verb.DISCARD, "");
        line("design", DesignChat.Verb.DESIGN, "");
        assertNull(DesignChat.read("designer"));
        assertNull(DesignChat.read("mine 20 iron"));
        assertEquals(List.of("design build"), DesignChat.complete("design b"));
        assertEquals(4, DesignChat.complete("design").size());
    }

    private static void words(Action action, String verb, String rest, String current) {
        assertEquals(action, DesignWords.action(verb, rest, current), verb + " " + rest);
    }

    @Test
    void whichWords() {
        words(Action.NEW, "make", "a small oak cabin with a porch", null);
        words(Action.NEW, "build", "me a house", null);
        words(Action.NEW, "design", "a dragon", null);
        words(Action.NEW, "build", "a 9 x 7 x 5 house with a porch", null);
        words(null, "build", "a 7 x 7 x 5 house out of oak planks", null);
        words(null, "build", "the schematic", "Oak cabin");
        words(null, "build", "the tower schematic", null);
        words(null, "build", "stone walls 7 x 7 x 4", null);
        words(null, "make", "10 torches", "Oak cabin");
        words(null, "make", "it taller", null);
        words(Action.CHANGE, "make", "it taller", "Oak cabin");
        words(Action.CHANGE, "make", "the cabin wider", "Oak cabin");
        words(Action.CHANGE, "use", "spruce", "Oak cabin");
        words(Action.BUILD, "build", "it", "Oak cabin");
        words(Action.BUILD, "build", "the cabin", "Oak cabin");
        words(Action.NEW, "build", "a cabin", "Oak cabin");
        words(null, "build", "it", null);
    }
}
