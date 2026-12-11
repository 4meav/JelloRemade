package com.mentalfrostbyte.jello.managers.util.account.microsoft;

/** Thrown by {@link Account#login()}; replaces OpenAuth's {@code MicrosoftAuthenticationException}. */
public class AccountLoginException extends Exception {
	public AccountLoginException(String message) {
		super(message);
	}

	public AccountLoginException(String message, Throwable cause) {
		super(message, cause);
	}
}
