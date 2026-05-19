# Saxon Reflective Extensions

Reflective Java extension function registration for Saxon-HE.

```java
var proc = new Processor(false);

ExtensionFunctions
        .from(MyStaticFunctions.class)
        .registerWith(proc);
```

`from(Class<?>)` registers all public static methods. `from(Object)` registers
public static methods plus public instance methods on the supplied object.

Function classes must declare a namespace:

```java
@Namespace(prefix = "my", uri = "urn:my-functions")
public final class MyStaticFunctions {
    public static String hello(String name) {
        return "Hello " + name;
    }
}
```

The method name becomes the extension function local name.
