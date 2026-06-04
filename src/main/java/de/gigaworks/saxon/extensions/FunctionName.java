package de.gigaworks.saxon.extensions;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Overrides the XPath-visible local name of a reflected extension function.
 * <p>
 * If this annotation is absent, the Java method name is used.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface FunctionName {
    
    /**
     * XPath-visible function local name.
     *
     * @return function local name
     */
    String value();
    
}
