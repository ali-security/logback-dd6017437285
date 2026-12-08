/**
 * Logback: the reliable, generic, fast and flexible logging framework.
 * Copyright (C) 1999-2015, QOS.ch. All rights reserved.
 *
 * This program and the accompanying materials are dual-licensed under
 * either the terms of the Eclipse Public License v1.0 as published by
 * the Eclipse Foundation
 *
 *   or (per the licensee's choosing)
 *
 * under the terms of the GNU Lesser General Public License version 2.1
 * as published by the Free Software Foundation.
 */
package ch.qos.logback.core.joran.conditional;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Stack;

import ch.qos.logback.core.joran.action.PropertyAction;
import ch.qos.logback.core.joran.spi.ElementSelector;
import ch.qos.logback.core.status.Status;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import ch.qos.logback.core.Context;
import ch.qos.logback.core.ContextBase;
import ch.qos.logback.core.joran.TrivialConfigurator;
import ch.qos.logback.core.joran.action.Action;
import ch.qos.logback.core.joran.action.NOPAction;
import ch.qos.logback.core.joran.action.ext.StackAction;
import ch.qos.logback.core.joran.spi.JoranException;
import ch.qos.logback.core.status.StatusChecker;
import ch.qos.logback.core.testUtil.RandomUtil;
import ch.qos.logback.core.util.CoreTestConstants;
import ch.qos.logback.core.util.StatusPrinter;

import static org.junit.Assert.*;

public class IfThenElseTest {

    Context context = new ContextBase();
    StatusChecker checker = new StatusChecker(context);
    TrivialConfigurator tc;
    int diff = RandomUtil.getPositiveInt();
    static final String CONDITIONAL_DIR_PREFIX = CoreTestConstants.JORAN_INPUT_PREFIX + "conditional/";

    String ki1 = "ki1";
    String val1 = "val1";
    String sysKey = "sysKey";
    String dynaKey = "dynaKey";

    StackAction stackAction = new StackAction();

    @Before
    public void setUp() throws Exception {
        HashMap<ElementSelector, Action> rulesMap = new HashMap<ElementSelector, Action>();
        rulesMap.put(new ElementSelector("x"), new NOPAction());
        rulesMap.put(new ElementSelector("x/stack"), stackAction);
        rulesMap.put(new ElementSelector("x/property"), new PropertyAction());
        rulesMap.put(new ElementSelector("*/if"), new IfAction());
        rulesMap.put(new ElementSelector("*/if/then"), new ThenAction());
        rulesMap.put(new ElementSelector("*/if/then/*"), new NOPAction());
        rulesMap.put(new ElementSelector("*/if/else"), new ElseAction());
        rulesMap.put(new ElementSelector("*/if/else/*"), new NOPAction());

        tc = new TrivialConfigurator(rulesMap);
        tc.setContext(context);
    }

    @After
    public void tearDown() throws Exception {
        StatusPrinter.printIfErrorsOccured(context);
        System.clearProperty(sysKey);
    }

    // CVE-2026-13006: Janino conditions are refused, so every <if> below logs an error
    // and neither its <then> nor its <else> branch runs.
    private void assertRefused() {
        assertTrue(checker.containsMatch(Status.ERROR, IfAction.JANINO_CONDITION_DISALLOWED_MSG));
        assertTrue(checker.containsMatch(Status.ERROR, IfAction.JANINO_CONDITION_DISALLOWED_SEE));
    }

    @Test
    public void ifWithNew() throws JoranException {
        context.putProperty(ki1, val1);
        tc.doConfigure(CONDITIONAL_DIR_PREFIX + "ifNew.xml");
        assertRefused();
        verifyConfig(new String[] { "BEGIN", "END" });
    }

    // CVE-2026-13006: 'new' spelled with a unicode escape slipped past the 'new ' check
    @Test
    public void ifWithNewSlashU() throws JoranException {
        context.putProperty(ki1, val1);
        tc.doConfigure(CONDITIONAL_DIR_PREFIX + "ifNewSlashU.xml");
        verifyConfig(new String[] { "BEGIN", "END" });
        assertRefused();
    }

    // CVE-2026-13006: a tab after 'new' slipped past the 'new ' check
    @Test
    public void ifWithNewTab() throws JoranException {
        context.putProperty(ki1, val1);
        tc.doConfigure(CONDITIONAL_DIR_PREFIX + "ifNewTab.xml");
        verifyConfig(new String[] { "BEGIN", "END" });
        assertRefused();
    }

    // CVE-2026-13006: static method calls (e.g. InitialContext.doLookup) need no 'new' at all
    @Test
    public void ifWithStaticCall() throws JoranException {
        assertNull(System.getProperty(sysKey));
        tc.doConfigure(CONDITIONAL_DIR_PREFIX + "ifStaticCall.xml");
        assertNull(System.getProperty(sysKey));
        verifyConfig(new String[] { "BEGIN", "END" });
        assertRefused();
    }

    @Test
    public void whenContextPropertyIsSet_NoBranchIsEvaluated() throws JoranException {
        context.putProperty(ki1, val1);
        tc.doConfigure(CONDITIONAL_DIR_PREFIX + "if0.xml");
        assertRefused();
        verifyConfig(new String[] { "BEGIN", "END" });
    }

    @Test
    public void whenLocalPropertyIsSet_NoBranchIsEvaluated() throws JoranException {
        tc.doConfigure(CONDITIONAL_DIR_PREFIX + "if_localProperty.xml");
        assertRefused();
        verifyConfig(new String[] { "BEGIN", "END" });
    }

    @Test
    public void whenNoPropertyIsDefined_ElseBranchIsNotEvaluated() throws JoranException {
        tc.doConfigure(CONDITIONAL_DIR_PREFIX + "if0.xml");
        assertRefused();
        verifyConfig(new String[] { "BEGIN", "END" });
    }

    @Test
    public void whenContextPropertyIsSet_NO_ELSE_DEFINED_NoBranchIsEvaluated() throws JoranException {
        context.putProperty(ki1, val1);
        tc.doConfigure(CONDITIONAL_DIR_PREFIX + "ifWithoutElse.xml");
        assertRefused();
        verifyConfig(new String[] { "BEGIN", "END" });
    }

    @Test
    public void nestedIf_OuterIsRefusedAndInnerNeverRuns() throws JoranException {
        tc.doConfigure(CONDITIONAL_DIR_PREFIX + "nestedIf.xml");
        assertRefused();
        verifyConfig(new String[] { "BEGIN", "END" });
    }

    @Test
    public void systemPropertyConditionNoLongerDefinesAContextProperty() throws JoranException {
        assertNull(System.getProperty(sysKey));
        assertNull(context.getProperty(dynaKey));
        tc.doConfigure(CONDITIONAL_DIR_PREFIX + "ifSystem.xml");
        assertRefused();
        assertNull(context.getProperty(dynaKey));
    }

    private void verifyConfig(String[] expected) {
        Stack<String> witness = new Stack<String>();
        witness.addAll(Arrays.asList(expected));
        assertEquals(witness, stackAction.getStack());
    }

}
