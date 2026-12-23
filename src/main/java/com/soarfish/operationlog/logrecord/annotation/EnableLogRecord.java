/*
 * SPDX-License-Identifier: Apache-2.0
 * Based on mouzt/mzt-biz-log and adapted for operation-log.
 * The upstream file credits mzt. See NOTICE.
 */

package com.soarfish.operationlog.logrecord.annotation;

import com.soarfish.operationlog.logrecord.starter.LogRecordConfigureSelector;
import org.springframework.context.annotation.AdviceMode;
import org.springframework.context.annotation.Import;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Import(LogRecordConfigureSelector.class)
public @interface EnableLogRecord {

    String tenant();

    boolean proxyTargetClass() default false;

    AdviceMode mode() default AdviceMode.PROXY;
}
