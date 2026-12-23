package com.soarfish.operationlog;

import com.soarfish.operationlog.logrecord.annotation.EnableLogRecord;
import com.soarfish.operationlog.logrecord.annotation.LogRecordAnnotation;
import com.soarfish.operationlog.logrecord.beans.LogRecord;
import com.soarfish.operationlog.logrecord.beans.Operator;
import com.soarfish.operationlog.logrecord.service.ILogRecordService;
import com.soarfish.operationlog.logrecord.service.IOperatorGetService;
import com.soarfish.operationlog.logrecord.service.IParseFunction;
import org.junit.jupiter.api.Test;
import org.springframework.aop.support.AopUtils;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LogRecordDemoTest {

    private static final String ORDER_NO = "1001";

    @Test
    void demonstratesSuccessAndFailureLogs() {
        try (var context = new AnnotationConfigApplicationContext(DemoConfiguration.class)) {
            OrderService orders = context.getBean(OrderService.class);
            DemoLogStore logStore = context.getBean(DemoLogStore.class);
            assertThat(AopUtils.isCglibProxy(orders)).isTrue();

            assertThat(orders.changeAddress(ORDER_NO, "银盏盏小区")).isEqualTo("银盏盏小区");
            assertThatThrownBy(() -> orders.changeAddress(ORDER_NO, ""))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("新地址不能为空");

            assertThat(orders.addressOf(ORDER_NO)).isEqualTo("银盏盏小区");
            assertThat(logStore.records).extracting(LogRecord::action).containsExactly(
                    "配送地址从「金灿灿小区」修改为「银盏盏小区」",
                    "修改配送地址失败：新地址不能为空");
            assertThat(logStore.records).allSatisfy(record -> {
                assertThat(record.tenant()).isEqualTo("demo");
                assertThat(record.bizKey()).isEqualTo("ORDER_1001");
                assertThat(record.operator()).isEqualTo("demo-user");
            });
        }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableLogRecord(tenant = "demo")
    static class DemoConfiguration {

        @Bean
        OrderService orderService() {
            return new OrderService();
        }

        @Bean
        IParseFunction oldAddress(OrderService orderService) {
            return new IParseFunction() {
                @Override
                public boolean executeBefore() {
                    return true;
                }

                @Override
                public String functionName() {
                    return "oldAddress";
                }

                @Override
                public String apply(String orderNo) {
                    return orderService.addressOf(orderNo);
                }
            };
        }

        @Bean
        IOperatorGetService demoOperator() {
            return () -> new Operator("demo-user");
        }

        @Bean
        DemoLogStore demoLogStore() {
            return new DemoLogStore();
        }
    }

    static class OrderService {

        private final Map<String, String> addresses = new HashMap<>(Map.of(ORDER_NO, "金灿灿小区"));

        @LogRecordAnnotation(
                prefix = "ORDER",
                bizNo = "{{#orderNo}}",
                success = "配送地址从「{oldAddress{#orderNo}}」修改为「{{#_ret}}」",
                fail = "修改配送地址失败：{{#_errorMsg}}")
        public String changeAddress(String orderNo, String newAddress) {
            if (newAddress == null || newAddress.isBlank()) {
                throw new IllegalArgumentException("新地址不能为空");
            }
            addresses.put(orderNo, newAddress);
            return newAddress;
        }

        public String addressOf(String orderNo) {
            return addresses.get(orderNo);
        }
    }

    static class DemoLogStore implements ILogRecordService {

        private final List<LogRecord> records = new ArrayList<>();

        @Override
        public void record(LogRecord logRecord) {
            records.add(logRecord);
            System.out.printf("[%s] %s  %s%n", logRecord.bizKey(), logRecord.operator(), logRecord.action());
        }
    }
}
