package de.gigaworks.saxon.extensions;

import net.sf.saxon.expr.Expression;
import net.sf.saxon.expr.StaticContext;
import net.sf.saxon.expr.XPathContext;
import net.sf.saxon.lib.ExtensionFunctionCall;
import net.sf.saxon.lib.ExtensionFunctionDefinition;
import net.sf.saxon.ma.map.MapType;
import net.sf.saxon.om.Sequence;
import net.sf.saxon.om.StructuredQName;
import net.sf.saxon.s9api.SaxonApiException;
import net.sf.saxon.s9api.XdmAtomicValue;
import net.sf.saxon.s9api.XdmItem;
import net.sf.saxon.s9api.XdmMap;
import net.sf.saxon.s9api.XdmNode;
import net.sf.saxon.s9api.XdmValue;
import net.sf.saxon.trans.XPathException;
import net.sf.saxon.value.SequenceType;

import javax.xml.transform.Source;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * Saxon full-interface extension function definition backed by one or more
 * reflected Java methods with the same XPath-visible function name.
 */
public final class ReflectiveExtensionFunction extends ExtensionFunctionDefinition {
    
    private final Namespace namespace;
    private final List<MethodBinding> bindings;
    
    ReflectiveExtensionFunction(Namespace namespace, Method method, Object target) {
        this(namespace, List.of(method), target);
    }
    
    ReflectiveExtensionFunction(Namespace namespace, List<Method> methods, Object target) {
        this.namespace = namespace;
        this.bindings = methods.stream()
                .map(method -> {
                    method.setAccessible(true);
                    return new MethodBinding(
                            method,
                            isStatic(method) ? null : target,
                            hasSpecialParameter(method, XPathContext.class),
                            hasSpecialParameter(method, StaticContext.class));
                })
                .toList();
    }
    
    @Override
    public StructuredQName getFunctionQName() {
        return new StructuredQName(namespace.prefix(), namespace.uri(), localName());
    }
    
    @Override
    public int getMinimumNumberOfArguments() {
        return bindings.stream()
                .map(MethodBinding::method)
                .mapToInt(ReflectiveExtensionFunction::visibleArity)
                .min()
                .orElse(0);
    }
    
    @Override
    public int getMaximumNumberOfArguments() {
        return bindings.stream()
                .map(MethodBinding::method)
                .mapToInt(ReflectiveExtensionFunction::visibleArity)
                .max()
                .orElse(0);
    }
    
    @Override
    public SequenceType[] getArgumentTypes() {
        if (bindings.size() > 1) {
            var argumentTypes = new SequenceType[getMaximumNumberOfArguments()];
            Arrays.fill(argumentTypes, SequenceType.ANY_SEQUENCE);
            return argumentTypes;
        }
        return Arrays.stream(visibleParameterTypes(bindings.getFirst()))
                .map(TypeMapping::sequenceTypeForParameter)
                .toArray(SequenceType[]::new);
    }
    
    @Override
    public SequenceType getResultType(SequenceType[] suppliedArgumentTypes) {
        return bindingForArity(suppliedArgumentTypes.length)
                .map(binding -> TypeMapping.sequenceTypeForReturn(binding.method().getReturnType()))
                .orElse(SequenceType.ANY_SEQUENCE);
    }
    
    @Override
    public boolean dependsOnFocus() {
        return bindings.stream().anyMatch(MethodBinding::injectXPathContext);
    }
    
    @Override
    public ExtensionFunctionCall makeCallExpression() {
        return new ExtensionFunctionCall() {
        
            private StaticContext staticContext;
            
            @Override
            public void supplyStaticContext(StaticContext staticContext, int locationId, Expression[] arguments) {
                this.staticContext = staticContext;
            }
            
            @Override
            public Sequence call(XPathContext context, Sequence[] arguments) throws XPathException {
                var binding = bindingForArity(arguments.length)
                        .orElseThrow(() -> new XPathException("No Java method registered for extension function "
                                + getFunctionQName().getEQName() + " with " + arguments.length + " argument(s)"));
                try {
                    var method = binding.method();
                    var javaArguments = new Object[method.getParameterCount()];
                    var parameterTypes = method.getParameterTypes();
                    var offset = specialParameterCount(method);
                    
                    for (var i = 0; i < offset; i++) {
                        if (parameterTypes[i] == XPathContext.class) {
                            javaArguments[i] = context;
                        }
                        else {
                            javaArguments[i] = staticContext;
                        }
                    }
                    
                    for (var i = 0; i < arguments.length; i++) {
                        javaArguments[i + offset] = TypeMapping.toJava(XdmValue.wrap(arguments[i]), parameterTypes[i + offset]);
                    }
                    return TypeMapping.toXdm(method.invoke(binding.target(), javaArguments)).getUnderlyingValue();
                }
                catch (InvocationTargetException exception) {
                    var cause = exception.getCause();
                    if (cause instanceof XPathException xPathException) {
                        throw xPathException;
                    }
                    if (cause instanceof SaxonApiException saxonApiException) {
                        throw new XPathException(saxonApiException);
                    }
                    throw new XPathException("Extension function " + binding.method() + " failed", cause);
                }
                catch (ReflectiveOperationException |
                       IllegalArgumentException |
                       SaxonApiException exception) {
                    throw new XPathException("Could not invoke extension function " + binding.method(), exception);
                }
            }
            
        };
    }
    
    /**
     * Returns the first reflected Java method backing this extension function
     * definition.
     *
     * @return reflected Java method
     */
    public Method method() {
        return bindings.getFirst().method();
    }
    
    static int visibleArity(Method method) {
        return method.getParameterCount() - specialParameterCount(method);
    }
    
    static String functionName(Method method) {
        var functionName = method.getAnnotation(FunctionName.class);
        if (functionName == null) {
            return method.getName();
        }
        if (functionName.value().isBlank()) {
            throw new IllegalArgumentException("@FunctionName value must not be blank on " + method);
        }
        return functionName.value();
    }
    
    private String localName() {
        return functionName(bindings.getFirst().method());
    }
    
    private java.util.Optional<MethodBinding> bindingForArity(int arity) {
        return bindings.stream()
                .filter(binding -> visibleArity(binding.method()) == arity)
                .findFirst();
    }
    
    private Class<?>[] visibleParameterTypes(MethodBinding binding) {
        var parameterTypes = binding.method().getParameterTypes();
        return Arrays.copyOfRange(parameterTypes, specialParameterCount(binding.method()), parameterTypes.length);
    }
    
    private static int specialParameterCount(Method method) {
        var parameterTypes = method.getParameterTypes();
        var count = 0;
        var hasXPathContext = false;
        var hasStaticContext = false;
        
        while (count < parameterTypes.length && count < 2 && isSpecialParameterType(parameterTypes[count])) {
            if (parameterTypes[count] == XPathContext.class) {
                if (hasXPathContext) {
                    throw new IllegalArgumentException("Duplicate XPathContext parameter on " + method);
                }
                hasXPathContext = true;
            }
            else {
                if (hasStaticContext) {
                    throw new IllegalArgumentException("Duplicate StaticContext parameter on " + method);
                }
                hasStaticContext = true;
            }
            count++;
        }
        
        for (var i = count; i < parameterTypes.length; i++) {
            if (isSpecialParameterType(parameterTypes[i])) {
                throw new IllegalArgumentException(
                        "XPathContext and StaticContext parameters must be declared before ordinary parameters on " + method);
            }
        }
        
        return count;
    }
    
    private static boolean hasSpecialParameter(Method method, Class<?> parameterType) {
        var parameterTypes = method.getParameterTypes();
        for (var i = 0; i < specialParameterCount(method); i++) {
            if (parameterTypes[i] == parameterType) {
                return true;
            }
        }
        return false;
    }
    
    private static boolean isSpecialParameterType(Class<?> parameterType) {
        return parameterType == XPathContext.class || parameterType == StaticContext.class;
    }
    
    private static boolean isStatic(Method method) {
        return java.lang.reflect.Modifier.isStatic(method.getModifiers());
    }
    
    private record MethodBinding(
            Method method,
            Object target,
            boolean injectXPathContext,
            boolean injectStaticContext) {
        
        private MethodBinding {
            Objects.requireNonNull(method, "method");
        }
        
    }
    
    private static final class TypeMapping {
        
        private TypeMapping() {
        }
        
        static SequenceType sequenceTypeForParameter(Class<?> type) {
            return sequenceType(type, occurrenceForParameter(type));
        }
        
        static SequenceType sequenceTypeForReturn(Class<?> type) {
            if (type == Void.TYPE || type == Void.class) {
                return SequenceType.EMPTY_SEQUENCE;
            }
            return sequenceType(type, occurrenceForReturn(type));
        }
        
        static Object toJava(XdmValue value, Class<?> type) throws SaxonApiException {
            if (type == XdmValue.class) {
                return value;
            }
            if (type == XdmMap.class) {
                return singleItem(value, type);
            }
            if (type == XdmItem.class) {
                return singleItem(value, type);
            }
            if (type == XdmNode.class) {
                return singleItem(value, type);
            }
            if (type == String.class) {
                return optionalAtomic(value, type, XdmItem::getStringValue);
            }
            if (type == boolean.class || type == Boolean.class) {
                return optionalAtomic(value, type, item -> ((XdmAtomicValue) item).getBooleanValue());
            }
            if (type == byte.class || type == Byte.class) {
                return optionalAtomic(value, type, item -> (byte) ((XdmAtomicValue) item).getLongValue());
            }
            if (type == short.class || type == Short.class) {
                return optionalAtomic(value, type, item -> (short) ((XdmAtomicValue) item).getLongValue());
            }
            if (type == int.class || type == Integer.class) {
                return optionalAtomic(value, type, item -> (int) ((XdmAtomicValue) item).getLongValue());
            }
            if (type == long.class || type == Long.class) {
                return optionalAtomic(value, type, item -> ((XdmAtomicValue) item).getLongValue());
            }
            if (type == float.class || type == Float.class) {
                return optionalAtomic(value, type, item -> (float) ((XdmAtomicValue) item).getDoubleValue());
            }
            if (type == double.class || type == Double.class) {
                return optionalAtomic(value, type, item -> ((XdmAtomicValue) item).getDoubleValue());
            }
            if (type == BigInteger.class) {
                return optionalAtomic(value, type, item -> BigInteger.valueOf(((XdmAtomicValue) item).getLongValue()));
            }
            if (type == BigDecimal.class) {
                return optionalAtomic(value, type, item -> ((XdmAtomicValue) item).getDecimalValue());
            }
            if (type == URI.class) {
                return optionalAtomic(value, type, item -> URI.create(item.getStringValue()));
            }
            throw new SaxonApiException("Unsupported extension function parameter type: " + type.getName());
        }
        
        static XdmValue toXdm(Object result) throws SaxonApiException {
            if (result == null) {
                return emptySequence();
            }
            if (result instanceof XdmValue value) {
                return value;
            }
            if (result instanceof XdmItem item) {
                return item;
            }
            if (result instanceof String value) {
                return new XdmAtomicValue(value);
            }
            if (result instanceof Boolean value) {
                return new XdmAtomicValue(value);
            }
            if (result instanceof Byte value) {
                return new XdmAtomicValue(value.longValue());
            }
            if (result instanceof Short value) {
                return new XdmAtomicValue(value.longValue());
            }
            if (result instanceof Integer value) {
                return new XdmAtomicValue(value.longValue());
            }
            if (result instanceof Long value) {
                return new XdmAtomicValue(value);
            }
            if (result instanceof Float value) {
                return new XdmAtomicValue(value.doubleValue());
            }
            if (result instanceof Double value) {
                return new XdmAtomicValue(value);
            }
            if (result instanceof BigInteger value) {
                return new XdmAtomicValue(new BigDecimal(value));
            }
            if (result instanceof BigDecimal value) {
                return new XdmAtomicValue(value);
            }
            if (result instanceof URI value) {
                return new XdmAtomicValue(value);
            }
            if (result.getClass().isArray()) {
                return sequenceFromArray(result);
            }
            if (result instanceof Iterable<?> iterable) {
                var values = new ArrayList<XdmValue>();
                for (var item : iterable) {
                    values.add(toXdm(item));
                }
                return flatten(values);
            }
            if (result instanceof Source source) {
                throw new SaxonApiException("Returning Source is not supported without a Processor");
            }
            throw new SaxonApiException("Unsupported extension function return type: " + result.getClass().getName());
        }
        
        private static SequenceType sequenceType(Class<?> type, Occurrence occurrence) {
            if (type == XdmMap.class) {
                return occurrence == Occurrence.ONE ? MapType.SINGLE_MAP_ITEM : MapType.OPTIONAL_MAP_ITEM;
            }
            if (type == XdmValue.class || type.isArray() || Iterable.class.isAssignableFrom(type)) {
                return SequenceType.ANY_SEQUENCE;
            }
            if (type == XdmItem.class) {
                return occurrence == Occurrence.ONE ? SequenceType.SINGLE_ITEM : SequenceType.OPTIONAL_ITEM;
            }
            if (type == XdmNode.class) {
                return occurrence == Occurrence.ONE ? SequenceType.SINGLE_NODE : SequenceType.OPTIONAL_NODE;
            }
            if (type == String.class || type == URI.class) {
                return occurrence == Occurrence.ONE ? SequenceType.SINGLE_STRING : SequenceType.OPTIONAL_STRING;
            }
            if (type == boolean.class || type == Boolean.class) {
                return occurrence == Occurrence.ONE ? SequenceType.SINGLE_BOOLEAN : SequenceType.OPTIONAL_BOOLEAN;
            }
            if (isInteger(type) || type == BigInteger.class) {
                return occurrence == Occurrence.ONE ? SequenceType.SINGLE_INTEGER : SequenceType.OPTIONAL_INTEGER;
            }
            if (type == float.class || type == Float.class) {
                return occurrence == Occurrence.ONE ? SequenceType.SINGLE_FLOAT : SequenceType.OPTIONAL_FLOAT;
            }
            if (type == double.class || type == Double.class) {
                return occurrence == Occurrence.ONE ? SequenceType.SINGLE_DOUBLE : SequenceType.OPTIONAL_DOUBLE;
            }
            if (type == BigDecimal.class) {
                return occurrence == Occurrence.ONE ? SequenceType.SINGLE_DECIMAL : SequenceType.OPTIONAL_DECIMAL;
            }
            throw new IllegalArgumentException("Unsupported extension function type: " + type.getName());
        }
        
        private static Occurrence occurrenceForParameter(Class<?> type) {
            if (type.isPrimitive()) {
                return Occurrence.ONE;
            }
            if (type == XdmValue.class || type.isArray() || Iterable.class.isAssignableFrom(type)) {
                return Occurrence.ZERO_OR_MORE;
            }
            return Occurrence.ZERO_OR_ONE;
        }
        
        private static Occurrence occurrenceForReturn(Class<?> type) {
            if (type.isArray() || Iterable.class.isAssignableFrom(type) || type == XdmValue.class) {
                return Occurrence.ZERO_OR_MORE;
            }
            if (type.isPrimitive()) {
                return Occurrence.ONE;
            }
            return Occurrence.ZERO_OR_ONE;
        }
        
        private static boolean isInteger(Class<?> type) {
            return type == byte.class || type == Byte.class
                    || type == short.class || type == Short.class
                    || type == int.class || type == Integer.class
                    || type == long.class || type == Long.class;
        }
        
        private static XdmItem singleItem(XdmValue value, Class<?> type) throws SaxonApiException {
            if (value.size() != 1) {
                throw new SaxonApiException("Expected exactly one item for " + type.getName() + " but got " + value.size());
            }
            var item = value.itemAt(0);
            if (!type.isInstance(item)) {
                throw new SaxonApiException("Expected " + type.getName() + " but got " + item.getClass().getName());
            }
            return item;
        }
        
        private static <T> T optionalAtomic(XdmValue value, Class<?> type, AtomicConverter<T> converter) throws SaxonApiException {
            if (value.size() == 0 && !type.isPrimitive()) {
                return null;
            }
            if (value.size() != 1) {
                throw new SaxonApiException("Expected exactly one item for " + type.getName() + " but got " + value.size());
            }
            var item = value.itemAt(0);
            if (!(item instanceof XdmAtomicValue)) {
                throw new SaxonApiException("Expected atomic value for " + type.getName() + " but got " + item.getClass().getName());
            }
            return converter.convert(item);
        }
        
        private static XdmValue sequenceFromArray(Object array) throws SaxonApiException {
            var values = new ArrayList<XdmValue>();
            var length = java.lang.reflect.Array.getLength(array);
            for (var i = 0; i < length; i++) {
                values.add(toXdm(java.lang.reflect.Array.get(array, i)));
            }
            return flatten(values);
        }
        
        private static XdmValue flatten(List<XdmValue> values) {
            if (values.isEmpty()) {
                return emptySequence();
            }
            var items = new ArrayList<XdmItem>();
            for (var value : values) {
                for (var item : value) {
                    items.add(item);
                }
            }
            return new XdmValue(items);
        }
        
        private static XdmValue emptySequence() {
            return new XdmValue(List.of());
        }
        
        @FunctionalInterface
        private interface AtomicConverter<T> {
            
            T convert(XdmItem item) throws SaxonApiException;
            
        }
        
        private enum Occurrence {
            
            ONE,
            ZERO_OR_ONE,
            ZERO_OR_MORE
            
        }
        
    }
    
}
