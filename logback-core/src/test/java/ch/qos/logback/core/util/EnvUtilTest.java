/**
 * Logback: the reliable, generic, fast and flexible logging framework.
 * Copyright (C) 1999-2023, QOS.ch. All rights reserved.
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
package ch.qos.logback.core.util;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class EnvUtilTest {

    @Test
    public void javaVersion9OrHigher() {
        assertFalse(EnvUtil.isJavaVersion9OrHigher("1.4.2_19"));
        assertFalse(EnvUtil.isJavaVersion9OrHigher("1.5"));
        assertFalse(EnvUtil.isJavaVersion9OrHigher("1.6.0_45"));
        assertFalse(EnvUtil.isJavaVersion9OrHigher("1.7.0_80"));
        assertFalse(EnvUtil.isJavaVersion9OrHigher("1.8.0_202"));

        assertTrue(EnvUtil.isJavaVersion9OrHigher("9"));
        assertTrue(EnvUtil.isJavaVersion9OrHigher("9.0.1"));
        assertTrue(EnvUtil.isJavaVersion9OrHigher("11.0.20"));
        assertTrue(EnvUtil.isJavaVersion9OrHigher("17-ea"));
        assertTrue(EnvUtil.isJavaVersion9OrHigher("21.0.1"));
    }
}
