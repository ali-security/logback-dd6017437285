package ch.qos.logback.core.net;

import ch.qos.logback.core.Context;
import ch.qos.logback.core.spi.ContextAwareImpl;

import java.io.IOException;
import java.io.InputStream;
import java.io.InvalidClassException;
import java.io.ObjectInputStream;
import java.io.ObjectStreamClass;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;

/**
 * HardenedObjectInputStream restricts the set of classes that can be deserialized to a set of
 * explicitly whitelisted classes. This prevents certain type of attacks from being successful.
 *
 * <p>Only a small and fixed set of classes from the "java.lang" and "java.util" packages
 * are always authorized. Classes are matched by their exact name.</p>
 *
 * @author Ceki G&uuml;lc&uuml;
 * @since 1.2.0
 */
public class HardenedObjectInputStream extends ObjectInputStream {

    final List<String> whitelistedClassNames;
    final private static String[] JAVA_CLASSES = new String[] { "java.lang.Boolean",
            "java.lang.Byte",
            "java.lang.Character",
            "java.lang.Double",
            "java.lang.Float",
            "java.lang.Integer",
            "java.lang.Long",
            "java.lang.Number",
            "java.lang.Short",
            "java.lang.String",
            "java.lang.Throwable",
            "java.util.ArrayList",
            "java.util.Collections$EmptyMap",
            "java.util.Collections$UnmodifiableMap",
            "java.util.concurrent.CopyOnWriteArrayList",
            "java.util.HashMap",
            "java.util.LinkedHashMap",

            // MDC property maps in logback-classic 1.2.x are created with
            // Collections.synchronizedMap(new HashMap())
            "java.util.Collections$SynchronizedMap",
            // request header maps in logback-access 1.2.x are created with
            // new TreeMap(String.CASE_INSENSITIVE_ORDER)
            "java.util.TreeMap",
            "java.lang.String$CaseInsensitiveComparator"

            //"java.util.HashSet",
            //"java.util.Hashtable",

            // PASS
            //"java.util.LinkedHashSet",
            //"java.util.LinkedList",
            //"java.util.Stack",
            //"java.util.TreeSet",
            //"java.util.Vector"
    };
    final private static int DEPTH_LIMIT = 16;
    final private static int ARRAY_LIMIT = 10000;
    final private static int ERROR_COUNT_LIMIT = 10;

    final private ContextAwareImpl contextAware;
    final private HashMap<String, Integer> errorMap = new HashMap<String, Integer>();

    public HardenedObjectInputStream(InputStream in, String[] whilelist) throws IOException {
        this(null, in, whilelist);
    }

    public HardenedObjectInputStream(InputStream in, List<String> whitelist) throws IOException {
        this(null, in, whitelist);
    }

    public HardenedObjectInputStream(Context context, InputStream in, String[] whitelistStrings) throws IOException {
        this(context, in, toList(whitelistStrings));
    }

    public HardenedObjectInputStream(Context context, InputStream in, List<String> whitelist) throws IOException {
        super(in);

        if (context != null)
            this.contextAware = new ContextAwareImpl(context, this);
        else
            this.contextAware = null;

        initObjectFilter();
        this.whitelistedClassNames = new ArrayList<String>();
        this.whitelistedClassNames.addAll(whitelist);
    }

    private static List<String> toList(String[] whitelistStrings) {
        List<String> list = new ArrayList<String>();
        if (whitelistStrings != null) {
            for (int i = 0; i < whitelistStrings.length; i++) {
                list.add(whitelistStrings[i]);
            }
        }
        return list;
    }

    private void initObjectFilter() {
        if (ch.qos.logback.core.util.EnvUtil.isJDK9OrHigher()) {
            try {
                ClassLoader classLoader = this.getClass().getClassLoader();
                Class oifClass = classLoader.loadClass("java.io.ObjectInputFilter");
                Class oifConfigClass = classLoader.loadClass("java.io.ObjectInputFilter$Config");
                java.lang.reflect.Method setObjectInputFilterMethod = this.getClass().getMethod("setObjectInputFilter", oifClass);
                java.lang.reflect.Method createFilterMethod = oifConfigClass.getMethod("createFilter", String.class);
                Object filter = createFilterMethod.invoke(null, "maxarray=" + ARRAY_LIMIT + ";maxdepth=" + DEPTH_LIMIT + ";");
                setObjectInputFilterMethod.invoke(this, filter);
            } catch (ClassNotFoundException e) {
                throw new RuntimeException("Failed to initialize object filter", e);
            } catch (java.lang.reflect.InvocationTargetException e) {
                throw new RuntimeException("Failed to initialize object filter", e);
            } catch (NoSuchMethodException e) {
                throw new RuntimeException("Failed to initialize object filter", e);
            } catch (IllegalAccessException e) {
                throw new RuntimeException("Failed to initialize object filter", e);
            }
        }
    }

    @Override
    protected Class<?> resolveClass(ObjectStreamClass anObjectStreamClass) throws IOException, ClassNotFoundException {

        String incomingClassName = anObjectStreamClass.getName();

        if (!isWhitelisted(incomingClassName)) {
            throw new InvalidClassException("Unauthorized deserialization attempt", anObjectStreamClass.getName());
        }

        return super.resolveClass(anObjectStreamClass);
    }

    /**
     * There is no reason to have proxy classes in logback deserialization, so we just
     * throw an exception here to prevent any potential bypasses that could be achieved
     * through proxy classes.
     *
     * @param interfaces the list of interface names that were
     *                deserialized in the proxy class descriptor
     * @return
     * @throws IOException
     * @throws ClassNotFoundException
     */
    @Override
    protected Class<?> resolveProxyClass(String[] interfaces) throws IOException, ClassNotFoundException {
        throw new InvalidClassException("Unauthorized deserialization attempt ", Arrays.toString(interfaces));
    }

    private boolean isWhitelisted(String incomingClassName) {
        for (String javaClass : JAVA_CLASSES) {
            if (incomingClassName.equals(javaClass))
                return true;
        }
        for (String whiteListed : whitelistedClassNames) {
            if (incomingClassName.equals(whiteListed))
                return true;
        }

        Integer previousErrorCount = errorMap.get(incomingClassName);
        int errorCount = (previousErrorCount == null ? 0 : previousErrorCount.intValue()) + 1;
        errorMap.put(incomingClassName, errorCount);
        if (contextAware != null && errorCount < ERROR_COUNT_LIMIT) {
            contextAware.addError("Unauthorized deserialization attempt for class [" + incomingClassName + "]");
            contextAware.addError("If you deem the class to be legitimate, please contact the project maintainers to have it whitelisted.");
        }

        return false;
    }

    protected void addToWhitelist(List<String> additionalAuthorizedClasses) {
        whitelistedClassNames.addAll(additionalAuthorizedClasses);
    }
}
