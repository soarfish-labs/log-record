# Operation Log Spring Boot Starter

基于 Spring AOP 和 SpEL 的注解式操作日志 Starter。业务应用负责启动 Spring 容器和提供自己的配置。

## 接入业务项目

本地开发时，可在 Java 21 环境下对 Starter 工程执行 `mvn install`，然后在业务项目的 `pom.xml` 中添加依赖。

```xml
<dependency>
    <groupId>com.soarfish</groupId>
    <artifactId>operation-log-spring-boot-starter</artifactId>
    <version>0.0.1-SNAPSHOT</version>
</dependency>
```

在业务应用已有的启动类或配置类上添加 `@EnableLogRecord`。下面这段配置放在业务项目中。

```java
import com.soarfish.operationlog.logrecord.annotation.EnableLogRecord;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableLogRecord(tenant = "orders")
public class OrderLogConfiguration {
}
```

在业务 Bean 的方法上使用 `@LogRecordAnnotation` 定义日志模板。

## Spring Bean 生命周期与日志代理装配

```mermaid
flowchart TD
    Start(["业务应用启动 Spring 容器<br/>在启动类或配置类上声明 @EnableLogRecord"])
    Start --> Refresh["AbstractApplicationContext.refresh()<br/>通过 ConfigurationClassPostProcessor 处理 Bean 定义"]
    Refresh --> Select["LogRecordConfigureSelector.selectImports()<br/>处理 @EnableLogRecord 的延后导入"]
    Select --> Config["导入 LogRecordProxyAutoConfiguration<br/>登记操作源、Advisor、拦截器和函数工厂"]
    Select --> Registrar["Spring AutoProxyRegistrar.registerBeanDefinitions()<br/>按 mode 和 proxyTargetClass 注册代理创建器"]
    Config --> Check{"对应接口的 Bean 定义已登记？<br/>分别检查 IFunctionService、IOperatorGetService、ILogRecordService"}
    Check -->|是| Custom["由容器提供业务实现"]
    Check -->|否| Default["注册相应的默认实现"]
    Custom --> BPP["registerBeanPostProcessors()<br/>安装自动代理创建器"]
    Default --> BPP
    Registrar --> BPP

    BPP --> Create["finishBeanFactoryInitialization()<br/>创建单例 Bean，完成实例化、依赖注入和 Aware 回调"]
    Create --> BeforeInit["初始化前处理<br/>配置 Bean 通过 ImportAware.setImportMetadata() 读取 tenant<br/>有 @PostConstruct 时执行"]
    BeforeInit --> Init["执行已配置的初始化回调<br/>afterPropertiesSet() → 自定义 init"]
    Init --> AfterInit["AbstractAutoProxyCreator.postProcessAfterInitialization()<br/>查找该 Bean 适用的 Advisor"]
    AfterInit --> Match{"LogRecordPointcut.matches()<br/>存在匹配的 public 注解方法？"}
    Match -->|是| Proxy["创建并暴露带日志 Advisor 的 Spring AOP 代理"]
    Match -->|否| Normal["按常规流程暴露 Bean"]
    Proxy --> Ready(["Bean 可供调用"])
    Normal --> Ready
    Ready -->|容器关闭| Close["销毁单例 Bean<br/>执行已配置的 @PreDestroy、destroy() 和自定义销毁方法"]
```

| 流程节点 | 对照说明 | 源码入口 |
| --- | --- | --- |
| 启用日志 | 业务项目通过 `@EnableLogRecord` 指定租户并导入选择器。`proxyTargetClass` 默认为 `false`，设为 `true` 时强制使用类代理。 | [EnableLogRecord](src/main/java/com/soarfish/operationlog/logrecord/annotation/EnableLogRecord.java) |
| 导入配置、注册自动代理 | 选择器导入 Spring 的 `AutoProxyRegistrar` 和日志配置类。注册器读取 `mode` 和 `proxyTargetClass`，再调用 `AopConfigUtils.registerAutoProxyCreatorIfNecessary()`。 | [LogRecordConfigureSelector.selectImports()](src/main/java/com/soarfish/operationlog/logrecord/starter/LogRecordConfigureSelector.java#L19) · [Spring AutoProxyRegistrar.registerBeanDefinitions()](https://github.com/spring-projects/spring-framework/blob/main/spring-context/src/main/java/org/springframework/context/annotation/AutoProxyRegistrar.java#L48) |
| 选择默认实现 | `@ConditionalOnMissingBean` 分别控制函数调度、操作人和日志服务的注册。 | [functionService()](src/main/java/com/soarfish/operationlog/logrecord/starter/LogRecordProxyAutoConfiguration.java#L65) · [operatorGetService()](src/main/java/com/soarfish/operationlog/logrecord/starter/LogRecordProxyAutoConfiguration.java#L76) · [recordService()](src/main/java/com/soarfish/operationlog/logrecord/starter/LogRecordProxyAutoConfiguration.java#L82) |
| 读取租户、收集函数 | 配置 Bean 从业务配置的 `@EnableLogRecord` 读取 `tenant`。函数工厂创建时按名称登记容器中的 `IParseFunction`。 | [LogRecordProxyAutoConfiguration.setImportMetadata()](src/main/java/com/soarfish/operationlog/logrecord/starter/LogRecordProxyAutoConfiguration.java#L88) · [LogRecordProxyAutoConfiguration.parseFunctionFactory()](src/main/java/com/soarfish/operationlog/logrecord/starter/LogRecordProxyAutoConfiguration.java#L71) |
| 组装 Advisor 和拦截器 | Advisor 通过 Bean 名称关联 `logRecordInterceptor`。拦截器取得租户、模板解析器和三个服务的 `@Lazy` 引用。 | [LogRecordProxyAutoConfiguration.logRecordAdvisor()](src/main/java/com/soarfish/operationlog/logrecord/starter/LogRecordProxyAutoConfiguration.java#L47) · [LogRecordProxyAutoConfiguration.logRecordInterceptor()](src/main/java/com/soarfish/operationlog/logrecord/starter/LogRecordProxyAutoConfiguration.java#L55) |
| 匹配业务方法 | 定位目标类上的具体方法，读取 `@LogRecordAnnotation`，按方法和目标类缓存 `LogRecordOps`。 | [LogRecordPointcut.matches()](src/main/java/com/soarfish/operationlog/logrecord/aop/LogRecordPointcut.java#L22) · [LogRecordOperationSource.computeLogRecordOperations()](src/main/java/com/soarfish/operationlog/logrecord/aop/LogRecordOperationSource.java#L25) |

上图按常规单例路径绘制。注入点上的 `@Lazy` 让 Spring 在调用依赖时解析引用，依赖 Bean 的实例化时机由它自身的配置和依赖关系决定。 [Spring Bean 生命周期](https://docs.spring.io/spring-framework/reference/core/beans/factory-nature.html) · [Spring @Lazy](https://docs.spring.io/spring-framework/docs/current/javadoc-api/org/springframework/context/annotation/Lazy.html)

## 单次操作日志调用

```mermaid
flowchart TD
    Call(["调用方调用业务方法"]) --> Hit{"经过 Spring 代理并命中日志切点？"}
    Hit -->|否，例如 this 自调用| Direct(["直接执行业务方法"])
    Hit -->|是| Invoke["LogRecordInterceptor.invoke()<br/>读取该方法的 LogRecordOps"]
    Invoke --> Push["LogRecordContext.putEmptySpan()<br/>压入本次调用的变量栈帧"]
    Push --> Before["LogRecordInterceptor.captureBeforeValues()<br/>求值并缓存 executeBefore 函数的结果<br/>捕获前置解析异常时记录错误并继续"]
    Before --> Proceed["MethodInvocation.proceed()<br/>执行业务方法，可用 LogRecordContext.putVariable() 写入变量"]
    Proceed --> Result{"业务抛出异常？"}
    Result -->|否| Success["选择 success，保留原返回值"]
    Result -->|是| Fail["选择 fail，保留原业务异常"]
    Success --> Template{"所选模板有内容？"}
    Fail --> Template
    Template -->|否| Clear
    Template -->|是| Eval["LogRecordExpressionEvaluator.createEvaluationContext()<br/>加入方法参数、栈帧变量、#_ret 和 #_errorMsg"]
    Eval --> Condition{"LogRecordValueParser.conditionPassed()<br/>condition 为空或求值为 true？"}
    Condition -->|否| Clear
    Condition -->|是| Action["LogRecordValueParser.processTemplate()<br/>渲染 action，复用前置值并求值后置函数"]
    Action --> Text{"渲染后的文案有内容？"}
    Text -->|否| Clear
    Text -->|是| Key["解析并校验 bizNo<br/>有 prefix 时拼接 bizKey"]
    Key --> Operator{"LogRecordInterceptor.resolveOperator()<br/>注解指定了 operator？"}
    Operator -->|是| Explicit["解析注解中的 operator 模板"]
    Operator -->|否| Fallback["IOperatorGetService.getUser()<br/>默认示例操作人为 111"]
    Explicit --> Build["校验操作人，解析 detail<br/>组装 LogRecord"]
    Fallback --> Build
    Build --> Save["ILogRecordService.record()<br/>默认输出 SLF4J INFO，或调用业务存储"]
    Eval -.->|模板或条件解析出现 Exception| LogError["LogRecordInterceptor.recordExecute()<br/>捕获并记录日志处理错误"]
    Build -.->|字段解析或校验出现 Exception| LogError
    Save -.->|保存出现 Exception| LogError
    Save --> Clear
    LogError --> Clear

    Clear["finally → LogRecordContext.clear()<br/>弹出当前帧，栈空时移除 ThreadLocal"]
    Clear --> Outcome{"持有原业务异常？"}
    Outcome -->|否| Return(["返回原业务结果"])
    Outcome -->|是| Throw(["重新抛出原业务异常"])
```

| 流程节点 | 对照说明 | 源码入口 |
| --- | --- | --- |
| 进入拦截器、调用业务 | 先取注解配置并压栈，再捕获前置值，随后调用 `invocation.proceed()`。 | [LogRecordInterceptor.invoke()](src/main/java/com/soarfish/operationlog/logrecord/aop/LogRecordInterceptor.java#L51) · [LogRecordContext.putEmptySpan()](src/main/java/com/soarfish/operationlog/logrecord/context/LogRecordContext.java#L53) |
| 捕获前置值 | 执行声明 `executeBefore()` 的函数，按函数名称和表达式保存结果。依赖 `#_ret` 或 `#_errorMsg` 的表达式在业务执行后求值。 | [LogRecordInterceptor.captureBeforeValues()](src/main/java/com/soarfish/operationlog/logrecord/aop/LogRecordInterceptor.java#L75) · [LogRecordValueParser.processBeforeExecuteFunctionTemplate()](src/main/java/com/soarfish/operationlog/logrecord/parse/LogRecordValueParser.java#L51) |
| 选择模板并构造求值上下文 | 按业务结果选择 `success` 或 `fail`。有模板时将方法参数、当前栈帧变量、返回值和异常消息交给 SpEL。 | [LogRecordInterceptor.recordExecute()](src/main/java/com/soarfish/operationlog/logrecord/aop/LogRecordInterceptor.java#L90) · [LogRecordEvaluationContext 构造方法](src/main/java/com/soarfish/operationlog/logrecord/parse/LogRecordEvaluationContext.java#L17) |
| 条件与文案渲染 | 先判断记录条件，再渲染文案。默认函数服务按模板中的函数名查找 `IParseFunction`。 | [LogRecordValueParser.conditionPassed()](src/main/java/com/soarfish/operationlog/logrecord/parse/LogRecordValueParser.java#L99) · [LogRecordValueParser.processTemplate()](src/main/java/com/soarfish/operationlog/logrecord/parse/LogRecordValueParser.java#L70) · [DefaultFunctionServiceImpl.apply()](src/main/java/com/soarfish/operationlog/logrecord/service/impl/DefaultFunctionServiceImpl.java#L22) |
| 确定操作人 | 有 `operator` 时解析模板，省略时调用操作人服务。 | [LogRecordInterceptor.resolveOperator()](src/main/java/com/soarfish/operationlog/logrecord/aop/LogRecordInterceptor.java#L127) · [DefaultOperatorGetServiceImpl.getUser()](src/main/java/com/soarfish/operationlog/logrecord/service/impl/DefaultOperatorGetServiceImpl.java#L15) |
| 保存日志 | 解析字段、构建 `LogRecord` 并调用 `ILogRecordService.record()`。该阶段捕获的 `Exception` 通过 SLF4J 输出。 | [LogRecordInterceptor.recordExecute()](src/main/java/com/soarfish/operationlog/logrecord/aop/LogRecordInterceptor.java#L90) · [DefaultLogRecordServiceImpl.record()](src/main/java/com/soarfish/operationlog/logrecord/service/impl/DefaultLogRecordServiceImpl.java#L19) |
| 清理调用上下文 | `finally` 弹出当前变量栈帧。嵌套的代理调用退出后，外层仍可使用其栈帧中的变量。 | [LogRecordContext.clear()](src/main/java/com/soarfish/operationlog/logrecord/context/LogRecordContext.java#L62) |

订单改址、条件过滤、业务失败和嵌套调用的用法见 [LogRecordIntegrationTests.java](src/test/java/com/soarfish/operationlog/LogRecordIntegrationTests.java)。

## 单步调试 LogRecordDemoTest

在 IDEA 里 Debug `demonstratesSuccessAndFailureLogs()`。测试第 30 行创建 Spring 容器，第 35 行提交一次有效改址，第 36 行再提交一次空地址。下文的 Spring 源码行号以本项目使用的 Spring Framework **7.1.1** 为准。 [测试入口](src/test/java/com/soarfish/operationlog/LogRecordDemoTest.java#L29)

### 1. 从解析 `@EnableLogRecord` 到创建 `orderService` 代理

从测试第 30 行启动 Debug，按表中的首次命中顺序跟进。表里的条件可填到 IDEA 的行断点中，切点和代理工厂断点可设置为命中一次后移除。

| 顺序 | 断点或单步位置 | 条件和关键变量 |
| --- | --- | --- |
| 1 | `ConfigurationClassParser.collectImports()`，`ConfigurationClassParser.java:566` | 条件 `sourceClass.getMetadata().getClassName().endsWith(".EnableLogRecord")`。此时 `sourceClass` 对应启用注解，Step Over 后 `imports` 包含 `LogRecordConfigureSelector`。 |
| 2 | `ConfigurationClassParser.processImports()`，`ConfigurationClassParser.java:594` | 条件 `deferredImportSelector.getClass().getName().endsWith(".LogRecordConfigureSelector")`。`configClass` 对应 `DemoConfiguration`，Spring 将选择器交给延后队列。 |
| 3 | `DefaultDeferredImportSelectorGroup.process()`，`ConfigurationClassParser.java:947` | 条件 `selector.getClass().getName().endsWith(".LogRecordConfigureSelector")`。`metadata.getClassName()` 是 `com.soarfish.operationlog.LogRecordDemoTest$DemoConfiguration`。Step Into 进入 `AdviceModeImportSelector`，在第 67–68 行读取 `mode` 并调用项目选择器。 |
| 4 | [LogRecordConfigureSelector.selectImports()](src/main/java/com/soarfish/operationlog/logrecord/starter/LogRecordConfigureSelector.java#L23)，第 23 行 | `adviceMode = PROXY`。返回 Spring 的 `AutoProxyRegistrar` 和 `LogRecordProxyAutoConfiguration` 两个类名。 |
| 5 | `AutoProxyRegistrar.registerBeanDefinitions()`，`AutoProxyRegistrar.java:62` | `importingClassMetadata` 对应 `DemoConfiguration`，`mode = PROXY`，`proxyTargetClass = false`。`registry` 是 `DefaultListableBeanFactory`，已经有 `orderService` 和 `demoLogStore` 的定义。执行这一行登记 `internalAutoProxyCreator`。 |
| 6 | `PostProcessorRegistrationDelegate.registerBeanPostProcessors()`，`PostProcessorRegistrationDelegate.java:254` | 条件 `"org.springframework.aop.config.internalAutoProxyCreator".equals(ppName)`。Step Over 后 `pp` 是 `InfrastructureAdvisorAutoProxyCreator` 实例。第 261 行将它和这一批有序后处理器一起注册到 BeanFactory。 |
| 7 | `AbstractApplicationContext.finishBeanFactoryInitialization()`，`AbstractApplicationContext.java:984` | 即将调用 `preInstantiateSingletons()`。跟到 `DefaultListableBeanFactory.java:1105` 执行这一行后，本 Demo 的 `beanNames[6]` 是 `orderService`，`beanNames[11]` 是 `LogRecordProxyAutoConfiguration` 的全限定类名。 |
| 8 | [DemoConfiguration.orderService()](src/test/java/com/soarfish/operationlog/LogRecordDemoTest.java#L58)，第 58 行 | 执行 `new OrderService()`。Step Into 到第 92 行的隐式构造器，此时 `this` 是目标对象，第 94 行初始化订单 `1001` 的地址。 |
| 9 | [LogRecordPointcut.matches()](src/main/java/com/soarfish/operationlog/logrecord/aop/LogRecordPointcut.java#L23)，第 23 行 | 条件 `method.getName().equals("changeAddress") && targetClass.getName().endsWith("$OrderService")`。Spring 正在判断日志 Advisor 能否应用于 `changeAddress(String, String)`。 |
| 10 | `DefaultAopProxyFactory.createAopProxy()`，`DefaultAopProxyFactory.java:60` | 条件 `config.getTargetClass() != null && config.getTargetClass().getName().endsWith("$OrderService")`。`config` 是 `ProxyFactory`，有 0 个代理接口、1 个 Advisor，`proxyTargetClass = true`，返回 `ObjenesisCglibAopProxy`。这里是针对当前目标类的代理选择。 |
| 11 | `AbstractBeanFactoryPointcutAdvisor.getAdvice()`，`AbstractBeanFactoryPointcutAdvisor.java:90` | 条件 `"logRecordInterceptor".equals(this.adviceBeanName)`。`this.advice` 还为空。上一层 `AdvisedSupport.java:705` 为获取 Advice 类型触发这次查找，此处按名称调用 `getBean()`。 |
| 12 | `ConstructorResolver.instantiateUsingFactoryMethod()`，`ConstructorResolver.java:402` | 条件 `"logRecordInterceptor".equals(beanName)`。`factoryBeanName` 是 `LogRecordProxyAutoConfiguration` 的全限定类名，Spring 先获取调用实例 `@Bean` 方法所需的配置对象。 |
| 13 | [LogRecordProxyAutoConfiguration.setImportMetadata()](src/main/java/com/soarfish/operationlog/logrecord/starter/LogRecordProxyAutoConfiguration.java#L92)，第 92 行 | `importMetadata` 仍对应 `DemoConfiguration`，`attributes.getString("tenant")` 为 `"demo"`。Step Over 后 `this.tenant` 已填好。 |
| 14 | [LogRecordProxyAutoConfiguration.logRecordInterceptor()](src/main/java/com/soarfish/operationlog/logrecord/starter/LogRecordProxyAutoConfiguration.java#L61)，第 61 行 | 配置 Bean 已初始化完成。`tenant = "demo"`，`valueParser` 已就绪，Spring 调用工厂方法创建 `LogRecordInterceptor`。 |
| 15 | `ObjenesisCglibAopProxy.createProxyClassAndInstance()`，`ObjenesisCglibAopProxy.java:81` | 条件 `proxyInstance.getClass().getSuperclass().getName().endsWith("$OrderService")`。Advice 已取到，代理的回调已设置，即将返回 `OrderService$$SpringCGLIB$$0` 实例。 |
| 16 | `DefaultSingletonBeanRegistry.getSingleton()`，`DefaultSingletonBeanRegistry.java:393` | 条件 `"orderService".equals(beanName)`。`singletonObject` 是刚返回的 CGLIB 代理，执行 `addSingleton()` 将其登记为 `orderService` 单例。 |
| 17 | [demonstratesSuccessAndFailureLogs()](src/test/java/com/soarfish/operationlog/LogRecordDemoTest.java#L33)，第 33 行 | `refresh()` 已返回。测试第 31 行拿到的 `orders` 就是这个 CGLIB 代理，`logStore.records.size() = 0`。 |

跟首次创建时，在代理工厂中直接看 Advisor 的 `adviceBeanName` 字段。在调试器求值 `getAdvice()` 也会触发拦截器创建，会改变第 11–14 步的命中时点。第 12–14 步都在第 8 步开启的外层 `getBean("orderService")` 调用里面。

### 2. 第一次调用生成成功日志

| 顺序 | 断点、单步或日志点 | 关键变量和调用 |
| --- | --- | --- |
| 1 | [demonstratesSuccessAndFailureLogs()](src/test/java/com/soarfish/operationlog/LogRecordDemoTest.java#L35)，第 35 行 | 调用代理的 `changeAddress("1001", "银盏盏小区")`。生成的代理方法在栈里显示为 `OrderService$$SpringCGLIB$$0.changeAddress:-1`。 |
| 2 | [oldAddress 自定义函数的 apply()](src/test/java/com/soarfish/operationlog/LogRecordDemoTest.java#L76)，第 76 行日志点 | `orderNo = "1001"`。业务更新之前，前置函数通过 `orderService.addressOf(orderNo)` 查询旧地址。 |
| 3 | [LogRecordInterceptor.invoke()](src/main/java/com/soarfish/operationlog/logrecord/aop/LogRecordInterceptor.java#L63)，第 63 行 | `beforeValues` 已包含 `FunctionCall[oldAddress, #orderNo] → "金灿灿小区"`。`invocation` 是 `ReflectiveMethodInvocation`，其中 `proxy` 是 CGLIB 对象，`target` 是业务对象。此时拦截器链长度为 `1`，`currentInterceptorIndex = 0`。 |
| 4 | `ReflectiveMethodInvocation.proceed()`，`ReflectiveMethodInvocation.java:146` → `:147` → `:179` | 从拦截器第 63 行 Step Into 到第 146 行。`0 == 1 - 1`，Step Over 到第 147 行，再 Step Into 进入 `invokeJoinpoint()`，停在第 179 行的反射调用。 |
| 5 | [OrderService.changeAddress()](src/test/java/com/soarfish/operationlog/LogRecordDemoTest.java#L105)，第 105 行日志点 | `orderNo = "1001"`，`newAddress = "银盏盏小区"`。执行 `addresses.put(orderNo, newAddress)`，第 106 行返回新地址，后置求值时它对应 `#_ret`。 |
| 6 | [DemoLogStore.record()](src/test/java/com/soarfish/operationlog/LogRecordDemoTest.java#L120)，第 120 行 | 调用栈上层是 `recordExecute():119` 和 `invoke():68`。`logRecord.tenant = "demo"`、`bizKey = "ORDER_1001"`、`operator = "demo-user"`，`action` 是 `配送地址从「金灿灿小区」修改为「银盏盏小区」`。Step Over 到第 121 行后，`records.size()` 从 `0` 变为 `1`。 |
| 7 | [LogRecordContext.clear()](src/main/java/com/soarfish/operationlog/logrecord/context/LogRecordContext.java#L65)，第 65 行日志点 | 从 `LogRecordInterceptor.invoke():71` 的 `finally` 进入。实测弹栈前 `spans.size() = 1`。弹出后栈空，第 67 行移除 `ThreadLocal`。 |

复现时可把第 76、105、65 行的日志点设为不暂停，分别记录 `orderNo`、`orderNo + " -> " + newAddress` 和 `spans.size()`。

### 3. 第二次调用生成失败日志

1. 测试第 36 行传入空地址。第 76 行的前置函数日志点再次命中，随后 `OrderService.changeAddress()` 在第 103 行抛出 `IllegalArgumentException("新地址不能为空")`。 [失败调用](src/test/java/com/soarfish/operationlog/LogRecordDemoTest.java#L36) · [异常位置](src/test/java/com/soarfish/operationlog/LogRecordDemoTest.java#L103)
2. `LogRecordInterceptor.invoke()` 走第 65 行的 `recordExecute()`。调试帧里 `result = null`，`businessFailure` 持有原异常，`actionTemplate = "修改配送地址失败：{{#_errorMsg}}"`，`errorMessage = "新地址不能为空"`。 [拦截器失败分支](src/main/java/com/soarfish/operationlog/logrecord/aop/LogRecordInterceptor.java#L65)
3. 再次停在 `DemoLogStore.record()` 第 120 行，此时 `records.size() = 1`，待写入的 `action` 是 `修改配送地址失败：新地址不能为空`。保存后第 66 行重新抛出原异常，离开 `invoke()` 前先执行第 71 行的 `finally`。第二次弹栈前也只有一帧。测试断言收到原异常并校验两条日志，本次 Debug 退出码为 `0`。 [失败日志写入](src/test/java/com/soarfish/operationlog/LogRecordDemoTest.java#L120)

### 调用树

`文件.java:行号` 标的是该方法中的调用语句或调试停点。`★` 对应上面的断点或单步位置，`◇` 是日志点，`…` 表示省略的框架中间帧。

```text
LogRecordDemoTest.java:29 demonstratesSuccessAndFailureLogs()
├─ LogRecordDemoTest.java:30 new AnnotationConfigApplicationContext(DemoConfiguration.class)
│  └─ AnnotationConfigApplicationContext.java:81 构造器调用 refresh()
│     ├─ AbstractApplicationContext.java:593 invokeBeanFactoryPostProcessors()
│     │  ├─ … ConfigurationClassPostProcessor.processConfigBeanDefinitions()
│     │  │  ├─ :441 调用 ConfigurationClassParser.parse()
│     │  │  │  ├─ 解析 DemoConfiguration
│     │  │  │  │  ├─ ★ ConfigurationClassParser.java:566 collectImports() 读取 @Import
│     │  │  │  │  └─ ★ :594 processImports() 将 LogRecordConfigureSelector 加入延后队列
│     │  │  │  └─ ConfigurationClassParser.java:189 deferredImportSelectorHandler.process()
│     │  │  │     ├─ ★ :947 默认分组调用 selector.selectImports(metadata)
│     │  │  │     │  └─ AdviceModeImportSelector.java:67–68 读取 mode 并调用项目 Selector
│     │  │  │     │     └─ ★ LogRecordConfigureSelector.java:23 返回两个类
│     │  │  │     │        AutoProxyRegistrar、LogRecordProxyAutoConfiguration
│     │  │  │     ├─ :618 保存 Registrar 实例和导入方元数据
│     │  │  │     └─ :623–625 记录导入关系并解析日志配置类
│     │  │  ├─ :453 parse() 返回，调用 reader.loadBeanDefinitions()
│     │  │  │  └─ ConfigurationClassBeanDefinitionReader
│     │  │  │     ├─ :137 loadBeanDefinitionsForBeanMethod() 登记业务 @Bean 定义
│     │  │  │     ├─ :416 调用 Registrar 的 registerBeanDefinitions()
│     │  │  │     │  └─ ★ AutoProxyRegistrar.java:62 registerAutoProxyCreatorIfNecessary()
│     │  │  │     │     └─ AopConfigUtils.java:129 登记 internalAutoProxyCreator 的定义
│     │  │  │     └─ :134、:137 登记日志配置类及其 @Bean 定义
│     │  │  │        ├─ 登记 logRecordAdvisor、logRecordInterceptor
│     │  │  │        └─ 已有 demoLogStore 定义，跳过默认 recordService
│     │  │  └─ :484 保存 ImportRegistry
│     │  └─ ConfigurationClassPostProcessor.java:327 postProcessBeanFactory()
│     │     添加 ImportAwareBeanPostProcessor
│     ├─ AbstractApplicationContext.java:595 registerBeanPostProcessors()
│     │  └─ ★ PostProcessorRegistrationDelegate.java:254 获取自动代理创建器实例
│     │     第 261 行注册这批有序 BeanPostProcessor
│     └─ AbstractApplicationContext.java:611 finishBeanFactoryInitialization()
│        └─ ★ AbstractApplicationContext.java:984 调用 preInstantiateSingletons()
│           └─ DefaultListableBeanFactory.java:1117、:1187、:1221
│              遍历 BeanDefinition 名称列表，调用 getBean("orderService")
│              └─ … DefaultSingletonBeanRegistry.getSingleton()
│                 ├─ :360 调用 singletonFactory.getObject()
│                 │  └─ … AbstractAutowireCapableBeanFactory.doCreateBean()
│                 │     ├─ :552 createBeanInstance()
│                 │     │  └─ ConstructorResolver.java:478 调用无参 @Bean 方法
│                 │     │     └─ ★ LogRecordDemoTest.java:58 orderService() 创建目标对象
│                 │     │        └─ ★ LogRecordDemoTest.java:92 OrderService.<init>()
│                 │     ├─ :589 populateBean()
│                 │     └─ :590 initializeBean()
│                 │        └─ :1820 applyBeanPostProcessorsAfterInitialization()
│                 │           └─ AbstractAutoProxyCreator.java:278 wrapIfNecessary()
│                 │              ├─ :323 获取适用的 Advisor
│                 │              │  └─ … ★ LogRecordPointcut.java:23 matches()
│                 │              │     └─ LogRecordOperationSource.java:27 computeIfAbsent()
│                 │              └─ :326 createProxy()
│                 │                 ├─ … ★ DefaultAopProxyFactory.java:60 选择 CGLIB
│                 │                 └─ CglibAopProxy.buildProxy()
│                 │                    ├─ :206 复制代理配置
│                 │                    │  └─ AdvisedSupport.java:592、:705 读取 Advice 类型
│                 │                    │     └─ ★ AbstractBeanFactoryPointcutAdvisor.java:90
│                 │                    │        getBean("logRecordInterceptor")
│                 │                    │        ├─ ★ ConstructorResolver.java:402
│                 │                    │        │  先获取 LogRecordProxyAutoConfiguration
│                 │                    │        │  └─ ConfigurationClassPostProcessor.java:602
│                 │                    │        │     调用 setImportMetadata()
│                 │                    │        │     └─ ★ LogRecordProxyAutoConfiguration.java:92
│                 │                    │        │        填入 tenant = "demo"
│                 │                    │        └─ ConstructorResolver.java:634 调用 @Bean 方法
│                 │                    │           └─ ★ LogRecordProxyAutoConfiguration.java:61
│                 │                    │              创建 LogRecordInterceptor，返回给 Advisor
│                 │                    └─ :213 创建代理实例
│                 │                       └─ ★ ObjenesisCglibAopProxy.java:81 返回代理
│                 └─ ★ DefaultSingletonBeanRegistry.java:393 addSingleton()
│                    将 CGLIB 代理登记为 orderService 单例
├─ LogRecordDemoTest.java:31 context.getBean(OrderService.class)
├─ ★ LogRecordDemoTest.java:33 检查 orders 是 CGLIB 代理
├─ LogRecordDemoTest.java:35 第一次 orders.changeAddress(...)
│  └─ OrderService$$SpringCGLIB$$0.changeAddress()（生成方法，IDEA 显示第 -1 行）
│     └─ CglibAopProxy.java:727 DynamicAdvisedInterceptor.intercept() → proceed()
│        └─ ReflectiveMethodInvocation.java:168 第一次 proceed() → 进入日志拦截器
│           └─ LogRecordInterceptor.java:51 invoke()
│              ├─ LogRecordInterceptor.java:58 invoke() → putEmptySpan()
│              ├─ LogRecordInterceptor.java:60 invoke() → captureBeforeValues()
│              │  └─ LogRecordInterceptor.java:83 captureBeforeValues() → processBeforeExecuteFunctionTemplate()
│              │     └─ LogRecordValueParser.java:59 processBeforeExecuteFunctionTemplate() → evaluate()
│              │        └─ LogRecordValueParser.java:116 evaluate() → DefaultFunctionServiceImpl.apply()
│              │           └─ DefaultFunctionServiceImpl.java:24 apply() → 自定义函数
│              │              └─ ◇ LogRecordDemoTest.java:76 oldAddress.apply() → addressOf("1001")
│              ├─ ★ LogRecordInterceptor.java:63 invoke() → 第二次 proceed()
│              │  └─ ★ ReflectiveMethodInvocation.java:146 检查链下标，第 147 行调用 invokeJoinpoint()
│              │     └─ ★ ReflectiveMethodInvocation.java:179 invokeJoinpoint() → 反射调用目标
│              │        └─ ◇ LogRecordDemoTest.java:105 OrderService.changeAddress() 写地址，第 106 行返回
│              ├─ LogRecordInterceptor.java:68 invoke() → 成功的 recordExecute()
│              │  └─ LogRecordInterceptor.java:119 recordExecute() → ILogRecordService.record()
│              │     └─ ★ LogRecordDemoTest.java:120 DemoLogStore.record() 写入成功日志
│              └─ LogRecordInterceptor.java:71 invoke() 的 finally → ◇ LogRecordContext.java:65 clear() 弹栈
└─ LogRecordDemoTest.java:36 第二次 orders.changeAddress(...)
   └─ … 经过同一代理进入 LogRecordInterceptor.java:51 invoke()
      ├─ LogRecordInterceptor.java:60 invoke() → captureBeforeValues()
      │  └─ … ◇ LogRecordDemoTest.java:76 oldAddress.apply() 再次查询当前地址
      ├─ LogRecordInterceptor.java:63 invoke() → proceed()
      │  └─ … LogRecordDemoTest.java:103 OrderService.changeAddress() 抛出异常
      ├─ LogRecordInterceptor.java:65 invoke() → 失败的 recordExecute()
      │  └─ LogRecordInterceptor.java:119 recordExecute() → ILogRecordService.record()
      │     └─ ★ LogRecordDemoTest.java:120 DemoLogStore.record() 写入失败日志
      └─ LogRecordInterceptor.java:66 重抛原异常，离开方法前执行第 65 行的 finally
         └─ ◇ LogRecordContext.java:65 clear() 弹栈
```

## 单步调试 Spring Boot 自动配置

在 IDEA 里 Debug `SpringBootAutoConfigurationDemoTest.startsWithBootAutoConfiguration()`。测试通过 `SpringApplication.run()` 启动非 Web 容器。`@SpringBootApplication` 包含 `@EnableAutoConfiguration`，由它导入 Boot 的 `AutoConfigurationImportSelector`。 [测试入口](src/test/java/com/soarfish/operationlog/bootdemo/SpringBootAutoConfigurationDemoTest.java#L15) · [启动配置](src/test/java/com/soarfish/operationlog/bootdemo/SpringBootAutoConfigurationDemoTest.java#L23)

下列行号对应 **Spring Boot 4.2.1** 和 **Spring Framework 7.1.1**。`DeferredImportSelectorGroupingHandler.register()` 把 Selector 挂到组里，后面的 `registerBeanDefinition()` 才把基础包、自动配置类和它的 `@Bean` 定义写入 BeanFactory。

### Spring Boot 自动配置调用树

```text
SpringBootAutoConfigurationDemoTest.java:16  SpringApplication.run(DemoApplication.class)
└─ SpringApplication.java:310  refreshContext(context)
   └─ … AbstractApplicationContext.java:593  invokeBeanFactoryPostProcessors()
      └─ ConfigurationClassPostProcessor.processConfigBeanDefinitions()
         ├─ :441  parser.parse()
         │  ├─ 解析 DemoApplication 的 @SpringBootApplication
         │  │  └─ SpringBootApplication.java:44  发现 @EnableAutoConfiguration
         │  │     ├─ EnableAutoConfiguration.java:65  @AutoConfigurationPackage
         │  │     │  └─ AutoConfigurationPackage.java:30  导入 AutoConfigurationPackages.Registrar
         │  │     │     └─ ConfigurationClassParser.java:618  保存 Registrar 和导入方元数据
         │  │     └─ EnableAutoConfiguration.java:66  导入 AutoConfigurationImportSelector
         │  │        └─ ConfigurationClassParser.java:594  将 Selector 放入延后队列
         │  │
         │  └─ ConfigurationClassParser.java:189  处理延后队列
         │     ├─ :820–821  排序，逐个调用 DeferredImportSelectorGroupingHandler.register()
         │     │  ├─ :839  调用 selector.getImportGroup()
         │     │  │  └─ AutoConfigurationImportSelector.java:148
         │     │  │     返回 AutoConfigurationGroup.class
         │     │  └─ :840–843  以这个 Class 为 key 获取或创建分组，加入 deferredImport
         │     │
         │     └─ :822  调用 processGroupImports()
         │        ├─ :851  调用 grouping.getImports()
         │        │  ├─ :922  对组内的 Selector 调用 group.process()
         │        │  │  └─ AutoConfigurationImportSelector.java:470
         │        │  │     调用 getAutoConfigurationEntry(annotationMetadata)
         │        │  │     ├─ :136 → :191  获取候选类名，调用 ImportCandidates.load()
         │        │  │     │  ├─ ImportCandidates.java:73  拼出 .imports 清单路径
         │        │  │     │  ├─ :92  从类路径查找这个资源
         │        │  │     │  └─ :78  读取清单的类名
         │        │  │     ├─ :137–141  去重、处理排除项、过滤候选类
         │        │  │     └─ :471  将候选和排除项存入 autoConfigurationEntries
         │        │  └─ :925  调用 group.selectImports()
         │        │     └─ AutoConfigurationImportSelector.java:479–491
         │        │        Boot 组汇总候选、统一排除并排序，返回 Import Entry
         │        └─ :855  对 Entry 调用 processImports()
         │           └─ :623–625  记录导入关系，解析选中的自动配置类
         │
         └─ :453  parser.parse() 返回，调用 reader.loadBeanDefinitions()
            └─ ConfigurationClassBeanDefinitionReader
               ├─ 处理 DemoApplication 上保存的 Registrar
               │  └─ :141、:416  调用 registerBeanDefinitions()
               │     └─ AutoConfigurationPackages.java:121–122
               │        第 92 行登记基础包信息，包名为 com.soarfish.operationlog.bootdemo
               └─ 处理选中的自动配置类，以 PropertyPlaceholderAutoConfiguration 为例
                  ├─ :134 → :167  注册配置类本身的 BeanDefinition
                  └─ :137  调用 loadBeanDefinitionsForBeanMethod()
                     ├─ :185  检查 @Bean 方法的注册条件
                     └─ :303  注册 propertySourcesPlaceholderConfigurer 的 BeanDefinition
```

`ConfigurationClassParser.java:925` 调用的是 Boot 内部 **`AutoConfigurationGroup.selectImports()`**，第一条可执行语句在 `AutoConfigurationImportSelector.java:479`。在第 922 行调用 `group.process()` 时，Boot 的组已经通过第 470 行收集了候选配置。

### 按命中顺序跟断点

下表按同一 Boot Demo 的首次命中顺序排列。框架方法会处理多个导入项，给断点加上表中条件更容易跟到这条链。

| 顺序 | 断点或单步位置 | 条件和关键变量 |
| --- | --- | --- |
| 1 | `SpringApplication.run()`，`SpringApplication.java:310` | `context` 已准备好，下一步调用 `refreshContext(context)`。 |
| 2 | `ConfigurationClassParser.collectImports()`，`ConfigurationClassParser.java:566` | 条件 `sourceClass.getMetadata().getClassName().equals("org.springframework.boot.autoconfigure.EnableAutoConfiguration")`。执行这一行把 `AutoConfigurationImportSelector` 收入 `imports`。 |
| 3 | `ConfigurationClassParser.processImports()`，`ConfigurationClassParser.java:618` | 条件 `registrar.getClass().getName().endsWith("AutoConfigurationPackages$Registrar")`。`registrar` 是 Boot 的基础包注册器，Spring 将它和导入方元数据保存到 `configClass`。 |
| 4 | `ConfigurationClassParser.processImports()`，`ConfigurationClassParser.java:594` | 条件 `deferredImportSelector.getClass().getSimpleName().equals("AutoConfigurationImportSelector")`。`configClass` 对应 `DemoApplication`，该 Selector 进入延后队列。 |
| 5 | `DeferredImportSelectorGroupingHandler.register()`，`ConfigurationClassParser.java:840` | 条件 `group != null && group.getName().endsWith("$AutoConfigurationGroup")`。`group` 是 `AutoConfigurationGroup.class`，第 841 行用它作 `groupings` 的 key，第 843 行加入当前 `deferredImport`。 |
| 6 | `DeferredImportSelectorGrouping.getImports()`，`ConfigurationClassParser.java:922` | 条件 `this.group.getClass().getName().endsWith("$AutoConfigurationGroup")`。`this.group` 是 Boot 分组实例，Spring 将当前 Selector 和导入方元数据传给它的 `process()`。 |
| 7 | `AutoConfigurationGroup.process()`，`AutoConfigurationImportSelector.java:470` | `annotationMetadata.getClassName()` 是 `com.soarfish.operationlog.bootdemo.SpringBootAutoConfigurationDemoTest$DemoApplication`。从这里进入 `getAutoConfigurationEntry()`，第 136 行开始获取候选配置类。 |
| 8 | `AutoConfigurationImportSelector.getCandidateConfigurations()`，`AutoConfigurationImportSelector.java:191` | `autoConfigurationAnnotation = AutoConfiguration.class`。Step Into 进入 `ImportCandidates.load()`。 |
| 9 | `ImportCandidates.load()`，`ImportCandidates.java:74` | 条件 `location.equals("META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports")`。第 73 行已经拼好清单路径，第 92 行用类加载器查找同名资源。 |
| 10 | `AutoConfigurationImportSelector.getAutoConfigurationEntry()`，`AutoConfigurationImportSelector.java:141` | 本次启动进入过滤前 `configurations.size() = 12`，其中包含 `PropertyPlaceholderAutoConfiguration`。返回的 `AutoConfigurationEntry` 随后存入组。 |
| 11 | `DeferredImportSelectorGrouping.getImports()`，`ConfigurationClassParser.java:925` | 条件 `this.group.getClass().getName().endsWith("$AutoConfigurationGroup")`。组内的 `process()` 已执行完，Step Into 进入 Boot 分组的无参 `selectImports()`。 |
| 12 | `AutoConfigurationGroup.selectImports()`，`AutoConfigurationImportSelector.java:479` | 本 Demo 的 `autoConfigurationEntries.size() = 1`。接着汇总候选和排除项，在第 491 行排序并生成 `Entry` 列表。 |
| 13 | `DeferredImportSelectorGroupingHandler.processGroupImports()`，`ConfigurationClassParser.java:855` | 条件 `entry.getImportClassName().endsWith(".PropertyPlaceholderAutoConfiguration")`。`entry.getMetadata()` 仍对应 `DemoApplication`，Spring 开始解析这个自动配置类。 |
| 14 | `AutoConfigurationPackages.register()`，`AutoConfigurationPackages.java:92` | `packageNames = [com.soarfish.operationlog.bootdemo]`。`registry` 是 `DefaultListableBeanFactory`，这一行登记名为 `org.springframework.boot.autoconfigure.AutoConfigurationPackages` 的基础包定义。 |
| 15 | `registerBeanDefinitionForImportedConfigurationClass()`，`ConfigurationClassBeanDefinitionReader.java:167` | 条件 `definitionHolder.getBeanName().endsWith(".PropertyPlaceholderAutoConfiguration")`。此时 `definitionHolder` 持有配置类本身的定义，执行这一行把它写入注册表。 |
| 16 | `loadBeanDefinitionsForBeanMethod()`，`ConfigurationClassBeanDefinitionReader.java:303` | 条件 `"propertySourcesPlaceholderConfigurer".equals(beanName)`。`beanDefToRegister.getFactoryMethodName()` 为 `propertySourcesPlaceholderConfigurer`，这一行登记配置类的 `@Bean` 定义。 |
| 17 | [startsWithBootAutoConfiguration()](src/test/java/com/soarfish/operationlog/bootdemo/SpringBootAutoConfigurationDemoTest.java#L18)，第 18 行 | `SpringApplication.run()` 已返回，测试断言容器里有一个 `PropertyPlaceholderAutoConfiguration`。 |

测试启动类也声明了 `@EnableLogRecord(tenant = "boot-demo")`。在项目选择器第 23 行停下，可以对照同一次启动中由显式注解导入日志配置的路径。 [项目选择器](src/main/java/com/soarfish/operationlog/logrecord/starter/LogRecordConfigureSelector.java#L23)

## Spring Boot 自动配置与 `@EnableLogRecord` 对照

下图按 Spring Boot **4.2.1** 和 Spring Framework **7.1.1** 标注。`-` 是 Boot Demo 的自动配置分支，`+` 是 `LogRecordDemoTest` 的显式导入分支，灰色上下文是两条链共用的 Spring 调用。 [Boot 调用树与断点](#单步调试-spring-boot-自动配置) · [日志 Demo 调用树与断点](#单步调试-logrecorddemotest)

```diff
@@ 启动与解析 @Import @@
- SpringBootAutoConfigurationDemoTest.java:16  SpringApplication.run(DemoApplication.class)
- └─ SpringApplication.java:310  refreshContext(context)
+ LogRecordDemoTest.java:30  new AnnotationConfigApplicationContext(DemoConfiguration.class)
+ └─ AnnotationConfigApplicationContext.java:81  构造器调用 refresh()

  AbstractApplicationContext.java:593  invokeBeanFactoryPostProcessors()
  └─ ConfigurationClassPostProcessor.java:441  parser.parse()
     └─ ConfigurationClassParser.java:566  collectImports() 递归读取 @Import
-       ├─ SpringBootApplication.java:44  @EnableAutoConfiguration
-       │  ├─ EnableAutoConfiguration.java:65  @AutoConfigurationPackage
-       │  │  └─ AutoConfigurationPackage.java:30  导入 AutoConfigurationPackages.Registrar
-       │  │     └─ ConfigurationClassParser.java:618  保存 Registrar 和 DemoApplication 元数据
-       │  └─ EnableAutoConfiguration.java:66  @Import(AutoConfigurationImportSelector.class)
-       └─ ConfigurationClassParser.java:594  将 Boot Selector 放入延后队列
+       ├─ LogRecordDemoTest.java:53  @EnableLogRecord(tenant = "demo")
+       │  └─ EnableLogRecord.java:22  @Import(LogRecordConfigureSelector.class)
+       └─ ConfigurationClassParser.java:594  将日志 Selector 放入延后队列
           导入方分别是 DemoApplication 和 DemoConfiguration

@@ 延后队列与分组登记 @@
  ConfigurationClassParser.java:189  本轮普通配置解析收尾
  └─ DeferredImportSelectorHandler.process()
     ├─ :820  排序 deferredImports
     └─ :821  逐个调用 DeferredImportSelectorGroupingHandler.register()
-       ├─ ConfigurationClassParser.java:839  selector.getImportGroup()
-       │  └─ AutoConfigurationImportSelector.java:148  返回 AutoConfigurationGroup.class
-       ├─ ConfigurationClassParser.java:840–842  以组类为 key 获取或创建 Boot 分组
-       └─ :843  grouping.add(deferredImport)，加入 Selector 和导入方
+       ├─ ConfigurationClassParser.java:839  selector.getImportGroup()
+       │  └─ DeferredImportSelector.java:36–37  默认返回 null
+       ├─ ConfigurationClassParser.java:840–842  以当前 deferredImport 为 key
+       │  └─ :871–873  创建 DefaultDeferredImportSelectorGroup
+       └─ :843  grouping.add(deferredImport)，加入 Selector 和导入方

@@ 收集候选、返回并处理导入项 @@
  ConfigurationClassParser.java:822  processGroupImports()
  └─ :851  遍历 groupings，调用 grouping.getImports()
     ├─ :922  对组内的 Selector 调用 group.process(metadata, selector)
-    │  └─ AutoConfigurationGroup.process()
-    │     └─ AutoConfigurationImportSelector.java:470  getAutoConfigurationEntry(metadata)
-    │        ├─ :136  getCandidateConfigurations()
-    │        │  └─ :191  ImportCandidates.load(AutoConfiguration.class, classLoader)
-    │        │     ├─ ImportCandidates.java:73  拼出 .imports 路径
-    │        │     ├─ :92  classLoader.getResources(location)
-    │        │     └─ :78  读取候选类名
-    │        ├─ AutoConfigurationImportSelector.java:137–141  去重、排除、过滤
-    │        │  本次 Demo 到 :141 时 configurations.size() = 12
-    │        └─ :471–473  保存 AutoConfigurationEntry 和各类的导入方元数据
+    │  └─ DefaultDeferredImportSelectorGroup.process()
+    │     ├─ ConfigurationClassParser.java:947  调用 selector.selectImports(metadata)
+    │     │  └─ AdviceModeImportSelector.java:67–68  从 DemoConfiguration 读到 PROXY
+    │     │     └─ LogRecordConfigureSelector.java:23  返回两个类名
+    │     │        AutoProxyRegistrar、LogRecordProxyAutoConfiguration
+    │     └─ ConfigurationClassParser.java:948  为每个类名保存 Entry(metadata, className)
     └─ ConfigurationClassParser.java:925  调用 group.selectImports()
-       └─ AutoConfigurationImportSelector.java:479  进入 Boot 组的无参方法
-          ├─ 本次 Demo 的 autoConfigurationEntries.size() = 1
-          └─ :482–491  汇总候选，统一排除和排序，返回 Import Entry
+       └─ ConfigurationClassParser.java:953–954  默认组返回已经收集好的 imports

  ConfigurationClassParser.java:855  对组返回的每个 Entry 调用 processImports()
- └─ :623–625  记录导入关系并解析自动配置类
-    以 PropertyPlaceholderAutoConfiguration 为例
+ ├─ :618  保存 AutoProxyRegistrar 和 DemoConfiguration 元数据
+ └─ :623–625  记录导入关系并解析 LogRecordProxyAutoConfiguration

@@ 执行 Registrar 与登记 BeanDefinition @@
  ConfigurationClassPostProcessor.java:453  parse() 返回，调用 reader.loadBeanDefinitions()
  └─ ConfigurationClassBeanDefinitionReader
-    ├─ :141、:416  执行 DemoApplication 上保存的 AutoConfigurationPackages.Registrar
-    │  └─ AutoConfigurationPackages.java:121–122  registerBeanDefinitions() → register()
-    │     └─ :92  登记基础包定义，packageNames = [com.soarfish.operationlog.bootdemo]
-    └─ 处理 PropertyPlaceholderAutoConfiguration
-       ├─ :134 → :167  登记配置类本身的 BeanDefinition
-       └─ :137 → :185 → :303  检查条件并登记 propertySourcesPlaceholderConfigurer
+    ├─ :137  先登记 DemoConfiguration 的 orderService、demoLogStore 等 @Bean
+    ├─ :141、:416  执行项目 Selector 返回的 AutoProxyRegistrar
+    │  └─ AutoProxyRegistrar.java:62  mode = PROXY，调用 AopConfigUtils
+    │     └─ AopConfigUtils.java:66、:129  登记 internalAutoProxyCreator
+    │        Bean 类型为 InfrastructureAdvisorAutoProxyCreator
+    └─ 处理 LogRecordProxyAutoConfiguration
+       ├─ :134 → :167  登记日志配置类本身的 BeanDefinition
+       └─ :137、:185、:303  登记 logRecordAdvisor 和 logRecordInterceptor
+          └─ LogRecordProxyAutoConfiguration.java:82
+             已有 demoLogStore，跳过默认 recordService

  ConfigurationClassPostProcessor.java:484  保存 ImportRegistry
  ConfigurationClassPostProcessor.java:327  添加 ImportAwareBeanPostProcessor

@@ 创建 Bean 与完成代理 @@
- AbstractApplicationContext.java:593  仍在处理 BeanFactoryPostProcessor
- ├─ PostProcessorRegistrationDelegate.java:166  getBean("propertySourcesPlaceholderConfigurer")
- │  └─ PropertyPlaceholderAutoConfiguration.java:32  创建占位符后处理器
- └─ PostProcessorRegistrationDelegate.java:178  执行这批有序的 BeanFactoryPostProcessor
+ AbstractApplicationContext.java:595  registerBeanPostProcessors()
+ └─ PostProcessorRegistrationDelegate.java:254、:261  创建并注册自动代理创建器

  AbstractApplicationContext.java:611 → :984  finishBeanFactoryInitialization() → preInstantiateSingletons()
- └─ DefaultListableBeanFactory.java:1221  创建 PropertyPlaceholderAutoConfiguration 配置对象
-    SpringBootAutoConfigurationDemoTest.java:18  断言配置类已进入容器
+ └─ DefaultListableBeanFactory.java:1221  getBean("orderService")
+    ├─ ConstructorResolver.java:478 → LogRecordDemoTest.java:58  创建 OrderService 目标对象
+    ├─ AbstractAutowireCapableBeanFactory.java:1820  执行初始化后处理
+    │  └─ AbstractAutoProxyCreator.java:278  wrapIfNecessary()
+    │     ├─ :323 → LogRecordPointcut.java:23  匹配日志 Advisor
+    │     └─ :326  createProxy()
+    │        ├─ DefaultAopProxyFactory.java:60  选择 CGLIB
+    │        ├─ CglibAopProxy.java:206 → AdvisedSupport.java:705  advisor.getAdvice()
+    │        │  └─ AbstractBeanFactoryPointcutAdvisor.java:90  getBean("logRecordInterceptor")
+    │        │     ├─ ConstructorResolver.java:402  先取日志配置 Bean
+    │        │     │  └─ ConfigurationClassPostProcessor.java:602  setImportMetadata()
+    │        │     │     └─ LogRecordProxyAutoConfiguration.java:92  写入 tenant = "demo"
+    │        │     └─ ConstructorResolver.java:634 → LogRecordProxyAutoConfiguration.java:61
+    │        │        调用实例 @Bean 方法，创建 LogRecordInterceptor
+    │        └─ CglibAopProxy.java:213 → ObjenesisCglibAopProxy.java:81  返回代理
+    └─ DefaultSingletonBeanRegistry.java:393  将代理登记为 orderService 单例
```

## Spring 声明式事务与 `@EnableLogRecord` 对照

下图按 Spring Framework **7.1.1** 标注。`-` 是显式启用 `@EnableTransactionManagement` 的同步事务分支，由 `AbstractPlatformTransactionManager` 的子类管理 `@Transactional` 方法。`+` 是 `LogRecordDemoTest` 的日志分支。两条链都使用 `AdviceMode.PROXY`，灰色上下文是共用的 Spring 调用。 [Spring 声明式事务实现](https://docs.spring.io/spring-framework/reference/data-access/transaction/declarative/tx-decl-explained.html) · [日志 Demo 调用树与断点](#单步调试-logrecorddemotest)

```diff
@@ 启动与解析 @Import @@
- 加载声明了 @EnableTransactionManagement 的业务配置
+ LogRecordDemoTest.java:30、:53  加载带 @EnableLogRecord(tenant = "demo") 的 DemoConfiguration
  AnnotationConfigApplicationContext.java:81  refresh()
  └─ AbstractApplicationContext.java:593 → ConfigurationClassPostProcessor.java:441  parser.parse()
     ├─ ConfigurationClassParser.java:566  collectImports() 递归读取 @Import
-    │  └─ EnableTransactionManagement.java:151  导入 TransactionManagementConfigurationSelector
+    │  └─ EnableLogRecord.java:22  导入 LogRecordConfigureSelector
     └─ ConfigurationClassParser.java:584  处理 ImportSelector
-       ├─ :597  普通 ImportSelector，立即调用 selectImports(metadata)
-       │  └─ AdviceModeImportSelector.java:67–68  读取 PROXY
-       │     └─ TransactionManagementConfigurationSelector.java:38–39
-       │        返回 AutoProxyRegistrar、ProxyTransactionManagementConfiguration
-       └─ ConfigurationClassParser.java:599  递归处理这两个导入项
+       ├─ :594  将 LogRecordConfigureSelector 放入延后队列
+       └─ :189 → :822 → :922  本轮常规配置解析结束后处理默认组
+          ├─ :947 → AdviceModeImportSelector.java:67–68  读取 PROXY
+          │  └─ LogRecordConfigureSelector.java:23  返回 AutoProxyRegistrar、LogRecordProxyAutoConfiguration
+          └─ ConfigurationClassParser.java:925、:953–954 → :855  取出默认组条目，逐个处理导入项

  ConfigurationClassParser.processImports()
  ├─ :618  保存 AutoProxyRegistrar 与导入方的元数据
  └─ :623–625  记录配置类的导入关系并解析该配置类

@@ 登记 BeanDefinition 与自动代理创建器 @@
  ConfigurationClassPostProcessor.java:453  reader.loadBeanDefinitions()
  └─ ConfigurationClassBeanDefinitionReader.java:134、:137、:141  登记配置类和 @Bean，执行 Registrar
-    ├─ 先处理 ProxyTransactionManagementConfiguration
-    │  ├─ AbstractTransactionManagementConfiguration.java:73  transactionAttributeSource
-    │  └─ ProxyTransactionManagementConfiguration.java:33、:49  登记事务 Advisor 和 transactionInterceptor
-    │     Advisor 的 Bean 名为 org.springframework.transaction.config.internalTransactionAdvisor
-    └─ 处理导入方的 @Bean，再执行 AutoProxyRegistrar
+    ├─ 先登记 DemoConfiguration 的 orderService、demoLogStore 等 @Bean
+    ├─ 执行 AutoProxyRegistrar
+    └─ LogRecordProxyAutoConfiguration.java:39–55  登记操作源、logRecordAdvisor 和 logRecordInterceptor
+       :82  已有 demoLogStore，跳过默认 recordService

  ConfigurationClassBeanDefinitionReader.java:416  调用 AutoProxyRegistrar.registerBeanDefinitions()
  └─ AutoProxyRegistrar.java:62 → AopConfigUtils.java:66、:129  登记 internalAutoProxyCreator
     Bean 类型为 InfrastructureAdvisorAutoProxyCreator
  AbstractApplicationContext.java:595 → PostProcessorRegistrationDelegate.java:254、:261
  └─ 创建并注册自动代理创建器

@@ 匹配 Advisor 并创建代理 @@
  AbstractApplicationContext.java:611 → :984  预实例化单例
- ├─ ConfigurationClassPostProcessor.java:602 → AbstractTransactionManagementConfiguration.java:49–51
- │  创建事务配置 Bean 时读取 @EnableTransactionManagement 属性
- └─ ProxyTransactionManagementConfiguration.java:35–42  将 TransactionInterceptor 实例设为 Advice，并设置顺序
+ └─ LogRecordProxyAutoConfiguration.java:47–49  日志 Advisor 按 Bean 名称关联 logRecordInterceptor

  AbstractAutoProxyCreator.java:278、:323  在业务 Bean 的初始化后处理中查找适用的 Advisor
- └─ TransactionAttributeSourcePointcut.java:43–45  通过 TransactionAttributeSource 匹配事务方法
-    ├─ AbstractFallbackTransactionAttributeSource.java:162–173  从目标方法或声明类上查找 @Transactional
-    └─ SpringTransactionAnnotationParser.java:59–90  解析传播行为、隔离级别、回滚规则等事务属性
+ └─ LogRecordPointcut.java:23 → LogRecordOperationSource.java:25  匹配带 @LogRecordAnnotation 的 public 方法

  AbstractAutoProxyCreator.java:326  为命中 Advisor 的业务 Bean 创建代理
+ └─ CglibAopProxy.java:206 → AdvisedSupport.java:705 → AbstractBeanFactoryPointcutAdvisor.java:90
+    按名称获取日志拦截器
+    └─ ConfigurationClassPostProcessor.java:602 → LogRecordProxyAutoConfiguration.java:92
+       配置对象先读入 tenant = "demo"，随后调用实例 @Bean 方法创建日志拦截器

@@ 进入代理与执行业务方法 @@
- 调用容器中的 @Transactional 业务代理
+ LogRecordDemoTest.java:35–36  调用 orderService 代理的 changeAddress()，分别传入有效地址和空地址
  ReflectiveMethodInvocation.java:144–168  proceed() 进入匹配的 MethodInterceptor
- └─ TransactionInterceptor.java:119  invokeWithinTransaction()
-    ├─ TransactionAspectSupport.java:327–328  读取事务属性，选择事务管理器
-    ├─ :354 → :617  调用事务管理器的 getTransaction(txAttr)
-    │  └─ AbstractPlatformTransactionManager.java:362  根据传播行为获取事务状态
-    │     默认 REQUIRED，已有事务时参与其中，否则开启新事务
-    ├─ TransactionAspectSupport.java:662  将 TransactionInfo 绑定到当前线程
-    └─ :360 → TransactionInterceptor.java:122  继续调用 invocation.proceed()
+ └─ LogRecordInterceptor.java:56、:58–60  读取 LogRecordOps，压入变量栈帧并捕获前置值
+    ├─ LogRecordDemoTest.java:76  oldAddress 函数读取订单原地址
+    └─ LogRecordInterceptor.java:63  继续调用 invocation.proceed()
  ReflectiveMethodInvocation.java:147、:179  拦截器链走到末尾，调用目标方法

@@ 正常返回 @@
- TransactionAspectSupport.invokeWithinTransaction()
- ├─ :368 → :735  finally 恢复上一层 TransactionInfo
- └─ :397 → :676  调用事务管理器的 commit(status)，完成后返回业务结果
-    └─ AbstractPlatformTransactionManager.java:723  处理提交请求
-       ├─ :730–742  检查 rollback-only 标记，必要时走回滚分支
-       └─ :776–783  当前状态持有新事务且进入提交分支时，调用具体管理器的 doCommit()
+ LogRecordInterceptor.invoke()
+ ├─ :68 → :94、:100–107  选择 success 模板，带入 #_ret 求值
+ │  └─ :119  满足条件且字段有效时调用 ILogRecordService.record()
+ └─ :69–71  返回业务结果，finally 清理当前变量栈帧

@@ 抛出异常 @@
- TransactionAspectSupport.invokeWithinTransaction()
- ├─ :364 → :694–713  按 rollbackOn(ex) 选择 rollback(status) 或 commit(status)
- │  ├─ DefaultTransactionAttribute.java:169–170  默认 RuntimeException 和 Error 回滚，受检异常走提交路径
- │  │  rollbackFor、noRollbackFor 等规则可以调整默认判定
- │  └─ AbstractPlatformTransactionManager.java:847、:879–895  回滚新事务时调用 doRollback()
- │     参与已有事务时，可将已有事务标为 rollback-only
- └─ :365、:368  事务收尾成功时重抛原异常，finally 恢复上一层 TransactionInfo
+ LogRecordInterceptor.java:65 → :94、:100–107  选择 fail 模板，带入 #_errorMsg 求值，满足条件时保存
+ └─ :66、:71  重抛原异常，finally 清理当前变量栈帧
```

同一个方法同时命中两个 Advisor 时，`order` 值小的拦截器先进入、后退出。日志 Advisor 使用默认的 `Ordered.LOWEST_PRECEDENCE`，事务 Advisor 可通过 `@EnableTransactionManagement(order = ...)` 调整。例如事务拦截器在外层时，受检异常在默认回滚规则下可以先触发 `fail` 日志，随后事务拦截器调用 `commit()`。参与已有事务时，最终提交由外层事务边界决定。 [Spring 事务配置和 Advisor 顺序](https://docs.spring.io/spring-framework/reference/data-access/transaction/declarative/annotations.html)

## 许可证与致谢

本项目采用 [Apache License 2.0](LICENSE)。源码和发布的 Starter JAR 均附带许可证与[上游声明](NOTICE)。

- 操作日志的设计参考了站通在美团技术团队发表的文章。 [《如何优雅地记录操作日志？》](https://tech.meituan.com/2021/09/16/operational-logbook.html)
- 部分日志 API 和实现改编自 `mouzt/mzt-biz-log`，对应源码保留适用的上游作者署名。 [mzt-biz-log 1.0.8](https://github.com/mouzt/mzt-biz-log/tree/1.0.8)
- 仓库随附的 `mvnw` 与 `mvnw.cmd` 来自 Apache Maven Wrapper。 [Maven Wrapper 3.3.4](https://github.com/apache/maven-wrapper/tree/maven-wrapper-3.3.4)
