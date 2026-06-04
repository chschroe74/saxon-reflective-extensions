package de.gigaworks.saxon.extensions;

import net.sf.saxon.expr.XPathContext;
import net.sf.saxon.s9api.Processor;
import net.sf.saxon.s9api.SaxonApiException;
import net.sf.saxon.s9api.XdmItem;
import org.junit.jupiter.api.Test;

import javax.xml.transform.stream.StreamSource;
import java.io.StringReader;
import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

class SaxonExtensionFunctionsTest {
    
    @Test
    void registersPublicStaticMethodsFromClass() throws SaxonApiException {
        var processor = new Processor(false);
        
        SaxonExtensionFunctions.from(StaticFunctions.class).registerWith(processor);
        
        assertThat(evaluate(processor, "t:greet('Ada')")).isEqualTo("Hello Ada");
        assertThat(evaluate(processor, "t:add(2, 3)")).isEqualTo("5");
        assertThat(evaluate(processor, "string-join(t:tokens(), ' ')")).isEqualTo("a b c");
        assertThat(evaluate(processor, "t:renamed('Ada')")).isEqualTo("Renamed Ada");
        assertThat(evaluate(processor, "t:label('Ada')")).isEqualTo("Ada");
        assertThat(evaluate(processor, "t:repeatedLabel('Ada', 3)")).isEqualTo("AdaAdaAda");
    }
    
    @Test
    void injectsXPathContextWhenFirstMethodParameterDeclaresIt() throws SaxonApiException {
        var processor = new Processor(false);
        var context = processor.newDocumentBuilder()
                .build(new StreamSource(new StringReader("<name>Ada</name>")));
        
        SaxonExtensionFunctions.from(ContextFunctions.class).registerWith(processor);
        
        assertThat(evaluate(processor, "c:contextItemString()", context)).isEqualTo("Ada");
        assertThat(evaluate(processor, "c:contextItemString(' Lovelace')", context)).isEqualTo("Ada Lovelace");
    }
    
    @Test
    void registersPublicStaticAndInstanceMethodsFromObject() throws SaxonApiException {
        var processor = new Processor(false);
        
        SaxonExtensionFunctions.from(new InstanceFunctions("Dr. ")).registerWith(processor);
        
        assertThat(evaluate(processor, "i:title('Ada')")).isEqualTo("Dr. Ada");
        assertThat(evaluate(processor, "i:half(25)")).isEqualTo("12.5");
        assertThat(evaluate(processor, "i:staticValue()")).isEqualTo("static");
    }
    
    @Test
    void requiresNamespaceAnnotation() {
        var registration = SaxonExtensionFunctions.from(NoNamespace.class);
        
        assertThatExceptionOfType(IllegalArgumentException.class)
                .isThrownBy(registration::extensionFunctions)
                .withMessage(NoNamespace.class.getName() + " must be annotated with @Namespace");
    }
    
    private static String evaluate(Processor processor, String expression) throws SaxonApiException {
        return evaluate(processor, expression, null);
    }
    
    private static String evaluate(Processor processor, String expression, XdmItem context) throws SaxonApiException {
        var compiler = processor.newXPathCompiler();
        compiler.declareNamespace("t", "urn:test");
        compiler.declareNamespace("c", "urn:context");
        compiler.declareNamespace("i", "urn:instance");
        return compiler.evaluateSingle(expression, context).getStringValue();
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
        
        @FunctionName("renamed")
        public static String originalName(String name) {
            return "Renamed " + name;
        }
        
        public static String label(String value) {
            return value;
        }
        
        @FunctionName("repeatedLabel")
        public static String label(String value, int count) {
            return value.repeat(count);
        }
        
    }
    
    @Namespace(prefix = "c", uri = "urn:context")
    public static final class ContextFunctions {
        
        public static String contextItemString(XPathContext context) {
            return context.getContextItem().getStringValue();
        }
        
        public static String contextItemString(XPathContext context, String suffix) {
            return context.getContextItem().getStringValue() + suffix;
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
