package com.soarfish.operationlog;

import com.soarfish.operationlog.logrecord.annotation.EnableLogRecord;
import com.soarfish.operationlog.logrecord.annotation.LogRecordAnnotation;
import com.soarfish.operationlog.logrecord.beans.LogRecord;
import com.soarfish.operationlog.logrecord.beans.Operator;
import com.soarfish.operationlog.logrecord.context.LogRecordContext;
import com.soarfish.operationlog.logrecord.service.ILogRecordService;
import com.soarfish.operationlog.logrecord.service.IOperatorGetService;
import com.soarfish.operationlog.logrecord.service.IParseFunction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

@SpringBootTest(classes = LogRecordIntegrationTests.LogRecordTestConfiguration.class)
class LogRecordIntegrationTests {

    @Autowired
    private DeliveryService deliveryService;

    @Autowired
    private AddressBook addressBook;

    @Autowired
    private TestLogRecordService records;

    @BeforeEach
    void setUp() {
        records.entries.clear();
        records.failure = null;
        addressBook.addresses.clear();
        addressBook.addresses.put("D-1", "金灿灿小区");
        addressBook.addresses.put("D-2", "备用地址");
    }

    @Test
    void rendersOldAndNewValuesAndIndexesTheRecordByBusinessKey() {
        AddressChange request = new AddressChange("D-1", "D-2", "银盏盏小区$2\\东门", "xiaoming");

        assertThat(deliveryService.modifyAddress(request)).isEqualTo(request.address());

        assertThat(records.queryLog("DELIVERY_D-1")).singleElement().satisfies(record -> {
            assertThat(record.tenant()).isEqualTo("delivery-test");
            assertThat(record.bizNo()).isEqualTo("D-1");
            assertThat(record.operator()).isEqualTo("xiaoming");
            assertThat(record.category()).isEqualTo("ADDRESS");
            assertThat(record.action()).isEqualTo("将配送地址从「金灿灿小区」改为「银盏盏小区$2\\东门」，备用地址为「备用地址」");
            assertThat(record.detail()).isEqualTo("来源：客服工单");
            assertThat(record.createTime()).isNotNull();
        });
        assertThat(records.queryLogByBizNo("D-1")).hasSize(1);
        assertThat(LogRecordContext.getVariables()).isEmpty();
    }

    @Test
    void recordsFailureAndRethrowsTheOriginalException() {
        AddressChange request = new AddressChange("D-1", "D-2", "", "xiaoming");

        assertThat(catchThrowable(() -> deliveryService.modifyAddress(request))).isSameAs(DeliveryService.INVALID_ADDRESS);

        assertThat(records.queryLogByBizNo("D-1")).extracting(LogRecord::action)
                .containsExactly("修改配送地址失败：配送地址为空");
        assertThat(LogRecordContext.getVariables()).isEmpty();
    }

    @Test
    void appliesConditionAndResolvesExplicitOperatorExpressions() {
        assertThat(deliveryService.confirm("D-1", false)).isFalse();
        assertThat(records.entries).isEmpty();

        assertThat(deliveryService.confirm("D-1", true)).isTrue();

        assertThat(records.queryLog("D-1")).singleElement().satisfies(record -> {
            assertThat(record.action()).isEqualTo("确认配送");
            assertThat(record.operator()).isEqualTo("7");
        });
    }

    @Test
    void restoresTheOuterContextAfterANestedAnnotatedCall() {
        deliveryService.dispatch("D-1");

        assertThat(records.queryLogByBizNo("D-1")).extracting(LogRecord::action)
                .containsExactly("选择配送员", "发起配送");
        assertThat(records.entries).extracting(LogRecord::operator).containsOnly("customer-service");
        assertThat(LogRecordContext.getVariables()).isEmpty();
    }

    @Test
    void persistenceErrorsPreserveTheBusinessResultAndException() {
        records.failure = new IllegalStateException("storage unavailable");

        assertThat(deliveryService.confirm("D-1", true)).isTrue();
        AddressChange request = new AddressChange("D-1", "D-2", "", "xiaoming");
        assertThat(catchThrowable(() -> deliveryService.modifyAddress(request))).isSameAs(DeliveryService.INVALID_ADDRESS);
        assertThat(LogRecordContext.getVariables()).isEmpty();
    }

    @Configuration(proxyBeanMethods = false)
    @EnableLogRecord(tenant = "delivery-test")
    static class LogRecordTestConfiguration {

        @Bean
        AddressBook addressBook() {
            return new AddressBook();
        }

        @Bean
        DeliveryService deliveryService(AddressBook addressBook, DispatchService dispatchService) {
            return new DeliveryService(addressBook, dispatchService);
        }

        @Bean
        DispatchService dispatchService() {
            return new DispatchService();
        }

        @Bean
        TestLogRecordService testLogRecordService() {
            return new TestLogRecordService();
        }

        @Bean
        IOperatorGetService testOperatorGetService() {
            return () -> new Operator("customer-service");
        }

        @Bean
        IParseFunction oldAddress(AddressBook addressBook) {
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
                    return addressBook.addresses.get(orderNo);
                }
            };
        }

        @Bean
        IParseFunction displayAddress() {
            return new IParseFunction() {
                @Override
                public String functionName() {
                    return "displayAddress";
                }

                @Override
                public String apply(String address) {
                    return "「" + address + "」";
                }
            };
        }
    }

    record AddressChange(String orderNo, String backupNo, String address, String operator) {
    }

    static class AddressBook {
        private final Map<String, String> addresses = new HashMap<>();
    }

    static class DeliveryService {

        static final IllegalArgumentException INVALID_ADDRESS = new IllegalArgumentException("配送地址为空");

        private final AddressBook addressBook;
        private final DispatchService dispatchService;

        DeliveryService(AddressBook addressBook, DispatchService dispatchService) {
            this.addressBook = addressBook;
            this.dispatchService = dispatchService;
        }

        @LogRecordAnnotation(
                success = "将配送地址从「{oldAddress{#request.orderNo}}」改为{displayAddress{#_ret}}，备用地址为「{oldAddress{#request.backupNo}}」",
                fail = "修改配送地址失败：{{#_errorMsg}}",
                prefix = "DELIVERY",
                bizNo = "#request.orderNo",
                operator = "#request.operator",
                category = "ADDRESS",
                detail = "来源：{{#changeSource}}")
        public String modifyAddress(AddressChange request) {
            if (request.address().isEmpty()) {
                throw INVALID_ADDRESS;
            }
            addressBook.addresses.put(request.orderNo(), request.address());
            LogRecordContext.putVariable("changeSource", "客服工单");
            return request.address();
        }

        @LogRecordAnnotation(success = "确认配送", bizNo = "{{#orderNo}}", condition = "{{{#_ret}[0]}}",
                operator = "#{T(java.lang.String).valueOf(7)}")
        public boolean confirm(String orderNo, boolean confirm) {
            return confirm;
        }

        @LogRecordAnnotation(success = "{{#operation}}", bizNo = "{{#orderNo}}")
        public void dispatch(String orderNo) {
            LogRecordContext.putVariable("operation", "发起配送");
            dispatchService.selectUser(orderNo);
        }
    }

    static class DispatchService {

        @LogRecordAnnotation(success = "{{#operation}}", bizNo = "{{#orderNo}}")
        public void selectUser(String orderNo) {
            LogRecordContext.putVariable("operation", "选择配送员");
        }
    }

    static class TestLogRecordService implements ILogRecordService {

        private final List<LogRecord> entries = new ArrayList<>();
        private RuntimeException failure;

        @Override
        public void record(LogRecord logRecord) {
            if (failure != null) {
                throw failure;
            }
            entries.add(logRecord);
        }

        @Override
        public List<LogRecord> queryLog(String bizKey) {
            return entries.stream().filter(entry -> bizKey.equals(entry.bizKey())).toList();
        }

        @Override
        public List<LogRecord> queryLogByBizNo(String bizNo) {
            return entries.stream().filter(entry -> bizNo.equals(entry.bizNo())).toList();
        }
    }
}
