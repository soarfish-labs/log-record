/*
 * SPDX-License-Identifier: Apache-2.0
 * Based on mouzt/mzt-biz-log and adapted for operation-log.
 * The upstream file credits muzhantong. See NOTICE.
 */

package com.soarfish.operationlog.logrecord.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Inherited
@Documented
public @interface LogRecordAnnotation {

    String success();

    String fail() default "";

    String operator() default "";

    String prefix() default "";

    String bizNo();

    String category() default "";

    String detail() default "";

    String condition() default "";
}
