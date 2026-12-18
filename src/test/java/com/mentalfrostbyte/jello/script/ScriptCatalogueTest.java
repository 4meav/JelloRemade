package com.mentalfrostbyte.jello.script;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScriptCatalogueTest {
    @Test
    void theReferenceNamesEveryHookAndTheLanguage() {
        ScriptModules.Catalogue c = ScriptModules.get().catalogue();
        assertTrue(c.text().contains("module \"Name\" in Category"));
        assertTrue(c.text().contains("on health.changed"));
        assertTrue(c.text().contains("inventory.eat(item: text)"));
        assertTrue(c.text().contains("player.health → number"));
        assertTrue(c.text().contains("chat.send(text: text)") && c.text().contains("named in the safety checks"));
        assertTrue(c.text().contains("budget of 5000 steps"));
        assertTrue(c.hooks().stream().anyMatch(h -> h.name().equals("player.near") && h.kind() == ScriptModules.Hook.Kind.EVENT));
        assertFalse(c.categories().contains("Exploit"));
    }
}
