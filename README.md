# AndroidJunkCode 自有维护版

[obydc/AndroidJunkCode](https://github.com/obydc/AndroidJunkCode) 从 [AndroidJunkCode 2.0.4](https://github.com/qq549631030/AndroidJunkCode/tree/ca093f66a568974496fa2840e913aa72d2fe1c59) 独立维护。示例应用通过 `includeBuild("library")` 加载本仓库源码，无需从插件门户下载 AndroidJunkCode。

## 默认行为

已有的 `androidJunkCode.variantConfig` 配置不需要改动。只处理已配置的变体，`compactDefaults` 默认开启。

- 同一个包中的默认 Activity 和普通类各由第一个同类声明提供实现，其他类继承它。保留类数和 Activity 声明数。每组只生成一份 `onCreate`（仅 Activity）和最多五个不同的内置方法。配置的方法数是上限，不能用作精确的方法数基准。
- 每个变体的默认 Activity 共享一个布局。排除 Activity Java 文件时保留独立布局。多个默认 Vector 共享一份渐变。只有一个 Vector 时仍内嵌渐变。
- 自定义类型、方法或方法名回调保留原调用次数。自定义 Activity、普通类名和 Drawable 回调分别沿用对应的生成路径。
- 如果依赖独立布局 ID、类的直接父类或反射枚举声明方法，在对应变体设置 `compactDefaults = false`，无需更换插件。资源写入失败时构建会报错。

## 构建与接入

使用 JDK 21，在仓库根目录执行 `gradlew.bat :library:build`。版本由 `library/gradle.properties` 的 `VERSION_NAME` 控制。Gradle 插件 ID 是 `io.github.obydc.android-junk-code`，旧项目仍可用短 ID `android-junk-code`。

本地 JAR 方式将 `library/build/libs/android-junk-code-<版本>.jar` 固定在消费工程的 `gradle/plugins/` 下。根构建脚本的 `buildscript.dependencies` 需要同时引入该文件和 `com.squareup:javapoet:1.13.0`。不要同时加载其他版本的 AndroidJunkCode。

## 多模块重复检查

在多模块根工程加载同一个插件，运行 `gradlew.bat matrixDuplicates`。任务将分组写入根工程的 `build/reports/matrix/duplicates.md`，不会重命名类、覆盖源码或调整 Manifest。仅执行检查时扫描全工程，普通打包无需等待该报告。

扫描工程内各模块标准 `src/<sourceSet>` 目录下的 Java、Kotlin、布局、Drawable 和 Mipmap。排除以 test 或 androidTest 开头的源集及构建输出。源码只忽略包声明行和 CRLF 差异，XML 与图片按文件内容比较。同一模块内的重复文件不会单独成组。结果用于定位可以抽到公共模块的候选实现，不能据此判定功能相同。

## 原项目历史数据

以下截图来自原项目，未反映当前维护版的构建结果。

使用插件[methodCount](https://github.com/KeepSafe/dexcount-gradle-plugin)对比

|                               | 方法总数                             | 项目方法数                               |
| ----------------------------- |:--------------------------------:|:-----------------------------------:|
| 未加垃圾代码<br/><br/>项目代码占比 0.13%  | ![方法总数](images/before_total.jpg) | ![项目方法数](images/before_project.jpg) |
| 加了垃圾代码<br/><br/>项目代码占比 52.93% | ![方法总数](images/after_total.jpg)  | ![项目方法数](images/after_project.jpg)  |

安利我的两个新库：  
[PriorityDialog](https://github.com/qq549631030/PriorityDialog)（带优先级对话框实现）  
[ActivityResultApi](https://github.com/qq549631030/ActivityResultApi)（Activity Result Api封装，支持免注册调用）
