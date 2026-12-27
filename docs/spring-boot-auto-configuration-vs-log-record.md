# Spring Boot 自动配置与 `@EnableLogRecord` 对照

下图按 Spring Boot **4.2.1** 和 Spring Framework **7.1.1** 标注。`-` 是 Boot Demo 的自动配置分支，`+` 是 `LogRecordDemoTest` 的显式导入分支，灰色上下文是两条链共用的 Spring 调用。 [Boot 调用树与断点](spring-boot-auto-configuration-debug.md) · [日志 Demo 调用树与断点](log-record-demo-debug.md)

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
