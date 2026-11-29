package com.wellness.security;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.security.access.prepost.PreAuthorize;

/**
 * Stricter than {@link OwnerOrAdmin}: ONLY the user themselves, an ADMIN is refused too.
 * Health documents are special-category personal data. Being an administrator of a wellness app is not a reason
 * to read someone's medical report (data minimisation, least privilege). Same naming convention: the method needs a
 * parameter called "userId".
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@PreAuthorize("#userId.toString() == authentication.name")
public @interface OwnerOnly {
}
