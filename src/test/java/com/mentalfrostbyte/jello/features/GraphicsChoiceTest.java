package com.mentalfrostbyte.jello.features;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class GraphicsChoiceTest {
    @Test
    void theProfileOverrideTakesVulkanOrOpenGlInAnyCase() {
        assertEquals("vulkan", GraphicsChoice.launcherChoice("vulkan"));
        assertEquals("opengl", GraphicsChoice.launcherChoice(" OpenGL "));
        assertEquals("vulkan", GraphicsChoice.launcherChoice("VULKAN"));
    }

    @Test
    void anythingElseLeavesTheChoiceToJelloSettings() {
        assertNull(GraphicsChoice.launcherChoice(null));
        assertNull(GraphicsChoice.launcherChoice(""));
        assertNull(GraphicsChoice.launcherChoice("default"));
        assertNull(GraphicsChoice.launcherChoice("gl"));
        assertNull(GraphicsChoice.launcherChoice("directx"));
    }

    @Test
    void theRunningBackendIsNamedAsTheRowWritesIt() {
        assertEquals("Vulkan", GraphicsChoice.runningName("Vulkan"));
        assertEquals("Vulkan", GraphicsChoice.runningName("vulkan 1.3"));
        assertEquals("OpenGL", GraphicsChoice.runningName("OpenGL"));
        assertEquals("OpenGL", GraphicsChoice.runningName("gl"));
        assertEquals("Metal", GraphicsChoice.runningName(" Metal "));
        assertEquals("", GraphicsChoice.runningName(null));
        assertEquals("", GraphicsChoice.runningName("  "));
    }
}
