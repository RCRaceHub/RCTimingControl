package dev.monkeypatch.rctiming.security;

import org.springframework.security.access.prepost.PreAuthorize;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * A scrutineer, a race director, a referee or an administrator: everyone who may look at scrutineering checks. Recording
 * a check is narrower, see {@link ScrutineerOrAdmin}. A refusal is a 403 from {@code GlobalExceptionHandler}.
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
@PreAuthorize("hasAnyRole('ADMIN', 'RACE_DIRECTOR', 'REFEREE', 'SCRUTINEER')")
public @interface ScrutineeringStaff {
}
