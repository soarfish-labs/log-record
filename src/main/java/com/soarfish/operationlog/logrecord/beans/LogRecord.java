/*
 * SPDX-License-Identifier: Apache-2.0
 * Based on mouzt/mzt-biz-log and adapted for operation-log.
 * See NOTICE for the upstream license and reference.
 */

package com.soarfish.operationlog.logrecord.beans;

import java.time.Instant;

public record LogRecord(
        Integer id,
        String tenant,
        String bizKey,
        String bizNo,
        String operator,
        String action,
        String category,
        Instant createTime,
        String detail) {
}
