package de.gigaworks.saxon.extensions;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Defines the XML namespace used for all extension functions discovered on a
 * class.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface Namespace {
    
    /**
     * Namespace prefix used when constructing Saxon's function QName.
     *
     * @return namespace prefix
     */
    String prefix();
    
    /**
     * Namespace URI used when constructing Saxon's function QName.
     *
     * @return namespace URI
     */
    String uri();
    
}
