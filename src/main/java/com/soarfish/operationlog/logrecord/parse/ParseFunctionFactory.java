/*
 * SPDX-License-Identifier: Apache-2.0
 * Based on mouzt/mzt-biz-log and adapted for operation-log.
 * The upstream file credits muzhantong. See NOTICE.
 */

package com.soarfish.operationlog.logrecord.parse;

import com.soarfish.operationlog.logrecord.service.IParseFunction;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ParseFunctionFactory {

    private final Map<String, IParseFunction> functions = new HashMap<>();

    public ParseFunctionFactory(List<IParseFunction> parseFunctions) {
        for (IParseFunction function : parseFunctions) {
            String name = function.functionName();
            if (StringUtils.hasText(name)) {
                functions.put(name, function);
            }
        }
    }

    public IParseFunction getFunction(String functionName) {
        return functions.get(functionName);
    }

    public boolean isBeforeFunction(String functionName) {
        IParseFunction function = getFunction(functionName);
        return function != null && function.executeBefore();
    }
}
