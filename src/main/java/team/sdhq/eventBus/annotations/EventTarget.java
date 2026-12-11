package team.sdhq.eventBus.annotations;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a method that {@link team.sdhq.eventBus.EventBus} calls. The method must be non-static and take exactly one
 * parameter whose type extends {@link team.sdhq.eventBus.Event}.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface EventTarget {
}
