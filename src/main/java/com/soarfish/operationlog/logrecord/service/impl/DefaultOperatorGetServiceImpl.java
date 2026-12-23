/*
 * SPDX-License-Identifier: Apache-2.0
 * Based on mouzt/mzt-biz-log and adapted for operation-log.
 * The upstream file credits muzhantong. See NOTICE.
 */

package com.soarfish.operationlog.logrecord.service.impl;

import com.soarfish.operationlog.logrecord.beans.Operator;
import com.soarfish.operationlog.logrecord.service.IOperatorGetService;

public class DefaultOperatorGetServiceImpl implements IOperatorGetService {

    @Override
    public Operator getUser() {
        // 与 1.0.8 的示例一致，业务通过 IOperatorGetService 接入登录用户。
        return new Operator("111");
    }
}
