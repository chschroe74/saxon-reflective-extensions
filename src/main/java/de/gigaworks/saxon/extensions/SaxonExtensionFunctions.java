package de.gigaworks.saxon.extensions;

import net.sf.saxon.s9api.Processor;
import net.sf.saxon.s9api.SaxonApiException;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public final class SaxonExtensionFunctions {
    
    private SaxonExtensionFunctions() {
    }
    
    public static Registration from(Class<?> functionClass) {
        Objects.requireNonNull(functionClass, "functionClass");
        return new Registration(functionClass, null);
    }
    
    public static Registration from(Object functions) {
        Objects.requireNonNull(functions, "functions");
        return new Registration(functions.getClass(), functions);
    }
    
    public static final class Registration {
        
        private final Class<?> functionClass;
        private final Object target;
        
        private Registration(Class<?> functionClass, Object target) {
            this.functionClass = functionClass;
            this.target = target;
        }
        
        public void registerWith(Processor processor) throws SaxonApiException {
            Objects.requireNonNull(processor, "processor");
            for (var function : extensionFunctions()) {
                processor.registerExtensionFunction(function);
            }
        }
        
        public List<ReflectiveExtensionFunction> extensionFunctions() {
            var namespace = namespace();
            var signatures = new HashSet<FunctionSignature>();
            var methodsByName = new LinkedHashMap<String, List<Method>>();
            
            for (var method : sortedPublicMethods()) {
                if (!isRegisterable(method)) {
                    continue;
                }
                
                var functionName = ReflectiveExtensionFunction.functionName(method);
                var signature = new FunctionSignature(functionName, ReflectiveExtensionFunction.visibleArity(method));
                if (!signatures.add(signature)) {
                    throw new IllegalArgumentException(
                            "Duplicate extension function " + functionName + "/" + ReflectiveExtensionFunction.visibleArity(method)
                                    + " on " + functionClass.getName());
                }
                
                methodsByName.computeIfAbsent(functionName, ignored -> new ArrayList<>()).add(method);
            }
            
            var functions = new ArrayList<ReflectiveExtensionFunction>();
            for (var methods : methodsByName.values()) {
                functions.add(new ReflectiveExtensionFunction(namespace, methods, target));
            }
            return List.copyOf(functions);
        }
        
        private Namespace namespace() {
            var namespace = functionClass.getAnnotation(Namespace.class);
            if (namespace == null) {
                throw new IllegalArgumentException(functionClass.getName() + " must be annotated with @Namespace");
            }
            if (namespace.uri().isBlank()) {
                throw new IllegalArgumentException("@Namespace uri must not be blank on " + functionClass.getName());
            }
            return namespace;
        }
        
        private List<Method> sortedPublicMethods() {
            return Set.of(functionClass.getMethods()).stream()
                    .filter(method -> method.getDeclaringClass() != Object.class)
                    .sorted(Comparator.comparing(Method::getName)
                            .thenComparingInt(Method::getParameterCount)
                            .thenComparing(method -> method.toGenericString()))
                    .toList();
        }
        
        private boolean isRegisterable(Method method) {
            var modifiers = method.getModifiers();
            if (!Modifier.isPublic(modifiers)) {
                return false;
            }
            return Modifier.isStatic(modifiers) || target != null;
        }
        
    }
    
    private record FunctionSignature(
            String name,
            int arity) {
        
    }
    
}
