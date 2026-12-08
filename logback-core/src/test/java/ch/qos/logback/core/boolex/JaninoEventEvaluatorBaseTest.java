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
package ch.qos.logback.core.boolex;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import ch.qos.logback.core.Context;
import ch.qos.logback.core.ContextBase;
import ch.qos.logback.core.status.Status;
import ch.qos.logback.core.status.StatusChecker;
import ch.qos.logback.core.testUtil.RandomUtil;
import ch.qos.logback.core.util.OptionHelper;

/**
 * Janino based evaluators allow arbitrary code execution from a (compromised)
 * configuration file or an injected variable (CVE-2024-12798). They must
 * refuse to start and must never evaluate the supplied expression.
 */
public class JaninoEventEvaluatorBaseTest {

    static class SimpleJaninoEventEvaluator extends JaninoEventEvaluatorBase<Object> {
        @Override
        protected String getDecoratedExpression() {
            return "return " + getExpression() + ";";
        }

        @Override
        protected String[] getParameterNames() {
            return new String[0];
        }

        @Override
        protected Class<?>[] getParameterTypes() {
            return new Class<?>[0];
        }

        @Override
        protected Object[] getParameterValues(Object event) {
            return new Object[0];
        }
    }

    Context context = new ContextBase();
    StatusChecker checker = new StatusChecker(context);
    SimpleJaninoEventEvaluator evaluator = new SimpleJaninoEventEvaluator();
    String sysKey = "janinoEvaluatorPwned" + RandomUtil.getPositiveInt();
    String exploit = "System.setProperty(\"" + sysKey + "\", \"pwned\") == null";

    @Before
    public void setUp() {
        evaluator.setContext(context);
        evaluator.setName("exploit");
    }

    @After
    public void tearDown() {
        System.clearProperty(sysKey);
    }

    @Test
    public void evaluatorWithMaliciousExpressionDoesNotStart() {
        evaluator.setExpression(exploit);
        evaluator.start();
        assertEvaluatorDisabled();
    }

    @Test
    public void evaluatorWithInjectedVariableExpressionDoesNotStart() {
        // simulates an expression supplied through variable substitution, e.g. an injected environment variable
        context.putProperty("EVIL_EXPRESSION", exploit);
        evaluator.setExpression(OptionHelper.substVars("${EVIL_EXPRESSION}", context));
        evaluator.start();
        assertEvaluatorDisabled();
    }

    @Test
    public void evaluatorWithRuntimeExecDoesNotStart() {
        evaluator.setExpression("java.lang.Runtime.getRuntime().exec(\"touch /tmp/" + sysKey + "\") == null");
        evaluator.start();
        assertFalse(evaluator.isStarted());
        assertTrue(checker.containsMatch(Status.ERROR, "Janino-based event evaluation is disabled"));
    }

    void assertEvaluatorDisabled() {
        assertFalse(evaluator.isStarted());
        assertTrue(checker.containsMatch(Status.ERROR, "Janino-based event evaluation is disabled"));
        try {
            evaluator.evaluate(new Object());
            fail("a disabled evaluator must not evaluate expressions");
        } catch (IllegalStateException expected) {
            // expected
        } catch (EvaluationException e) {
            fail("expression must not have been evaluated: " + e);
        }
        assertNull(System.getProperty(sysKey));
    }
}
