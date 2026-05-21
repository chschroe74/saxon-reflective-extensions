package de.gigaworks.saxon.extensions;

import net.sf.saxon.s9api.Processor;
import net.sf.saxon.s9api.SaxonApiException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

class ExtensionFunctionsTest {
    
    @Test
    void registersPublicStaticMethodsFromClass() throws SaxonApiException {
        var processor = new Processor(false);
        
        ExtensionFunctions.from(StaticFunctions.class).registerWith(processor);
        
        assertThat(evaluate(processor, "t:greet('Ada')")).isEqualTo("Hello Ada");
        assertThat(evaluate(processor, "t:add(2, 3)")).isEqualTo("5");
        assertThat(evaluate(processor, "string-join(t:tokens(), ' ')")).isEqualTo("a b c");
    }
    
    @Test
    void registersPublicStaticAndInstanceMethodsFromObject() throws SaxonApiException {
        var processor = new Processor(false);
        
        ExtensionFunctions.from(new InstanceFunctions("Dr. ")).registerWith(processor);
        
        assertThat(evaluate(processor, "i:title('Ada')")).isEqualTo("Dr. Ada");
        assertThat(evaluate(processor, "i:half(25)")).isEqualTo("12.5");
        assertThat(evaluate(processor, "i:staticValue()")).isEqualTo("static");
    }
    
    @Test
    void requiresNamespaceAnnotation() {
        var registration = ExtensionFunctions.from(NoNamespace.class);
        
        assertThatExceptionOfType(IllegalArgumentException.class)
                .isThrownBy(registration::extensionFunctions)
                .withMessage(NoNamespace.class.getName() + " must be annotated with @Namespace");
    }
    
    private static String evaluate(Processor processor, String expression) throws SaxonApiException {
        var compiler = processor.newXPathCompiler();
        compiler.declareNamespace("t", "urn:test");
        compiler.declareNamespace("i", "urn:instance");
        return compiler.evaluateSingle(expression, null).getStringValue();
    }
    
    @Namespace(prefix = "t", uri = "urn:test")
    public static final class StaticFunctions {
        
        public static String greet(String name) {
            return "Hello " + name;
        }
        
        public static long add(int left, long right) {
            return left + right;
        }
        
        public static List<String> tokens() {
            return List.of("a", "b", "c");
        }
        
    }
    
    @Namespace(prefix = "i", uri = "urn:instance")
    public static final class InstanceFunctions {
        
        private final String prefix;
        
        InstanceFunctions(String prefix) {
            this.prefix = prefix;
        }
        
        public String title(String name) {
            return prefix + name;
        }
        
        public BigDecimal half(BigDecimal value) {
            return value.divide(BigDecimal.valueOf(2));
        }
        
        public static String staticValue() {
            return "static";
        }
        
    }
    
    public static final class NoNamespace {
        
        public static String value() {
            return "value";
        }
        
    }
    
}
