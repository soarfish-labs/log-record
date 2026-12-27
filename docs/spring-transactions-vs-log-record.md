# Spring 声明式事务与 `@EnableLogRecord` 对照

下图按 Spring Framework **7.1.1** 标注。`-` 是显式启用 `@EnableTransactionManagement` 的同步事务分支，由 `AbstractPlatformTransactionManager` 的子类管理 `@Transactional` 方法。`+` 是 `LogRecordDemoTest` 的日志分支。两条链都使用 `AdviceMode.PROXY`，灰色上下文是共用的 Spring 调用。 [Spring 声明式事务实现](https://docs.spring.io/spring-framework/reference/data-access/transaction/declarative/tx-decl-explained.html) · [日志 Demo 调用树与断点](log-record-demo-debug.md)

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
