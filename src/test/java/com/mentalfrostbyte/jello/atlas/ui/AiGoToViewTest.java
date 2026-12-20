package com.mentalfrostbyte.jello.atlas.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AiGoToViewTest {
    /** A map 800 wide from 100 on, and a menu 210 wide. */
    @Test
    void theMenuStaysInsideTheMap() {
        assertEquals(300, AiGoToView.beside(300, 210, 100, 800, 14)); // room after the pin
        assertEquals(850 - 210 - 14, AiGoToView.beside(850, 210, 100, 800, 14)); // before it
        assertEquals(108, AiGoToView.beside(101, 210, 100, 800, 14)); // off the left edge
        assertEquals(108, AiGoToView.beside(250, 210, 100, 300, 14)); // no room on either side
    }
}
