/*
 * SPDX-License-Identifier: Apache-2.0
 * Based on mouzt/mzt-biz-log and adapted for operation-log.
 * The upstream file credits muzhantong. See NOTICE.
 */

package com.soarfish.operationlog.logrecord.context;

import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

public final class LogRecordContext {

    private static final InheritableThreadLocal<Deque<Map<String, Object>>> SPANS =
            new InheritableThreadLocal<>() {
                @Override
                protected Deque<Map<String, Object>> childValue(Deque<Map<String, Object>> parentValue) {
                    if (parentValue == null) {
                        return null;
                    }
                    Deque<Map<String, Object>> childSpans = new ArrayDeque<>(parentValue.size());
                    for (Map<String, Object> variables : parentValue) {
                        childSpans.addLast(new HashMap<>(variables));
                    }
                    return childSpans;
                }
            };

    private LogRecordContext() {
    }

    public static void putVariable(String name, Object value) {
        Deque<Map<String, Object>> spans = SPANS.get();
        if (spans == null) {
            putEmptySpan();
            spans = SPANS.get();
        }
        spans.getFirst().put(name, value);
    }

    public static Object getVariable(String name) {
        return getVariables().get(name);
    }

    public static Map<String, Object> getVariables() {
        Deque<Map<String, Object>> spans = SPANS.get();
        return spans == null ? Map.of() : Collections.unmodifiableMap(spans.getFirst());
    }

    public static void putEmptySpan() {
        Deque<Map<String, Object>> spans = SPANS.get();
        if (spans == null) {
            spans = new ArrayDeque<>();
            SPANS.set(spans);
        }
        spans.push(new HashMap<>());
    }

    public static void clear() {
        Deque<Map<String, Object>> spans = SPANS.get();
        if (spans != null) {
            spans.pop();
            if (spans.isEmpty()) {
                SPANS.remove();
            }
        }
    }
}
