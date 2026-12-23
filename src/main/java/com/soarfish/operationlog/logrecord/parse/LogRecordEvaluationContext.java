/*
 * SPDX-License-Identifier: Apache-2.0
 * Based on mouzt/mzt-biz-log and adapted for operation-log.
 * The upstream file credits mzt. See NOTICE.
 */

package com.soarfish.operationlog.logrecord.parse;

import com.soarfish.operationlog.logrecord.context.LogRecordContext;
import org.springframework.context.expression.MethodBasedEvaluationContext;
import org.springframework.core.ParameterNameDiscoverer;

import java.lang.reflect.Method;

class LogRecordEvaluationContext extends MethodBasedEvaluationContext {

    LogRecordEvaluationContext(Object target, Method method, Object[] arguments,
                               ParameterNameDiscoverer parameterNames, Object result, String errorMessage) {
        super(target, method, arguments, parameterNames);
        LogRecordContext.getVariables().forEach(this::setVariable);
        setVariable("_ret", result);
        setVariable("_errorMsg", errorMessage);
    }
}
