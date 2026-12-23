/*
 * SPDX-License-Identifier: Apache-2.0
 * Based on mouzt/mzt-biz-log and adapted for operation-log.
 * The upstream file credits mzt. See NOTICE.
 */

package com.soarfish.operationlog.logrecord.parse;

import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.context.expression.AnnotatedElementKey;
import org.springframework.context.expression.BeanFactoryResolver;
import org.springframework.context.expression.CachedExpressionEvaluator;
import org.springframework.expression.EvaluationContext;
import org.springframework.expression.Expression;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class LogRecordExpressionEvaluator extends CachedExpressionEvaluator {

    private final Map<ExpressionKey, Expression> expressionCache = new ConcurrentHashMap<>();
    private final Map<AnnotatedElementKey, Method> targetMethodCache = new ConcurrentHashMap<>();

    public EvaluationContext createEvaluationContext(Object target, Class<?> targetClass, Method method,
                                                     Object[] arguments, Object result, String errorMessage,
                                                     BeanFactory beanFactory) {
        AnnotatedElementKey methodKey = new AnnotatedElementKey(method, targetClass);
        Method targetMethod = targetMethodCache.computeIfAbsent(methodKey,
                key -> AopUtils.getMostSpecificMethod(method, targetClass));
        LogRecordEvaluationContext context = new LogRecordEvaluationContext(target, targetMethod, arguments,
                getParameterNameDiscoverer(), result, errorMessage);
        context.setBeanResolver(new BeanFactoryResolver(beanFactory));
        return context;
    }

    public String parseExpression(String expression, AnnotatedElementKey methodKey, EvaluationContext context) {
        return getExpression(expressionCache, methodKey, expression).getValue(context, String.class);
    }

    public boolean parseCondition(String expression, AnnotatedElementKey methodKey, EvaluationContext context) {
        return Boolean.TRUE.equals(getExpression(expressionCache, methodKey, expression).getValue(context, Boolean.class));
    }
}
