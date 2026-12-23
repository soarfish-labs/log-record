/*
 * SPDX-License-Identifier: Apache-2.0
 * Based on mouzt/mzt-biz-log and adapted for operation-log.
 * See NOTICE for the upstream license and reference.
 */

package com.soarfish.operationlog.logrecord.service;

public interface IParseFunction {

    default boolean executeBefore() {
        return false;
    }

    String functionName();

    String apply(String value);
}
