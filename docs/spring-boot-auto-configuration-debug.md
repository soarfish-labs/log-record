# 单步调试 Spring Boot 自动配置

在 IDEA 里 Debug `SpringBootAutoConfigurationDemoTest.startsWithBootAutoConfiguration()`。测试通过 `SpringApplication.run()` 启动非 Web 容器。`@SpringBootApplication` 包含 `@EnableAutoConfiguration`，由它导入 Boot 的 `AutoConfigurationImportSelector`。 [测试入口](../src/test/java/com/soarfish/operationlog/bootdemo/SpringBootAutoConfigurationDemoTest.java#L15) · [启动配置](../src/test/java/com/soarfish/operationlog/bootdemo/SpringBootAutoConfigurationDemoTest.java#L23)

下列行号对应 **Spring Boot 4.2.1** 和 **Spring Framework 7.1.1**。`DeferredImportSelectorGroupingHandler.register()` 把 Selector 挂到组里，后面的 `registerBeanDefinition()` 才把基础包、自动配置类和它的 `@Bean` 定义写入 BeanFactory。

## Spring Boot 自动配置调用树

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

## 按命中顺序跟断点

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
| 17 | [startsWithBootAutoConfiguration()](../src/test/java/com/soarfish/operationlog/bootdemo/SpringBootAutoConfigurationDemoTest.java#L18)，第 18 行 | `SpringApplication.run()` 已返回，测试断言容器里有一个 `PropertyPlaceholderAutoConfiguration`。 |

测试启动类也声明了 `@EnableLogRecord(tenant = "boot-demo")`。在项目选择器第 23 行停下，可以对照同一次启动中由显式注解导入日志配置的路径。 [项目选择器](../src/main/java/com/soarfish/operationlog/logrecord/starter/LogRecordConfigureSelector.java#L23)
