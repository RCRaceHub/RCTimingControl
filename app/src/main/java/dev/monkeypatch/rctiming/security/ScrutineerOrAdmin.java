package dev.monkeypatch.rctiming.security;

import org.springframework.security.access.prepost.PreAuthorize;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * A scrutineer or an administrator: the people who record scrutineering checks. Directors and referees can read the
 * checks and overrule a hold but do not record them. A refusal is a 403 from {@code GlobalExceptionHandler}.
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
@PreAuthorize("hasAnyRole('ADMIN', 'SCRUTINEER')")
public @interface ScrutineerOrAdmin {
}
