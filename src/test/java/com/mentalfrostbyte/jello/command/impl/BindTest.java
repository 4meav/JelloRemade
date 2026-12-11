package com.mentalfrostbyte.jello.command.impl;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class BindTest {
	@Test
	void typedKeysResolveToKeyNames() {
		assertEquals("key.keyboard.r", Bind.keyName("r"));
		assertEquals("key.keyboard.right.shift", Bind.keyName("right_shift"));
		assertEquals("key.keyboard.f5", Bind.keyName("f5"));
		assertEquals("key.keyboard.keypad.add", Bind.keyName("add"));
		assertNull(Bind.keyName("nosuchkey"));
	}

	@Test
	void keyNamesDisplayAsTyped() {
		assertEquals("right_shift", Bind.displayName("key.keyboard.right.shift"));
		assertEquals("mouse_middle", Bind.displayName("key.mouse.middle"));
		assertEquals("r", Bind.displayName(Bind.keyName("r")));
	}
}
