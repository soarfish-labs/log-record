package com.soarfish.operationlog.bootdemo;

import com.soarfish.operationlog.logrecord.annotation.EnableLogRecord;
import com.soarfish.operationlog.logrecord.aop.LogRecordInterceptor;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.context.PropertyPlaceholderAutoConfiguration;

import static org.assertj.core.api.Assertions.assertThat;

class SpringBootAutoConfigurationDemoTest {

    @Test
    void startsWithBootAutoConfiguration() {
        try (var context = SpringApplication.run(DemoApplication.class,
                "--spring.main.web-application-type=none")) {
            assertThat(context.getBeansOfType(PropertyPlaceholderAutoConfiguration.class)).hasSize(1);
            assertThat(context.getBeansOfType(LogRecordInterceptor.class)).hasSize(1);
        }
    }

    @SpringBootApplication(proxyBeanMethods = false)
    @EnableLogRecord(tenant = "boot-demo")
    static class DemoApplication {
    }
}
