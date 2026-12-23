package com.soarfish.operationlog.logrecord.service;

import com.soarfish.operationlog.logrecord.beans.Operator;

@FunctionalInterface
public interface IOperatorGetService {

    Operator getUser();
}
