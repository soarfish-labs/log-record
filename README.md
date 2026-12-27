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

## 调试与源码对照

- [单步调试 LogRecordDemoTest](docs/log-record-demo-debug.md)
- [单步调试 Spring Boot 自动配置](docs/spring-boot-auto-configuration-debug.md)
- [Spring Boot 自动配置与 @EnableLogRecord 对照](docs/spring-boot-auto-configuration-vs-log-record.md)
- [Spring 声明式事务与 @EnableLogRecord 对照](docs/spring-transactions-vs-log-record.md)

## 许可证与致谢

本项目采用 [Apache License 2.0](LICENSE)。源码和发布的 Starter JAR 均附带许可证与[上游声明](NOTICE)。

- 操作日志的设计参考了站通在美团技术团队发表的文章。 [《如何优雅地记录操作日志？》](https://tech.meituan.com/2021/09/16/operational-logbook.html)
- 部分日志 API 和实现改编自 `mouzt/mzt-biz-log`，对应源码保留适用的上游作者署名。 [mzt-biz-log 1.0.8](https://github.com/mouzt/mzt-biz-log/tree/1.0.8)
- 仓库随附的 `mvnw` 与 `mvnw.cmd` 来自 Apache Maven Wrapper。 [Maven Wrapper 3.3.4](https://github.com/apache/maven-wrapper/tree/maven-wrapper-3.3.4)
