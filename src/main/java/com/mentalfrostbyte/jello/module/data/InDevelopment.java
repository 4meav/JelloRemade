package com.mentalfrostbyte.jello.module.data;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks an unfinished module: the UI shows it with a "WIP" badge and it <b>cannot be enabled</b>. Every enable path
 * ({@code setEnabled}, {@code setState}, {@code setEnabledBasic}, {@code toggle}, config load) refuses it. Remove the
 * annotation once the module works.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE})
public @interface InDevelopment {
}
