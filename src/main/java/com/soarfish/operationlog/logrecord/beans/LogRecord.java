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
