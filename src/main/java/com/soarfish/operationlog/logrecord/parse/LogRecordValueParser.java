/*
 * SPDX-License-Identifier: Apache-2.0
 * Based on mouzt/mzt-biz-log and adapted for operation-log.
 * The upstream file credits mzt. See NOTICE.
 */

package com.soarfish.operationlog.logrecord.parse;

import com.soarfish.operationlog.logrecord.service.IFunctionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.context.expression.AnnotatedElementKey;
import org.springframework.expression.EvaluationContext;
import org.springframework.util.StringUtils;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class LogRecordValueParser {

    private static final Logger log = LoggerFactory.getLogger(LogRecordValueParser.class);
    private static final Pattern PLACEHOLDER_START = Pattern.compile("\\{\\s*(\\w*)\\s*\\{|#\\{");
    private static final Pattern OUTCOME_VARIABLE = Pattern.compile("#_(ret|errorMsg)\\b");

    private final LogRecordExpressionEvaluator expressionEvaluator = new LogRecordExpressionEvaluator();
    private final Map<String, List<Placeholder>> templateCache = new ConcurrentHashMap<>();
    private final IFunctionService functionService;
    private final BeanFactory beanFactory;

    public LogRecordValueParser(IFunctionService functionService, BeanFactory beanFactory) {
        this.functionService = functionService;
        this.beanFactory = beanFactory;
    }

    public Evaluation createEvaluation(Object target, Class<?> targetClass, Method method, Object[] arguments,
                                       Object result, String errorMessage) {
        EvaluationContext context = expressionEvaluator.createEvaluationContext(target, targetClass, method,
                arguments, result, errorMessage, beanFactory);
        return new Evaluation(new AnnotatedElementKey(method, targetClass), context);
    }

    public Map<FunctionCall, String> processBeforeExecuteFunctionTemplate(Collection<String> templates,
                                                                         Evaluation evaluation) {
        Map<FunctionCall, String> values = new HashMap<>();
        for (String template : templates) {
            for (Placeholder placeholder : placeholders(template)) {
                FunctionCall call = placeholder.call();
                if (!values.containsKey(call) && isBeforeFunction(call)) {
                    try {
                        values.put(call, evaluate(call, evaluation));
                    } catch (Exception ex) {
                        values.put(call, null);
                        log.error("Could not evaluate log record function {} before execution", call.name(), ex);
                    }
                }
            }
        }
        return values;
    }

    public String processTemplate(String template, Evaluation evaluation, Map<FunctionCall, String> beforeValues) {
        List<Placeholder> placeholders = placeholders(template);
        if (placeholders.isEmpty()) {
            String expression = template.strip();
            if (expression.startsWith("#") || expression.startsWith("T(")) {
                return Objects.toString(parseExpression(expression, evaluation), "");
            }
            return template;
        }

        StringBuilder result = new StringBuilder();
        int start = 0;
        for (Placeholder placeholder : placeholders) {
            result.append(template, start, placeholder.start());
            FunctionCall call = placeholder.call();
            if (isBeforeFunction(call)) {
                String value = beforeValues.get(call);
                if (value == null) {
                    throw new IllegalStateException("Missing pre-execution value for log record function " + call.name());
                }
                result.append(value);
            } else {
                result.append(evaluate(call, evaluation));
            }
            start = placeholder.end();
        }
        return result.append(template, start, template.length()).toString();
    }

    public boolean conditionPassed(String condition, Evaluation evaluation, Map<FunctionCall, String> beforeValues) {
        if (!StringUtils.hasText(condition)) {
            return true;
        }
        if (placeholders(condition).isEmpty()) {
            return expressionEvaluator.parseCondition(condition, evaluation.methodKey(), evaluation.context());
        }
        return Boolean.parseBoolean(processTemplate(condition, evaluation, beforeValues).strip());
    }

    private boolean isBeforeFunction(FunctionCall call) {
        return !call.name().isEmpty() && !OUTCOME_VARIABLE.matcher(call.expression()).find()
                && functionService.beforeFunction(call.name());
    }

    private String evaluate(FunctionCall call, Evaluation evaluation) {
        String value = parseExpression(call.expression(), evaluation);
        return Objects.toString(call.name().isEmpty() ? value : functionService.apply(call.name(), value), "");
    }

    private String parseExpression(String expression, Evaluation evaluation) {
        return expressionEvaluator.parseExpression(expression, evaluation.methodKey(), evaluation.context());
    }

    private List<Placeholder> placeholders(String template) {
        return templateCache.computeIfAbsent(template, LogRecordValueParser::findPlaceholders);
    }

    private static List<Placeholder> findPlaceholders(String template) {
        List<Placeholder> placeholders = new ArrayList<>();
        Matcher starts = PLACEHOLDER_START.matcher(template);
        int cursor = 0;
        while (starts.find(cursor)) {
            String functionName = starts.group(1);
            int closing = findClosingBrace(template, starts.end());
            int end = closing + 1;
            if (functionName != null) {
                if (end == template.length() || template.charAt(end) != '}') {
                    throw new IllegalArgumentException("Invalid log record placeholder ending at " + end);
                }
                end++;
            }
            FunctionCall call = new FunctionCall(Objects.toString(functionName, ""),
                    template.substring(starts.end(), closing).strip());
            placeholders.add(new Placeholder(starts.start(), end, call));
            cursor = end;
        }
        return List.copyOf(placeholders);
    }

    private static int findClosingBrace(String template, int start) {
        int depth = 0;
        char quote = 0;
        for (int i = start; i < template.length(); i++) {
            char current = template.charAt(i);
            if (quote != 0) {
                if (current == quote) {
                    quote = 0;
                }
            } else if (current == '\'' || current == '"') {
                quote = current;
            } else if (current == '{') {
                depth++;
            } else if (current == '}') {
                if (depth == 0) {
                    return i;
                }
                depth--;
            }
        }
        throw new IllegalArgumentException("Unclosed log record placeholder at " + start);
    }

    public record Evaluation(AnnotatedElementKey methodKey, EvaluationContext context) {
    }

    public record FunctionCall(String name, String expression) {
    }

    private record Placeholder(int start, int end, FunctionCall call) {
    }
}
