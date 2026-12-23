/*
 * SPDX-License-Identifier: Apache-2.0
 * Based on mouzt/mzt-biz-log and adapted for operation-log.
 * The upstream file credits mzt. See NOTICE.
 */

package com.soarfish.operationlog.logrecord.aop;

import org.springframework.aop.support.StaticMethodMatcherPointcut;

import java.lang.reflect.Method;

class LogRecordPointcut extends StaticMethodMatcherPointcut {

    private final LogRecordOperationSource operationSource;

    LogRecordPointcut(LogRecordOperationSource operationSource) {
        this.operationSource = operationSource;
    }

    @Override
    public boolean matches(Method method, Class<?> targetClass) {
        return !operationSource.computeLogRecordOperations(method, targetClass).isEmpty();
    }
}
