package de.gigaworks.saxon.extensions;

import net.sf.saxon.expr.XPathContext;
import net.sf.saxon.expr.StaticContext;
import net.sf.saxon.s9api.Processor;
import net.sf.saxon.s9api.SaxonApiException;
import net.sf.saxon.s9api.XdmItem;
import net.sf.saxon.s9api.XdmMap;
import org.junit.jupiter.api.Test;

import javax.xml.transform.stream.StreamSource;
import java.io.StringReader;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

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
        assertThat(evaluate(processor, "t:mapValue(map {'name': 'Ada'})")).isEqualTo("Ada");
        assertThat(evaluate(processor, "t:createMap()?name")).isEqualTo("Ada");
    }
    
    @Test
    void injectsXPathContextWhenFirstMethodParameterDeclaresIt() throws SaxonApiException {
        var processor = new Processor(false);
        var context = processor.newDocumentBuilder()
                .build(new StreamSource(new StringReader("<name>Ada</name>")));
        
        SaxonExtensionFunctions.from(ContextFunctions.class).registerWith(processor);
        
        assertThat(evaluate(processor, "c:contextItemString()", context)).isEqualTo("Ada");
        assertThat(evaluate(processor, "c:contextItemString(' Lovelace')", context)).isEqualTo("Ada Lovelace");
        assertThat(evaluate(processor, "c:hasStaticContext()", context)).isEqualTo("true");
        assertThat(evaluate(processor, "c:dynamicThenStatic()", context)).isEqualTo("Ada:true");
        assertThat(evaluate(processor, "c:staticThenDynamic()", context)).isEqualTo("true:Ada");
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
    
    @Test
    void rejectsSpecialContextParametersAfterOrdinaryParameters() {
        var registration = SaxonExtensionFunctions.from(InvalidContextFunctions.class);
        
        assertThatExceptionOfType(IllegalArgumentException.class)
                .isThrownBy(registration::extensionFunctions)
                .withMessageContaining("XPathContext and StaticContext parameters must be declared before ordinary parameters");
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
        
        public static String mapValue(XdmMap map) {
            return map.get("name").itemAt(0).getStringValue();
        }
        
        public static XdmMap createMap() {
            return XdmMap.makeMap(Map.of("name", "Ada"));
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
        
        public static boolean hasStaticContext(StaticContext staticContext) {
            return staticContext != null && staticContext.getXPathVersion() > 0;
        }
        
        public static String dynamicThenStatic(XPathContext context, StaticContext staticContext) {
            return context.getContextItem().getStringValue() + ":" + (staticContext != null);
        }
        
        public static String staticThenDynamic(StaticContext staticContext, XPathContext context) {
            return (staticContext != null) + ":" + context.getContextItem().getStringValue();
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
    
    @Namespace(prefix = "bad", uri = "urn:bad")
    public static final class InvalidContextFunctions {
        
        public static String invalid(String value, StaticContext staticContext) {
            return value + staticContext;
        }
        
    }
    
}
