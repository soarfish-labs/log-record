package com.soarfish.operationlog;

import com.soarfish.operationlog.logrecord.annotation.EnableLogRecord;
import com.soarfish.operationlog.logrecord.aop.BeanFactoryLogRecordAdvisor;
import com.soarfish.operationlog.logrecord.aop.LogRecordInterceptor;
import com.soarfish.operationlog.logrecord.service.impl.DefaultFunctionServiceImpl;
import com.soarfish.operationlog.logrecord.service.impl.DefaultLogRecordServiceImpl;
import com.soarfish.operationlog.logrecord.service.impl.DefaultOperatorGetServiceImpl;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

class LogRecordStarterTests {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(ConsumerConfiguration.class);

    @Test
    void registersLogRecordBeansWhenEnabled() {
        contextRunner.withUserConfiguration(EnabledLogRecordConfiguration.class).run(context -> assertThat(context)
                .hasSingleBean(BeanFactoryLogRecordAdvisor.class)
                .hasSingleBean(LogRecordInterceptor.class)
                .hasSingleBean(DefaultFunctionServiceImpl.class)
                .hasSingleBean(DefaultOperatorGetServiceImpl.class)
                .hasSingleBean(DefaultLogRecordServiceImpl.class));
    }

    @Test
    void leavesLogRecordDisabledByDefault() {
        contextRunner.run(context -> assertThat(context)
                .doesNotHaveBean(BeanFactoryLogRecordAdvisor.class)
                .doesNotHaveBean(LogRecordInterceptor.class));
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    static class ConsumerConfiguration {
    }

    @Configuration(proxyBeanMethods = false)
    @EnableLogRecord(tenant = "test")
    static class EnabledLogRecordConfiguration {
    }
}
