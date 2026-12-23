/*
 * SPDX-License-Identifier: Apache-2.0
 * Based on mouzt/mzt-biz-log and adapted for operation-log.
 * The upstream file credits muzhantong. See NOTICE.
 */

package com.soarfish.operationlog.logrecord.starter;

import com.soarfish.operationlog.logrecord.annotation.EnableLogRecord;
import com.soarfish.operationlog.logrecord.aop.BeanFactoryLogRecordAdvisor;
import com.soarfish.operationlog.logrecord.aop.LogRecordInterceptor;
import com.soarfish.operationlog.logrecord.aop.LogRecordOperationSource;
import com.soarfish.operationlog.logrecord.parse.LogRecordValueParser;
import com.soarfish.operationlog.logrecord.parse.ParseFunctionFactory;
import com.soarfish.operationlog.logrecord.service.IFunctionService;
import com.soarfish.operationlog.logrecord.service.ILogRecordService;
import com.soarfish.operationlog.logrecord.service.IOperatorGetService;
import com.soarfish.operationlog.logrecord.service.IParseFunction;
import com.soarfish.operationlog.logrecord.service.impl.DefaultFunctionServiceImpl;
import com.soarfish.operationlog.logrecord.service.impl.DefaultLogRecordServiceImpl;
import com.soarfish.operationlog.logrecord.service.impl.DefaultOperatorGetServiceImpl;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ImportAware;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.annotation.Role;
import org.springframework.core.annotation.AnnotationAttributes;
import org.springframework.core.type.AnnotationMetadata;
import org.springframework.util.Assert;

@Role(BeanDefinition.ROLE_INFRASTRUCTURE)
public class LogRecordProxyAutoConfiguration implements ImportAware {

    private String tenant;

    @Bean
    @Role(BeanDefinition.ROLE_INFRASTRUCTURE)
    static LogRecordOperationSource logRecordOperationSource() {
        return new LogRecordOperationSource();
    }

    @Bean
    @Role(BeanDefinition.ROLE_INFRASTRUCTURE)
    static BeanFactoryLogRecordAdvisor logRecordAdvisor(LogRecordOperationSource operationSource) {
        BeanFactoryLogRecordAdvisor advisor = new BeanFactoryLogRecordAdvisor(operationSource);
        advisor.setAdviceBeanName("logRecordInterceptor");
        return advisor;
    }

    @Bean
    @Role(BeanDefinition.ROLE_INFRASTRUCTURE)
    LogRecordInterceptor logRecordInterceptor(LogRecordOperationSource operationSource,
                                               @Lazy IFunctionService functionService,
                                               @Lazy IOperatorGetService operatorGetService,
                                               @Lazy ILogRecordService logRecordService,
                                               BeanFactory beanFactory) {
        LogRecordValueParser valueParser = new LogRecordValueParser(functionService, beanFactory);
        return new LogRecordInterceptor(operationSource, valueParser, operatorGetService, logRecordService, tenant);
    }

    @Bean
    @ConditionalOnMissingBean(IFunctionService.class)
    IFunctionService functionService(ParseFunctionFactory parseFunctionFactory) {
        return new DefaultFunctionServiceImpl(parseFunctionFactory);
    }

    @Bean
    ParseFunctionFactory parseFunctionFactory(ObjectProvider<IParseFunction> parseFunctions) {
        return new ParseFunctionFactory(parseFunctions.orderedStream().toList());
    }

    @Bean
    @ConditionalOnMissingBean(IOperatorGetService.class)
    IOperatorGetService operatorGetService() {
        return new DefaultOperatorGetServiceImpl();
    }

    @Bean
    @ConditionalOnMissingBean(ILogRecordService.class)
    ILogRecordService recordService() {
        return new DefaultLogRecordServiceImpl();
    }

    @Override
    public void setImportMetadata(AnnotationMetadata importMetadata) {
        AnnotationAttributes attributes = AnnotationAttributes.fromMap(
                importMetadata.getAnnotationAttributes(EnableLogRecord.class.getName()));
        Assert.state(attributes != null, "Missing @EnableLogRecord on " + importMetadata.getClassName());
        this.tenant = attributes.getString("tenant");
    }
}
