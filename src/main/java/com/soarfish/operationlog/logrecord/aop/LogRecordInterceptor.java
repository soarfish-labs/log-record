/*
 * SPDX-License-Identifier: Apache-2.0
 * Based on mouzt/mzt-biz-log and adapted for operation-log.
 * The upstream file credits mzt. See NOTICE.
 */

package com.soarfish.operationlog.logrecord.aop;

import com.soarfish.operationlog.logrecord.beans.LogRecord;
import com.soarfish.operationlog.logrecord.beans.Operator;
import com.soarfish.operationlog.logrecord.context.LogRecordContext;
import com.soarfish.operationlog.logrecord.parse.LogRecordValueParser;
import com.soarfish.operationlog.logrecord.parse.LogRecordValueParser.Evaluation;
import com.soarfish.operationlog.logrecord.parse.LogRecordValueParser.FunctionCall;
import com.soarfish.operationlog.logrecord.service.ILogRecordService;
import com.soarfish.operationlog.logrecord.service.IOperatorGetService;
import org.aopalliance.intercept.MethodInterceptor;
import org.aopalliance.intercept.MethodInvocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.aop.framework.AopProxyUtils;
import org.springframework.util.StringUtils;

import java.lang.reflect.Method;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class LogRecordInterceptor implements MethodInterceptor {

    private static final Logger log = LoggerFactory.getLogger(LogRecordInterceptor.class);

    private final LogRecordOperationSource operationSource;
    private final LogRecordValueParser valueParser;
    private final IOperatorGetService operatorGetService;
    private final ILogRecordService logRecordService;
    private final String tenant;

    public LogRecordInterceptor(LogRecordOperationSource operationSource, LogRecordValueParser valueParser,
                                IOperatorGetService operatorGetService, ILogRecordService logRecordService,
                                String tenant) {
        this.operationSource = operationSource;
        this.valueParser = valueParser;
        this.operatorGetService = operatorGetService;
        this.logRecordService = logRecordService;
        this.tenant = tenant;
    }

    @Override
    public Object invoke(MethodInvocation invocation) throws Throwable {
        Object target = invocation.getThis();
        Class<?> targetClass = AopProxyUtils.ultimateTargetClass(target);
        Method method = invocation.getMethod();
        Object[] arguments = invocation.getArguments();
        List<LogRecordOps> operations = operationSource.computeLogRecordOperations(method, targetClass);

        LogRecordContext.putEmptySpan();
        try {
            Map<FunctionCall, String> beforeValues = captureBeforeValues(operations, target, targetClass, method, arguments);
            Object result;
            try {
                result = invocation.proceed();
            } catch (Throwable businessFailure) {
                recordExecute(operations, target, targetClass, method, arguments, null, businessFailure, beforeValues);
                throw businessFailure;
            }
            recordExecute(operations, target, targetClass, method, arguments, result, null, beforeValues);
            return result;
        } finally {
            LogRecordContext.clear();
        }
    }

    private Map<FunctionCall, String> captureBeforeValues(List<LogRecordOps> operations, Object target,
                                                          Class<?> targetClass, Method method, Object[] arguments) {
        try {
            List<String> templates = new ArrayList<>();
            for (LogRecordOps operation : operations) {
                templates.addAll(operation.templates());
            }
            Evaluation evaluation = valueParser.createEvaluation(target, targetClass, method, arguments, null, "");
            return valueParser.processBeforeExecuteFunctionTemplate(templates, evaluation);
        } catch (Exception ex) {
            log.error("Could not parse log record templates before {}", method, ex);
            return Map.of();
        }
    }

    private void recordExecute(List<LogRecordOps> operations, Object target, Class<?> targetClass, Method method,
                               Object[] arguments, Object result, Throwable businessFailure,
                               Map<FunctionCall, String> beforeValues) {
        for (LogRecordOps operation : operations) {
            String actionTemplate = businessFailure == null ? operation.success() : operation.fail();
            if (!StringUtils.hasText(actionTemplate)) {
                continue;
            }

            try {
                String errorMessage = businessFailure == null ? "" : businessFailure.getMessage();
                Evaluation evaluation = valueParser.createEvaluation(target, targetClass, method, arguments,
                        result, errorMessage);
                if (!valueParser.conditionPassed(operation.condition(), evaluation, beforeValues)) {
                    continue;
                }

                String action = valueParser.processTemplate(actionTemplate, evaluation, beforeValues);
                if (!StringUtils.hasText(action)) {
                    continue;
                }

                String bizNo = valueParser.processTemplate(operation.bizNo(), evaluation, beforeValues);
                if (!StringUtils.hasText(bizNo)) {
                    throw new IllegalArgumentException("Log record bizNo is empty");
                }
                String bizKey = StringUtils.hasText(operation.prefix()) ? operation.prefix() + "_" + bizNo : bizNo;
                String operator = resolveOperator(operation.operator(), evaluation, beforeValues);
                String detail = valueParser.processTemplate(operation.detail(), evaluation, beforeValues);
                logRecordService.record(new LogRecord(null, tenant, bizKey, bizNo, operator, action,
                        operation.category(), Instant.now(), detail));
            } catch (Exception ex) {
                log.error("Could not record operation log for {}", method, ex);
            }
        }
    }

    private String resolveOperator(String template, Evaluation evaluation, Map<FunctionCall, String> beforeValues) {
        String operatorId;
        if (StringUtils.hasText(template)) {
            operatorId = valueParser.processTemplate(template, evaluation, beforeValues);
        } else {
            Operator operator = operatorGetService.getUser();
            operatorId = operator == null ? null : operator.getOperatorId();
        }
        if (!StringUtils.hasText(operatorId)) {
            throw new IllegalArgumentException("Log record operator is empty");
        }
        return operatorId;
    }
}
