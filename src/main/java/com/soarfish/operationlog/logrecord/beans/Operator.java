/*
 * SPDX-License-Identifier: Apache-2.0
 * Based on mouzt/mzt-biz-log and adapted for operation-log.
 * The upstream file credits muzhantong. See NOTICE.
 */

package com.soarfish.operationlog.logrecord.beans;

public final class Operator {

    private final String operatorId;

    public Operator(String operatorId) {
        this.operatorId = operatorId;
    }

    public String getOperatorId() {
        return operatorId;
    }
}
