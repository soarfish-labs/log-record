/*
 * SPDX-License-Identifier: Apache-2.0
 * Based on mouzt/mzt-biz-log and adapted for operation-log.
 * The upstream file credits mzt. See NOTICE.
 */

package com.soarfish.operationlog.logrecord.aop;

import com.soarfish.operationlog.logrecord.annotation.LogRecordAnnotation;
import org.springframework.aop.support.AopUtils;
import org.springframework.core.MethodClassKey;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.util.StringUtils;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

public class LogRecordOperationSource {

    private final ConcurrentMap<MethodClassKey, List<LogRecordOps>> operations = new ConcurrentHashMap<>();

    List<LogRecordOps> computeLogRecordOperations(Method method, Class<?> targetClass) {
        MethodClassKey key = new MethodClassKey(method, targetClass);
        return operations.computeIfAbsent(key, ignored -> findOperations(method, targetClass));
    }

    private List<LogRecordOps> findOperations(Method method, Class<?> targetClass) {
        if (!Modifier.isPublic(method.getModifiers())) {
            return List.of();
        }
        Method targetMethod = AopUtils.getMostSpecificMethod(method, targetClass);
        LogRecordAnnotation annotation = AnnotatedElementUtils.findMergedAnnotation(targetMethod, LogRecordAnnotation.class);
        if (annotation == null) {
            return List.of();
        }
        if (!StringUtils.hasText(annotation.success()) && !StringUtils.hasText(annotation.fail())) {
            throw new IllegalStateException("Missing success and fail templates on " + targetMethod);
        }

        String category = StringUtils.hasText(annotation.category()) ? annotation.category() : annotation.prefix();
        return List.of(new LogRecordOps(annotation.success(), annotation.fail(), annotation.operator(),
                annotation.prefix(), annotation.bizNo(), category, annotation.detail(), annotation.condition()));
    }
}
