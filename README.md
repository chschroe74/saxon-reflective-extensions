# Saxon Reflective Extensions

Reflective Java extension function registration for Saxon-HE.

Saxon-HE supports Java extension functions through Saxon's explicit extension
function APIs. This library adds a small reflective layer so that public Java
methods can be registered directly as extension functions.

## Requirements

- Java 21
- Maven
- Saxon-HE 12.x

## Usage

Register all public static methods on a class:

```java
var processor = new Processor(false);

SaxonExtensionFunctions
        .from(MyStaticFunctions.class)
        .registerWith(processor);
```

Register public static methods plus public instance methods on an object:

```java
var processor = new Processor(false);
var myFunctions = new MyFunctions();

SaxonExtensionFunctions
        .from(myFunctions)
        .registerWith(processor);
```

Function classes must declare a namespace:

```java
@Namespace(prefix = "my", uri = "urn:my-functions")
public final class MyStaticFunctions {
    
    public static String hello(String name) {
        return "Hello " + name;
    }
    
}
```

The Java method name becomes the XPath function local name. With the class above,
the method can be called as:

```xquery
my:hello('Ada')
```

The exposed function name can be overridden with `@FunctionName`:

```java
@Namespace(prefix = "my", uri = "urn:my-functions")
public final class MyStaticFunctions {
    
    @FunctionName("greeting")
    public static String hello(String name) {
        return "Hello " + name;
    }
    
}
```

This registers the method as:

```xquery
my:greeting('Ada')
```

The namespace prefix declared in `@Namespace` is used when registering the
function name with Saxon. XPath or XSLT callers still need to declare the
namespace in the usual way.

## Static And Instance Methods

When registering a class:

```java
SaxonExtensionFunctions.from(MyStaticFunctions.class)
```

only public static methods are registered.

When registering an object:

```java
SaxonExtensionFunctions.from(myFunctions)
```

public static methods and public instance methods are registered. Instance
methods are invoked on the supplied object.

## Context Injection

The library uses Saxon's full extension function interface internally. A method
can request Saxon's runtime `XPathContext`, Saxon's compile-time
`StaticContext`, or both by declaring them before ordinary function parameters.

```java
@Namespace(prefix = "ctx", uri = "urn:context-functions")
public final class ContextFunctions {
    
    public static String contextItemString(XPathContext context) {
        return context.getContextItem().getStringValue();
    }
    
    public static String appendToContextItem(XPathContext context, String suffix) {
        return context.getContextItem().getStringValue() + suffix;
    }
    
    public static int xpathVersion(StaticContext staticContext) {
        return staticContext.getXPathVersion();
    }
    
    public static String contextItemAndVersion(XPathContext context, StaticContext staticContext) {
        return context.getContextItem().getStringValue() + ":" + staticContext.getXPathVersion();
    }
    
}
```

The context parameters are injected automatically and are not visible as XPath
arguments:

```xquery
ctx:contextItemString()
ctx:appendToContextItem(' Lovelace')
ctx:xpathVersion()
ctx:contextItemAndVersion()
```

`XPathContext` and `StaticContext` may appear in either order, but only in the
first two Java parameter positions. Ordinary XPath-visible parameters must come
after them. These are valid:

```java
public static String a(XPathContext context, String value) { ... }

public static String b(StaticContext staticContext, String value) { ... }

public static String c(XPathContext context, StaticContext staticContext, String value) { ... }

public static String d(StaticContext staticContext, XPathContext context, String value) { ... }
```

These are rejected:

```java
public static String invalid(String value, XPathContext context) { ... }

public static String alsoInvalid(XPathContext context, String value, StaticContext staticContext) { ... }
```

## Supported Types

The current conversion layer supports these Java parameter and return types:

- `String`
- `boolean` / `Boolean`
- `byte` / `Byte`
- `short` / `Short`
- `int` / `Integer`
- `long` / `Long`
- `float` / `Float`
- `double` / `Double`
- `BigInteger`
- `BigDecimal`
- `URI`
- `XdmValue`
- `XdmItem`
- `XdmMap`
- `XdmNode`

Return values may also be arrays or `Iterable<?>` values containing supported
item types. `null` and `void` are returned as the empty sequence.

`XdmMap` represents an XPath/XSLT 3 map. Its keys are `XdmAtomicValue` instances
and its values are `XdmValue` instances, because XPath map values can be
arbitrary sequences:

```xquery
map(xs:anyAtomicType, item()*)
```

Example:

```java
public static String name(XdmMap map) {
    return map.get("name").itemAt(0).getStringValue();
}

public static XdmMap person() {
    return XdmMap.makeMap(Map.of("name", "Ada"));
}
```

## Overloads

Methods with the same name are supported when their XPath-visible arity differs:

```java
public static String label(String value) {
    return value;
}

public static String label(String value, int count) {
    return value.repeat(count);
}
```

If a method has injected context parameters, those parameters do not count toward
the XPath-visible arity.

`@FunctionName` can also split Java overloads into different XPath function
names:

```java
public static String label(String value) {
    return value;
}

@FunctionName("repeatedLabel")
public static String label(String value, int count) {
    return value.repeat(count);
}
```

These methods are exposed as separate XPath functions:

```xquery
my:label('Ada')
my:repeatedLabel('Ada', 3)
```

Java overloads with the same method name and the same XPath-visible arity are
rejected, even if their Java parameter types differ. XPath function dispatch is
based on function name and arity, not Java overload resolution.

## License

Copyright 2026 Christian Schroeder.

Licensed under the Apache License, Version 2.0. See [LICENSE](LICENSE).
