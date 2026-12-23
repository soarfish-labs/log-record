/*
 * SPDX-License-Identifier: Apache-2.0
 * Based on mouzt/mzt-biz-log and adapted for operation-log.
 * See NOTICE for the upstream license and reference.
 */

package com.soarfish.operationlog.logrecord.service;

import com.soarfish.operationlog.logrecord.beans.LogRecord;

import java.util.List;

@FunctionalInterface
public interface ILogRecordService {

    void record(LogRecord logRecord);

    default List<LogRecord> queryLog(String bizKey) {
        return List.of();
    }

    default List<LogRecord> queryLogByBizNo(String bizNo) {
        return List.of();
    }
}
