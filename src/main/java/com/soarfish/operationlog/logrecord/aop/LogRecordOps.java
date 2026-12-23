package com.soarfish.operationlog.logrecord.aop;

import java.util.List;

record LogRecordOps(String success, String fail, String operator, String prefix, String bizNo,
                    String category, String detail, String condition) {

    List<String> templates() {
        return List.of(success, fail, operator, bizNo, detail, condition);
    }
}
