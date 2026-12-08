package ch.qos.logback.core.net;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InvalidClassException;
import java.io.ObjectOutputStream;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CopyOnWriteArrayList;

import ch.qos.logback.core.Context;
import ch.qos.logback.core.ContextBase;
import ch.qos.logback.core.status.Status;
import ch.qos.logback.core.status.StatusChecker;
import ch.qos.logback.core.util.EnvUtil;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class HardenedObjectInputStreamTest {

    ByteArrayOutputStream bos;
    ObjectOutputStream oos;
    HardenedObjectInputStream inputStream;
    Context context = new ContextBase();
    StatusChecker statusChecker = new StatusChecker(context);
    String[] whitelist = new String[] {Innocent.class.getName()};

    @Before
    public void setUp() throws Exception {
        bos = new ByteArrayOutputStream();
        oos = new ObjectOutputStream(bos);
    }

    @After
    public void tearDown() throws Exception {
    }

    @Test
    public void smoke() throws ClassNotFoundException, IOException {
        Innocent innocent = new Innocent();
        innocent.setAnInt(1);
        innocent.setAnInteger(2);
        innocent.setaString("smoke");
        Innocent back = writeAndRead(innocent);
        assertEquals(innocent, back);
    }



    private Innocent writeAndRead(Innocent innocent) throws IOException, ClassNotFoundException {
        writeObject(oos, innocent);
        ByteArrayInputStream bis = new ByteArrayInputStream(bos.toByteArray());
        inputStream = new HardenedObjectInputStream(context, bis, whitelist);
        Innocent fooBack = (Innocent) inputStream.readObject();
        inputStream.close();
        return fooBack;
    }

    private void writeObject(ObjectOutputStream oos, Object o) throws IOException {
        oos.writeObject(o);
        oos.flush();
        oos.close();
    }

    @Test
    public void denialOfService() throws ClassNotFoundException, IOException {

        if(!EnvUtil.isJDK9OrHigher()) {
            return;
        }

        ByteArrayInputStream bis = new ByteArrayInputStream(payload());
        inputStream = new HardenedObjectInputStream(context, bis, whitelist);
        try {
            inputStream.readObject();
            fail("InvalidClassException expected");
        } catch(InvalidClassException e) {
        }
        finally {
            inputStream.close();
        }
    }

    // classes in java.util are no longer authorized as a whole: PriorityQueue
    // is the entry point of well-known gadget chains (comparator invoked on readObject)
    @Test
    public void priorityQueueIsRejected() throws ClassNotFoundException, IOException {
        PriorityQueue<String> priorityQueue = new PriorityQueue<String>();
        priorityQueue.add("a");
        priorityQueue.add("b");

        assertRejected(priorityQueue, "java.util.PriorityQueue");
        statusChecker.assertContainsMatch(Status.ERROR, "Unauthorized deserialization attempt for class \\[java.util.PriorityQueue\\]");
        statusChecker.assertContainsMatch(Status.ERROR, "If you deem the class to be legitimate, please contact the project maintainers to have it whitelisted.");
        assertEquals(1, statusChecker.matchCount("Unauthorized deserialization attempt for class"));
    }

    // the same restriction applies when no context is available (legacy constructors)
    @Test
    public void priorityQueueIsRejectedWithoutContext() throws ClassNotFoundException, IOException {
        PriorityQueue<String> priorityQueue = new PriorityQueue<String>();
        priorityQueue.add("a");
        priorityQueue.add("b");
        writeObject(oos, priorityQueue);

        inputStream = new HardenedObjectInputStream(new ByteArrayInputStream(bos.toByteArray()), whitelist);
        assertReadIsRejected("java.util.PriorityQueue");

        List<String> whitelistAsList = new ArrayList<String>();
        whitelistAsList.add(Innocent.class.getName());
        inputStream = new HardenedObjectInputStream(new ByteArrayInputStream(bos.toByteArray()), whitelistAsList);
        assertReadIsRejected("java.util.PriorityQueue");

        inputStream = new HardenedObjectInputStream(new ByteArrayInputStream(bos.toByteArray()), (String[]) null);
        assertReadIsRejected("java.util.PriorityQueue");
    }

    // HashSet based payloads allow denial of service attacks when no
    // ObjectInputFilter is available (JDK 8 and older)
    @Test
    public void hashSetIsRejected() throws ClassNotFoundException, IOException {
        Set<String> set = new HashSet<String>();
        set.add("foo");

        assertRejected(set, "java.util.HashSet");
        statusChecker.assertContainsMatch(Status.ERROR, "Unauthorized deserialization attempt for class \\[java.util.HashSet\\]");
    }

    @Test
    public void evilHashSetIsRejectedRegardlessOfJDKVersion() throws ClassNotFoundException, IOException {
        ByteArrayInputStream bis = new ByteArrayInputStream(payload());
        inputStream = new HardenedObjectInputStream(context, bis, whitelist);
        assertReadIsRejected("java.util.HashSet");
    }

    // proxy class descriptors are rejected in resolveProxyClass, before the
    // interfaces they name or the java.lang.reflect.Proxy super class are resolved
    @Test
    public void reflectionProxyIsRejected() throws Exception {
        Object annotationProxy = annotationProxy();

        assertRejected(annotationProxy, proxyInterfaceNames(annotationProxy));
        assertEquals(0, statusChecker.matchCount("Unauthorized deserialization attempt for class"));
    }

    // proxies must be rejected even if the whitelist admits every class
    // referenced by the serialized proxy (whitelist bypass through proxy classes)
    @Test
    public void reflectionProxyIsRejectedEvenIfAllReferencedClassesAreWhitelisted() throws Exception {
        Object annotationProxy = annotationProxy();
        writeObject(oos, annotationProxy);

        List<String> permissiveWhitelist = new ArrayList<String>();
        permissiveWhitelist.add(Innocent.class.getName());
        permissiveWhitelist.add(Proxy.class.getName());
        permissiveWhitelist.add(Proxy.getInvocationHandler(annotationProxy).getClass().getName());
        permissiveWhitelist.add(Test.class.getName());
        permissiveWhitelist.add(Test.None.class.getName());

        inputStream = new HardenedObjectInputStream(context, new ByteArrayInputStream(bos.toByteArray()), permissiveWhitelist);
        assertReadIsRejected(proxyInterfaceNames(annotationProxy));
    }

    // proxies nested in authorized containers are rejected as well
    @Test
    public void reflectionProxyNestedInWhitelistedMapIsRejected() throws Exception {
        Object annotationProxy = annotationProxy();
        HashMap<String, Object> map = new HashMap<String, Object>();
        map.put("key", annotationProxy);

        assertRejected(map, proxyInterfaceNames(annotationProxy));
        assertEquals(0, statusChecker.matchCount("Unauthorized deserialization attempt for class"));
    }

    private Object annotationProxy() throws NoSuchMethodException {
        Object annotationProxy = HardenedObjectInputStreamTest.class.getMethod("smoke").getAnnotation(Test.class);
        assertTrue(Proxy.isProxyClass(annotationProxy.getClass()));
        return annotationProxy;
    }

    private String proxyInterfaceNames(Object proxy) {
        Class<?>[] interfaces = proxy.getClass().getInterfaces();
        String[] interfaceNames = new String[interfaces.length];
        for (int i = 0; i < interfaces.length; i++) {
            interfaceNames[i] = interfaces[i].getName();
        }
        return Arrays.toString(interfaceNames);
    }

    @Test
    public void authorizedJavaClasses() throws ClassNotFoundException, IOException {
        HashMap<String, Object> map = new HashMap<String, Object>();
        map.put("boolean", Boolean.TRUE);
        map.put("byte", Byte.valueOf((byte) 1));
        map.put("character", Character.valueOf('c'));
        map.put("double", Double.valueOf(1.0d));
        map.put("float", Float.valueOf(1.0f));
        map.put("integer", Integer.valueOf(1));
        map.put("long", Long.valueOf(1L));
        map.put("short", Short.valueOf((short) 1));
        map.put("string", "string");

        List<String> arrayList = new ArrayList<String>();
        arrayList.add("a");
        map.put("arrayList", arrayList);
        map.put("copyOnWriteArrayList", new CopyOnWriteArrayList<String>(arrayList));
        map.put("emptyMap", Collections.emptyMap());

        Map<String, String> linkedHashMap = new LinkedHashMap<String, String>();
        linkedHashMap.put("k", "v");
        map.put("linkedHashMap", linkedHashMap);
        map.put("unmodifiableMap", Collections.unmodifiableMap(new HashMap<String, String>(linkedHashMap)));
        map.put("synchronizedMap", Collections.synchronizedMap(new HashMap<String, String>(linkedHashMap)));

        Map<String, String> treeMap = new TreeMap<String, String>(String.CASE_INSENSITIVE_ORDER);
        treeMap.put("Content-Type", "text/plain");
        map.put("treeMap", treeMap);

        writeObject(oos, map);
        inputStream = new HardenedObjectInputStream(context, new ByteArrayInputStream(bos.toByteArray()), whitelist);
        Object back = inputStream.readObject();
        inputStream.close();

        assertEquals(map, back);
        statusChecker.assertIsErrorFree();
    }

    private void assertRejected(Object payload, String expectedRejectedClassName) throws ClassNotFoundException, IOException {
        writeObject(oos, payload);
        inputStream = new HardenedObjectInputStream(context, new ByteArrayInputStream(bos.toByteArray()), whitelist);
        assertReadIsRejected(expectedRejectedClassName);
    }

    private void assertReadIsRejected(String expectedRejectedClassName) throws ClassNotFoundException, IOException {
        try {
            Object o = inputStream.readObject();
            fail("InvalidClassException expected but deserialized " + o.getClass().getName());
        } catch (InvalidClassException e) {
            assertTrue(e.getMessage(), e.getMessage().endsWith(expectedRejectedClassName));
        } finally {
            inputStream.close();
        }
    }

    private byte[] payload() throws IOException {
        Set root = buildEvilHashset();
        writeObject(oos, root);
        return bos.toByteArray();
    }

    private Set buildEvilHashset() {
        Set root = new HashSet();
        Set s1 = root;
        Set s2 = new HashSet();
        for (int i = 0; i < 100; i++) {
            Set t1 = new HashSet();
            Set t2 = new HashSet();
            t1.add("foo"); // make it not equal to t2
            s1.add(t1);
            s1.add(t2);
            s2.add(t1);
            s2.add(t2);
            s1 = t1;
            s2 = t2;
        }
        return root;
    }
}
