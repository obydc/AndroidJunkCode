# AndroidJunkCode 自有维护版

[obydc/AndroidJunkCode](https://github.com/obydc/AndroidJunkCode) 从 [AndroidJunkCode 2.0.4](https://github.com/qq549631030/AndroidJunkCode/tree/ca093f66a568974496fa2840e913aa72d2fe1c59) 独立维护。示例应用通过 `includeBuild("library")` 加载本仓库源码，无需从插件门户下载 AndroidJunkCode。

## 默认行为

沿用 `androidJunkCode.variantConfig`。只处理已配置的变体。

- 每个默认类各自声明 `methodCountPerClass` 个附加方法。构造方法和 Activity 的 `onCreate` 不占配置数量。每个默认 Activity 单独生成布局，`excludeActivityJavaFile` 仍可保留布局而跳过 Activity。
- `compactDefaults` 只控制多个内置 Vector 是否共用一份渐变，默认开启。切换该开关不会改变方法、布局或主资源配置数量。
- 自定义类型和文件生成器自行决定输出。默认生成路径会核对类、方法、布局及 Drawable 数量，数量不符或写入失败会中止任务。
- 在各模块的 `build/reports/androidJunkCode/<变体>.md` 查看编译前统计。附加方法按 JavaPoet 方法体文本比较，布局按控件树比较，Drawable 按文件字节比较。重复率为重复出现的数量除以总数。内置方法仍有五种模板，默认布局仍有一种控件树。数量达标不代表内容不同。

## 构建与接入

使用 JDK 21，在仓库根目录执行 `gradlew.bat :library:build`。版本由 `library/gradle.properties` 的 `VERSION_NAME` 控制。Gradle 插件 ID 是 `io.github.obydc.android-junk-code`，旧项目仍可用短 ID `android-junk-code`。

消费工程通过 [GitHub Releases](https://github.com/obydc/AndroidJunkCode/releases) 解析固定版本。仅将该插件坐标交给此仓库。首次构建需联网，缓存完整后可离线构建。示例为 Groovy DSL。

```groovy
buildscript {
    repositories {
        exclusiveContent {
            forRepository {
                ivy {
                    name = 'ObydcReleases'
                    url = uri('https://github.com/obydc/AndroidJunkCode/releases/download')
                    patternLayout { artifact 'v[revision]/[artifact]-[revision].[ext]' }
                    metadataSources { artifact() }
                }
            }
            filter { includeModule 'io.github.obydc', 'android-junk-code' }
        }
        mavenCentral()
    }
    dependencies {
        classpath 'io.github.obydc:android-junk-code:2.0.4-obydc.2'
        classpath 'com.squareup:javapoet:1.13.0'
    }
}
```

版本标签为 `v<版本>`，发布文件为 `library/build/libs/android-junk-code-<版本>.jar`。构建后应核对远端附件的 SHA-256，与版本一同记录。不要覆盖已发布的版本。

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
