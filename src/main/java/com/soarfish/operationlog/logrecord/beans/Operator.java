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
