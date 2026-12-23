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

在 IDEA 里 Debug `demonstratesSuccessAndFailureLogs()`。测试第 30 行创建 Spring 容器，第 35 行提交一次有效改址，第 36 行再提交一次空地址。下文的 Spring 源码行号以本项目使用的 Spring Framework **7.1.1** 为准，示例值来自这次实际调试。 [测试入口](src/test/java/com/soarfish/operationlog/LogRecordDemoTest.java#L29)

### 1. 创建 Bean 和生成代理

| 顺序 | 断点或单步位置 | 现场观察 |
| --- | --- | --- |
| 1 | `AbstractApplicationContext.finishBeanFactoryInitialization()`，`AbstractApplicationContext.java:984` | 即将执行 `beanFactory.preInstantiateSingletons()`。`beanFactory` 已登记 `orderService`、`logRecordAdvisor`、`logRecordInterceptor` 和 `org.springframework.aop.config.internalAutoProxyCreator`。 |
| 2 | [DemoConfiguration.orderService()](src/test/java/com/soarfish/operationlog/LogRecordDemoTest.java#L58)，第 58 行 | Spring 调用 `@Bean` 工厂方法，执行 `return new OrderService()`。 |
| 3 | [OrderService 隐式构造器](src/test/java/com/soarfish/operationlog/LogRecordDemoTest.java#L92)，第 92 行 | 在第 58 行 Step Into，调试器将构造器映射到第 92 行的类声明。此时 `this` 的类型是 `OrderService`，第 94 行初始化 `1001` 的地址。 |
| 4 | [LogRecordPointcut.matches()](src/main/java/com/soarfish/operationlog/logrecord/aop/LogRecordPointcut.java#L23)，第 23 行 | `method` 是 `changeAddress(String, String)`，`targetClass` 是 `OrderService`。Spring 正在判断日志 Advisor 能否应用到这个 Bean。 |
| 5 | `DefaultAopProxyFactory.createAopProxy()`，`DefaultAopProxyFactory.java:60` | `config` 是 `ProxyFactory`，显示 `0 interfaces`、`1 advisors`、`proxyTargetClass=true`。唯一的 Advisor 指向 `logRecordInterceptor`，此处分支返回 `ObjenesisCglibAopProxy`。 |
| 6 | [demonstratesSuccessAndFailureLogs()](src/test/java/com/soarfish/operationlog/LogRecordDemoTest.java#L33)，第 33 行 | 第 31 行 `context.getBean(OrderService.class)` 返回的 `orders` 类型是 `OrderService$$SpringCGLIB$$0`。此时 `logStore.records.size()` 为 `0`。 |

切点会匹配多个 Bean 和方法。复现这次停点时，在 `LogRecordPointcut.java:23` 使用条件 `method.getName().equals("changeAddress") && targetClass.getName().endsWith("$OrderService")`。在 `DefaultAopProxyFactory.java:60` 使用条件 `config.getTargetClass() != null && config.getTargetClass().getName().endsWith("$OrderService")`。两个断点都可以设置为命中一次后移除。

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

`文件.java:行号` 标的是该方法中的调用语句或调试停点。`★` 是实测断点或单步停点，`◇` 是实测日志点，`…` 表示省略的框架中间帧。

```text
LogRecordDemoTest.java:29 demonstratesSuccessAndFailureLogs()
├─ LogRecordDemoTest.java:30 new AnnotationConfigApplicationContext(DemoConfiguration.class)
│  └─ AnnotationConfigApplicationContext.java:81 构造器调用 refresh()
│     └─ AbstractApplicationContext.java:611 refresh() → finishBeanFactoryInitialization()
│        └─ ★ AbstractApplicationContext.java:984 finishBeanFactoryInitialization() → preInstantiateSingletons()
│           └─ DefaultListableBeanFactory.java:1117 preInstantiateSingletons() → preInstantiateSingleton()
│              └─ DefaultListableBeanFactory.java:1187 preInstantiateSingleton() → instantiateSingleton()
│                 └─ DefaultListableBeanFactory.java:1221 instantiateSingleton() → getBean("orderService")
│                    └─ … AbstractAutowireCapableBeanFactory.java:512 createBean() → doCreateBean()
│                       ├─ AbstractAutowireCapableBeanFactory.java:552 doCreateBean() → createBeanInstance()
│                       │  └─ … ConstructorResolver.java:634 instantiateUsingFactoryMethod() → instantiate()
│                       │     └─ ★ LogRecordDemoTest.java:58 DemoConfiguration.orderService()
│                       │        └─ ★ LogRecordDemoTest.java:92 OrderService.<init>()
│                       └─ AbstractAutowireCapableBeanFactory.java:590 doCreateBean() → initializeBean()
│                          └─ AbstractAutowireCapableBeanFactory.java:1820 initializeBean() → applyBeanPostProcessorsAfterInitialization()
│                             └─ AbstractAutowireCapableBeanFactory.java:429 调用 postProcessAfterInitialization()
│                                └─ AbstractAutoProxyCreator.java:278 postProcessAfterInitialization() → wrapIfNecessary()
│                                   ├─ AbstractAutoProxyCreator.java:323 wrapIfNecessary() → 获取适用的 Advisor
│                                   │  └─ … AbstractAdvisorAutoProxyCreator.java:87 findEligibleAdvisors() → findAdvisorsThatCanApply()
│                                   │     └─ … AopUtils.java:260 canApply() → 匹配目标方法
│                                   │        └─ ★ LogRecordPointcut.java:23 matches() → computeLogRecordOperations()
│                                   │           └─ LogRecordOperationSource.java:27 computeLogRecordOperations() → computeIfAbsent()
│                                   └─ AbstractAutoProxyCreator.java:326 wrapIfNecessary() → createProxy()
│                                      └─ … AbstractAutoProxyCreator.java:482 buildProxy() → ProxyFactory.getProxy()
│                                         └─ ProxyFactory.java:99 getProxy() → createAopProxy() 并获取代理
│                                            └─ … ★ DefaultAopProxyFactory.java:60 createAopProxy() → ObjenesisCglibAopProxy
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

## 许可证与致谢

本项目采用 [Apache License 2.0](LICENSE)。源码和发布的 Starter JAR 均附带许可证与[上游声明](NOTICE)。

- 操作日志的设计参考了站通在美团技术团队发表的文章。 [《如何优雅地记录操作日志？》](https://tech.meituan.com/2021/09/16/operational-logbook.html)
- 部分日志 API 和实现改编自 `mouzt/mzt-biz-log`，对应源码保留适用的上游作者署名。 [mzt-biz-log 1.0.8](https://github.com/mouzt/mzt-biz-log/tree/1.0.8)
- 仓库随附的 `mvnw` 与 `mvnw.cmd` 来自 Apache Maven Wrapper。 [Maven Wrapper 3.3.4](https://github.com/apache/maven-wrapper/tree/maven-wrapper-3.3.4)
