/*
 * SPDX-License-Identifier: Apache-2.0
 * Based on mouzt/mzt-biz-log and adapted for operation-log.
 * The upstream file credits muzhantong. See NOTICE.
 */

package com.soarfish.operationlog.logrecord.aop;

import java.util.List;

record LogRecordOps(String success, String fail, String operator, String prefix, String bizNo,
                    String category, String detail, String condition) {

    List<String> templates() {
        return List.of(success, fail, operator, bizNo, detail, condition);
    }
}
