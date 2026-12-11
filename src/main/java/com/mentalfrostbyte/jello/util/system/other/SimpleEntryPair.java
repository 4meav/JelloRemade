package com.mentalfrostbyte.jello.util.system.other;

/**
 * Immutable key/value pair. Ported verbatim.
 */
public class SimpleEntryPair<K, V> {
	private final K keyVal;
	private final V val;

	public SimpleEntryPair(K keyVal, V val) {
		this.keyVal = keyVal;
		this.val = val;
	}

	public K getKey() {
		return this.keyVal;
	}

	public V getValue() {
		return this.val;
	}
}
