package com.soarfish.operationlog.logrecord.service.impl;

import com.soarfish.operationlog.logrecord.beans.LogRecord;
import com.soarfish.operationlog.logrecord.service.ILogRecordService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class DefaultLogRecordServiceImpl implements ILogRecordService {

    private static final Logger log = LoggerFactory.getLogger(DefaultLogRecordServiceImpl.class);

    @Override
    public void record(LogRecord logRecord) {
        log.info("〖logRecord〗log={}", logRecord);
    }
}
