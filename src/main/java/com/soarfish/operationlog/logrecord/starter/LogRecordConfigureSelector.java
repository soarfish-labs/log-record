/*
 * SPDX-License-Identifier: Apache-2.0
 * Based on mouzt/mzt-biz-log and adapted for operation-log.
 * The upstream file credits mzt. See NOTICE.
 */

package com.soarfish.operationlog.logrecord.starter;

import com.soarfish.operationlog.logrecord.annotation.EnableLogRecord;
import org.springframework.aop.config.AopConfigUtils;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.context.annotation.AdviceMode;
import org.springframework.context.annotation.AdviceModeImportSelector;
import org.springframework.context.annotation.DeferredImportSelector;
import org.springframework.context.annotation.ImportBeanDefinitionRegistrar;
import org.springframework.core.type.AnnotationMetadata;

public class LogRecordConfigureSelector extends AdviceModeImportSelector<EnableLogRecord>
        implements DeferredImportSelector {

    @Override
    protected String[] selectImports(AdviceMode adviceMode) {
        if (adviceMode != AdviceMode.PROXY) {
            throw new IllegalArgumentException("@EnableLogRecord requires Spring AOP proxy mode");
        }
        return new String[]{LogRecordProxyAutoConfiguration.class.getName(), AutoProxyRegistrar.class.getName()};
    }

    static class AutoProxyRegistrar implements ImportBeanDefinitionRegistrar {

        @Override
        public void registerBeanDefinitions(AnnotationMetadata importMetadata, BeanDefinitionRegistry registry) {
            AopConfigUtils.registerAutoProxyCreatorIfNecessary(registry);
        }
    }
}
