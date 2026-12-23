/*
 * SPDX-License-Identifier: Apache-2.0
 * Based on mouzt/mzt-biz-log and adapted for operation-log.
 * The upstream file credits muzhantong. See NOTICE.
 */

package com.soarfish.operationlog.logrecord.service;

import com.soarfish.operationlog.logrecord.beans.Operator;

@FunctionalInterface
public interface IOperatorGetService {

    Operator getUser();
}
