package de.gigaworks.saxon.extensions;

import net.sf.saxon.s9api.ExtensionFunction;
import net.sf.saxon.s9api.ItemType;
import net.sf.saxon.s9api.OccurrenceIndicator;
import net.sf.saxon.s9api.QName;
import net.sf.saxon.s9api.SaxonApiException;
import net.sf.saxon.s9api.SequenceType;
import net.sf.saxon.s9api.XdmAtomicValue;
import net.sf.saxon.s9api.XdmItem;
import net.sf.saxon.s9api.XdmNode;
import net.sf.saxon.s9api.XdmValue;

import javax.xml.transform.Source;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class ReflectiveExtensionFunction implements ExtensionFunction {
    
    private final Namespace namespace;
    private final Method method;
    private final Object target;
    
    ReflectiveExtensionFunction(Namespace namespace, Method method, Object target) {
        this.namespace = namespace;
        this.method = method;
        this.target = target;
        this.method.setAccessible(true);
    }
    
    @Override
    public QName getName() {
        return new QName(namespace.prefix(), namespace.uri(), method.getName());
    }
    
    @Override
    public SequenceType getResultType() {
        return TypeMapping.sequenceTypeForReturn(method.getReturnType());
    }
    
    @Override
    public SequenceType[] getArgumentTypes() {
        return Arrays.stream(method.getParameterTypes())
                .map(TypeMapping::sequenceTypeForParameter)
                .toArray(SequenceType[]::new);
    }
    
    @Override
    public XdmValue call(XdmValue[] arguments) throws SaxonApiException {
        try {
            var javaArguments = new Object[arguments.length];
            var parameterTypes = method.getParameterTypes();
            for (var i = 0; i < arguments.length; i++) {
                javaArguments[i] = TypeMapping.toJava(arguments[i], parameterTypes[i]);
            }
            return TypeMapping.toXdm(method.invoke(target, javaArguments));
        }
        catch (InvocationTargetException exception) {
            var cause = exception.getCause();
            if (cause instanceof SaxonApiException saxonApiException) {
                throw saxonApiException;
            }
            throw new SaxonApiException("Extension function " + method + " failed", cause);
        }
        catch (ReflectiveOperationException |
               IllegalArgumentException exception) {
            throw new SaxonApiException("Could not invoke extension function " + method, exception);
        }
    }
    
    public Method method() {
        return method;
    }
    
    private static final class TypeMapping {
        
        private TypeMapping() {
        }
        
        static SequenceType sequenceTypeForParameter(Class<?> type) {
            return sequenceType(type, occurrenceForParameter(type));
        }
        
        static SequenceType sequenceTypeForReturn(Class<?> type) {
            if (type == Void.TYPE || type == Void.class) {
                return SequenceType.makeSequenceType(ItemType.ANY_ITEM, OccurrenceIndicator.ZERO);
            }
            return sequenceType(type, occurrenceForReturn(type));
        }
        
        static Object toJava(XdmValue value, Class<?> type) throws SaxonApiException {
            if (type == XdmValue.class) {
                return value;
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
        
        private static SequenceType sequenceType(Class<?> type, OccurrenceIndicator occurrence) {
            if (type == XdmValue.class || type.isArray() || Iterable.class.isAssignableFrom(type)) {
                return SequenceType.makeSequenceType(ItemType.ANY_ITEM, OccurrenceIndicator.ZERO_OR_MORE);
            }
            if (type == XdmItem.class) {
                return SequenceType.makeSequenceType(ItemType.ANY_ITEM, occurrence);
            }
            if (type == XdmNode.class) {
                return SequenceType.makeSequenceType(ItemType.ANY_NODE, occurrence);
            }
            if (type == String.class || type == URI.class) {
                return SequenceType.makeSequenceType(ItemType.STRING, occurrence);
            }
            if (type == boolean.class || type == Boolean.class) {
                return SequenceType.makeSequenceType(ItemType.BOOLEAN, occurrence);
            }
            if (isInteger(type) || type == BigInteger.class) {
                return SequenceType.makeSequenceType(ItemType.INTEGER, occurrence);
            }
            if (type == float.class || type == Float.class) {
                return SequenceType.makeSequenceType(ItemType.FLOAT, occurrence);
            }
            if (type == double.class || type == Double.class) {
                return SequenceType.makeSequenceType(ItemType.DOUBLE, occurrence);
            }
            if (type == BigDecimal.class) {
                return SequenceType.makeSequenceType(ItemType.DECIMAL, occurrence);
            }
            throw new IllegalArgumentException("Unsupported extension function type: " + type.getName());
        }
        
        private static OccurrenceIndicator occurrenceForParameter(Class<?> type) {
            if (type.isPrimitive()) {
                return OccurrenceIndicator.ONE;
            }
            if (type == XdmValue.class || type.isArray() || Iterable.class.isAssignableFrom(type)) {
                return OccurrenceIndicator.ZERO_OR_MORE;
            }
            return OccurrenceIndicator.ZERO_OR_ONE;
        }
        
        private static OccurrenceIndicator occurrenceForReturn(Class<?> type) {
            if (type.isArray() || Iterable.class.isAssignableFrom(type) || type == XdmValue.class) {
                return OccurrenceIndicator.ZERO_OR_MORE;
            }
            if (type.isPrimitive()) {
                return OccurrenceIndicator.ONE;
            }
            return OccurrenceIndicator.ZERO_OR_ONE;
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
        
    }
    
}
