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

import java.util.List;
import java.util.Stack;

import ch.qos.logback.core.CoreConstants;
import ch.qos.logback.core.util.EnvUtil;
import org.xml.sax.Attributes;

import ch.qos.logback.core.joran.action.Action;
import ch.qos.logback.core.joran.event.SaxEvent;
import ch.qos.logback.core.joran.spi.ActionException;
import ch.qos.logback.core.joran.spi.InterpretationContext;
import ch.qos.logback.core.joran.spi.Interpreter;
import ch.qos.logback.core.util.OptionHelper;

public class IfAction extends Action {
    private static final String CONDITION_ATTR = "condition";

    public static final String MISSING_JANINO_MSG = "Could not find Janino library on the class path. Skipping conditional processing.";
    public static final String MISSING_JANINO_SEE = "See also " + CoreConstants.CODES_URL + "#ifJanino";

    public static final String NEW_OPERATOR_DISALLOWED_MSG = "The 'condition' attribute may not contain the 'new' operator.";
    public static final String NEW_OPERATOR_DISALLOWED_SEE = "See also " + CoreConstants.CODES_URL + "#conditionNew";

    public static final String JANINO_CONDITION_DISALLOWED_MSG = "Janino-based conditions in <if> elements are disabled. Neither the <then> nor the <else> branch is processed.";
    public static final String JANINO_CONDITION_DISALLOWED_SEE = "See also https://github.com/advisories/GHSA-567r-vvh5-jjr8";

    Stack<IfState> stack = new Stack<IfState>();

    @Override
    public void begin(InterpretationContext ic, String name, Attributes attributes) throws ActionException {

        IfState state = new IfState();
        boolean emptyStack = stack.isEmpty();
        stack.push(state);

        if (!emptyStack) {
            return;
        }

        ic.pushObject(this);
        // Janino-evaluated conditions run arbitrary code from the configuration file
        // (CVE-2026-13006). Upstream 1.5.37 removed them; here every <if> is refused and
        // neither branch is processed.
        state.active = true;
        addError(JANINO_CONDITION_DISALLOWED_MSG);
        addError(JANINO_CONDITION_DISALLOWED_SEE);
    }

    @Override
    public void end(InterpretationContext ic, String name) throws ActionException {

        IfState state = stack.pop();
        if (!state.active) {
            return;
        }

        Object o = ic.peekObject();
        if (o == null) {
            throw new IllegalStateException("Unexpected null object on stack");
        }
        if (!(o instanceof IfAction)) {
            throw new IllegalStateException("Unexpected object of type [" + o.getClass() + "] on stack");
        }

        if (o != this) {
            throw new IllegalStateException("IfAction different then current one on stack");
        }
        ic.popObject();

        if (state.boolResult == null) {
            addError("Failed to determine \"if then else\" result");
            return;
        }

        Interpreter interpreter = ic.getJoranInterpreter();
        List<SaxEvent> listToPlay = state.thenSaxEventList;
        if (!state.boolResult) {
            listToPlay = state.elseSaxEventList;
        }

        // if boolResult==false & missing else, listToPlay may be null
        if (listToPlay != null) {
            // insert past this event
            interpreter.getEventPlayer().addEventsDynamically(listToPlay, 1);
        }

    }

    public void setThenSaxEventList(List<SaxEvent> thenSaxEventList) {
        IfState state = stack.firstElement();
        if (state.active) {
            state.thenSaxEventList = thenSaxEventList;
        } else {
            throw new IllegalStateException("setThenSaxEventList() invoked on inactive IfAction");
        }
    }

    public void setElseSaxEventList(List<SaxEvent> elseSaxEventList) {
        IfState state = stack.firstElement();
        if (state.active) {
            state.elseSaxEventList = elseSaxEventList;
        } else {
            throw new IllegalStateException("setElseSaxEventList() invoked on inactive IfAction");
        }

    }

    private boolean hasNew(String conditionStr) {
        return conditionStr.contains("new ");
    }

    public boolean isActive() {
        if (stack == null)
            return false;
        if (stack.isEmpty())
            return false;
        return stack.peek().active;
    }
}

class IfState {
    Boolean boolResult;
    List<SaxEvent> thenSaxEventList;
    List<SaxEvent> elseSaxEventList;
    boolean active;
}
