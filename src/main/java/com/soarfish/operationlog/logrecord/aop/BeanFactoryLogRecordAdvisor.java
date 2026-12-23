/*
 * SPDX-License-Identifier: Apache-2.0
 * Based on mouzt/mzt-biz-log and adapted for operation-log.
 * The upstream file credits mzt. See NOTICE.
 */

package com.soarfish.operationlog.logrecord.aop;

import org.springframework.aop.Pointcut;
import org.springframework.aop.support.AbstractBeanFactoryPointcutAdvisor;

public class BeanFactoryLogRecordAdvisor extends AbstractBeanFactoryPointcutAdvisor {

    private final Pointcut pointcut;

    public BeanFactoryLogRecordAdvisor(LogRecordOperationSource operationSource) {
        this.pointcut = new LogRecordPointcut(operationSource);
    }

    @Override
    public Pointcut getPointcut() {
        return pointcut;
    }
}
