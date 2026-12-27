# 单步调试 LogRecordDemoTest

在 IDEA 里 Debug `demonstratesSuccessAndFailureLogs()`。测试第 30 行创建 Spring 容器，第 35 行提交一次有效改址，第 36 行再提交一次空地址。下文的 Spring 源码行号以本项目使用的 Spring Framework **7.1.1** 为准。 [测试入口](../src/test/java/com/soarfish/operationlog/LogRecordDemoTest.java#L29)

## 1. 从解析 `@EnableLogRecord` 到创建 `orderService` 代理

从测试第 30 行启动 Debug，按表中的首次命中顺序跟进。表里的条件可填到 IDEA 的行断点中，切点和代理工厂断点可设置为命中一次后移除。

| 顺序 | 断点或单步位置 | 条件和关键变量 |
| --- | --- | --- |
| 1 | `ConfigurationClassParser.collectImports()`，`ConfigurationClassParser.java:566` | 条件 `sourceClass.getMetadata().getClassName().endsWith(".EnableLogRecord")`。此时 `sourceClass` 对应启用注解，Step Over 后 `imports` 包含 `LogRecordConfigureSelector`。 |
| 2 | `ConfigurationClassParser.processImports()`，`ConfigurationClassParser.java:594` | 条件 `deferredImportSelector.getClass().getName().endsWith(".LogRecordConfigureSelector")`。`configClass` 对应 `DemoConfiguration`，Spring 将选择器交给延后队列。 |
| 3 | `DefaultDeferredImportSelectorGroup.process()`，`ConfigurationClassParser.java:947` | 条件 `selector.getClass().getName().endsWith(".LogRecordConfigureSelector")`。`metadata.getClassName()` 是 `com.soarfish.operationlog.LogRecordDemoTest$DemoConfiguration`。Step Into 进入 `AdviceModeImportSelector`，在第 67–68 行读取 `mode` 并调用项目选择器。 |
| 4 | [LogRecordConfigureSelector.selectImports()](../src/main/java/com/soarfish/operationlog/logrecord/starter/LogRecordConfigureSelector.java#L23)，第 23 行 | `adviceMode = PROXY`。返回 Spring 的 `AutoProxyRegistrar` 和 `LogRecordProxyAutoConfiguration` 两个类名。 |
| 5 | `AutoProxyRegistrar.registerBeanDefinitions()`，`AutoProxyRegistrar.java:62` | `importingClassMetadata` 对应 `DemoConfiguration`，`mode = PROXY`，`proxyTargetClass = false`。`registry` 是 `DefaultListableBeanFactory`，已经有 `orderService` 和 `demoLogStore` 的定义。执行这一行登记 `internalAutoProxyCreator`。 |
| 6 | `PostProcessorRegistrationDelegate.registerBeanPostProcessors()`，`PostProcessorRegistrationDelegate.java:254` | 条件 `"org.springframework.aop.config.internalAutoProxyCreator".equals(ppName)`。Step Over 后 `pp` 是 `InfrastructureAdvisorAutoProxyCreator` 实例。第 261 行将它和这一批有序后处理器一起注册到 BeanFactory。 |
| 7 | `AbstractApplicationContext.finishBeanFactoryInitialization()`，`AbstractApplicationContext.java:984` | 即将调用 `preInstantiateSingletons()`。跟到 `DefaultListableBeanFactory.java:1105` 执行这一行后，本 Demo 的 `beanNames[6]` 是 `orderService`，`beanNames[11]` 是 `LogRecordProxyAutoConfiguration` 的全限定类名。 |
| 8 | [DemoConfiguration.orderService()](../src/test/java/com/soarfish/operationlog/LogRecordDemoTest.java#L58)，第 58 行 | 执行 `new OrderService()`。Step Into 到第 92 行的隐式构造器，此时 `this` 是目标对象，第 94 行初始化订单 `1001` 的地址。 |
| 9 | [LogRecordPointcut.matches()](../src/main/java/com/soarfish/operationlog/logrecord/aop/LogRecordPointcut.java#L23)，第 23 行 | 条件 `method.getName().equals("changeAddress") && targetClass.getName().endsWith("$OrderService")`。Spring 正在判断日志 Advisor 能否应用于 `changeAddress(String, String)`。 |
| 10 | `DefaultAopProxyFactory.createAopProxy()`，`DefaultAopProxyFactory.java:60` | 条件 `config.getTargetClass() != null && config.getTargetClass().getName().endsWith("$OrderService")`。`config` 是 `ProxyFactory`，有 0 个代理接口、1 个 Advisor，`proxyTargetClass = true`，返回 `ObjenesisCglibAopProxy`。这里是针对当前目标类的代理选择。 |
| 11 | `AbstractBeanFactoryPointcutAdvisor.getAdvice()`，`AbstractBeanFactoryPointcutAdvisor.java:90` | 条件 `"logRecordInterceptor".equals(this.adviceBeanName)`。`this.advice` 还为空。上一层 `AdvisedSupport.java:705` 为获取 Advice 类型触发这次查找，此处按名称调用 `getBean()`。 |
| 12 | `ConstructorResolver.instantiateUsingFactoryMethod()`，`ConstructorResolver.java:402` | 条件 `"logRecordInterceptor".equals(beanName)`。`factoryBeanName` 是 `LogRecordProxyAutoConfiguration` 的全限定类名，Spring 先获取调用实例 `@Bean` 方法所需的配置对象。 |
| 13 | [LogRecordProxyAutoConfiguration.setImportMetadata()](../src/main/java/com/soarfish/operationlog/logrecord/starter/LogRecordProxyAutoConfiguration.java#L92)，第 92 行 | `importMetadata` 仍对应 `DemoConfiguration`，`attributes.getString("tenant")` 为 `"demo"`。Step Over 后 `this.tenant` 已填好。 |
| 14 | [LogRecordProxyAutoConfiguration.logRecordInterceptor()](../src/main/java/com/soarfish/operationlog/logrecord/starter/LogRecordProxyAutoConfiguration.java#L61)，第 61 行 | 配置 Bean 已初始化完成。`tenant = "demo"`，`valueParser` 已就绪，Spring 调用工厂方法创建 `LogRecordInterceptor`。 |
| 15 | `ObjenesisCglibAopProxy.createProxyClassAndInstance()`，`ObjenesisCglibAopProxy.java:81` | 条件 `proxyInstance.getClass().getSuperclass().getName().endsWith("$OrderService")`。Advice 已取到，代理的回调已设置，即将返回 `OrderService$$SpringCGLIB$$0` 实例。 |
| 16 | `DefaultSingletonBeanRegistry.getSingleton()`，`DefaultSingletonBeanRegistry.java:393` | 条件 `"orderService".equals(beanName)`。`singletonObject` 是刚返回的 CGLIB 代理，执行 `addSingleton()` 将其登记为 `orderService` 单例。 |
| 17 | [demonstratesSuccessAndFailureLogs()](../src/test/java/com/soarfish/operationlog/LogRecordDemoTest.java#L33)，第 33 行 | `refresh()` 已返回。测试第 31 行拿到的 `orders` 就是这个 CGLIB 代理，`logStore.records.size() = 0`。 |

跟首次创建时，在代理工厂中直接看 Advisor 的 `adviceBeanName` 字段。在调试器求值 `getAdvice()` 也会触发拦截器创建，会改变第 11–14 步的命中时点。第 12–14 步都在第 8 步开启的外层 `getBean("orderService")` 调用里面。

## 2. 第一次调用生成成功日志

| 顺序 | 断点、单步或日志点 | 关键变量和调用 |
| --- | --- | --- |
| 1 | [demonstratesSuccessAndFailureLogs()](../src/test/java/com/soarfish/operationlog/LogRecordDemoTest.java#L35)，第 35 行 | 调用代理的 `changeAddress("1001", "银盏盏小区")`。生成的代理方法在栈里显示为 `OrderService$$SpringCGLIB$$0.changeAddress:-1`。 |
| 2 | [oldAddress 自定义函数的 apply()](../src/test/java/com/soarfish/operationlog/LogRecordDemoTest.java#L76)，第 76 行日志点 | `orderNo = "1001"`。业务更新之前，前置函数通过 `orderService.addressOf(orderNo)` 查询旧地址。 |
| 3 | [LogRecordInterceptor.invoke()](../src/main/java/com/soarfish/operationlog/logrecord/aop/LogRecordInterceptor.java#L63)，第 63 行 | `beforeValues` 已包含 `FunctionCall[oldAddress, #orderNo] → "金灿灿小区"`。`invocation` 是 `ReflectiveMethodInvocation`，其中 `proxy` 是 CGLIB 对象，`target` 是业务对象。此时拦截器链长度为 `1`，`currentInterceptorIndex = 0`。 |
| 4 | `ReflectiveMethodInvocation.proceed()`，`ReflectiveMethodInvocation.java:146` → `:147` → `:179` | 从拦截器第 63 行 Step Into 到第 146 行。`0 == 1 - 1`，Step Over 到第 147 行，再 Step Into 进入 `invokeJoinpoint()`，停在第 179 行的反射调用。 |
| 5 | [OrderService.changeAddress()](../src/test/java/com/soarfish/operationlog/LogRecordDemoTest.java#L105)，第 105 行日志点 | `orderNo = "1001"`，`newAddress = "银盏盏小区"`。执行 `addresses.put(orderNo, newAddress)`，第 106 行返回新地址，后置求值时它对应 `#_ret`。 |
| 6 | [DemoLogStore.record()](../src/test/java/com/soarfish/operationlog/LogRecordDemoTest.java#L120)，第 120 行 | 调用栈上层是 `recordExecute():119` 和 `invoke():68`。`logRecord.tenant = "demo"`、`bizKey = "ORDER_1001"`、`operator = "demo-user"`，`action` 是 `配送地址从「金灿灿小区」修改为「银盏盏小区」`。Step Over 到第 121 行后，`records.size()` 从 `0` 变为 `1`。 |
| 7 | [LogRecordContext.clear()](../src/main/java/com/soarfish/operationlog/logrecord/context/LogRecordContext.java#L65)，第 65 行日志点 | 从 `LogRecordInterceptor.invoke():71` 的 `finally` 进入。实测弹栈前 `spans.size() = 1`。弹出后栈空，第 67 行移除 `ThreadLocal`。 |

复现时可把第 76、105、65 行的日志点设为不暂停，分别记录 `orderNo`、`orderNo + " -> " + newAddress` 和 `spans.size()`。

## 3. 第二次调用生成失败日志

1. 测试第 36 行传入空地址。第 76 行的前置函数日志点再次命中，随后 `OrderService.changeAddress()` 在第 103 行抛出 `IllegalArgumentException("新地址不能为空")`。 [失败调用](../src/test/java/com/soarfish/operationlog/LogRecordDemoTest.java#L36) · [异常位置](../src/test/java/com/soarfish/operationlog/LogRecordDemoTest.java#L103)
2. `LogRecordInterceptor.invoke()` 走第 65 行的 `recordExecute()`。调试帧里 `result = null`，`businessFailure` 持有原异常，`actionTemplate = "修改配送地址失败：{{#_errorMsg}}"`，`errorMessage = "新地址不能为空"`。 [拦截器失败分支](../src/main/java/com/soarfish/operationlog/logrecord/aop/LogRecordInterceptor.java#L65)
3. 再次停在 `DemoLogStore.record()` 第 120 行，此时 `records.size() = 1`，待写入的 `action` 是 `修改配送地址失败：新地址不能为空`。保存后第 66 行重新抛出原异常，离开 `invoke()` 前先执行第 71 行的 `finally`。第二次弹栈前也只有一帧。测试断言收到原异常并校验两条日志，本次 Debug 退出码为 `0`。 [失败日志写入](../src/test/java/com/soarfish/operationlog/LogRecordDemoTest.java#L120)

## 调用树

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
