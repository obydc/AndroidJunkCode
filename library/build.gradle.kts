import com.vanniktech.maven.publish.MavenPublishBaseExtension
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    `java-gradle-plugin`
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.mavemPublish) apply false
    alias(libs.plugins.pluginPublish) apply false
}

val libraryProperties = Properties().apply {
    project.layout.projectDirectory.file("gradle.properties").asFile.inputStream().use(::load)
}

fun libraryProperty(name: String) = providers.provider {
    libraryProperties.getProperty(name) ?: error("Missing library gradle property '$name'")
}

group = libraryProperty("GROUP").get()
version = libraryProperty("VERSION_NAME").get()

tasks.jar {
    archiveBaseName.set("android-junk-code")
    manifest.attributes["Implementation-Version"] = project.version.toString()
}

if (libraryProperty("publishToMaven").get().toBoolean()) {
    pluginManager.apply("com.vanniktech.maven.publish")
    configure<MavenPublishBaseExtension> {
        publishToMavenCentral()
    }
} else {
    pluginManager.apply("com.gradle.plugin-publish")
}

gradlePlugin {
    website.set(libraryProperty("POM_URL"))
    vcsUrl.set(libraryProperty("POM_SCM_URL"))
    plugins {
        create("androidJunkCode") {
            id = "io.github.obydc.android-junk-code"
            implementationClass = "cn.hx.plugin.junkcode.plugin.AndroidJunkCodePlugin"
            displayName = "AndroidJunkCode plugin"
            description = libraryProperty("POM_DESCRIPTION").get()
            tags.set(listOf("android", "generate", "junk", "code"))
        }
    }
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_11)
    }
}

dependencies {
    compileOnly(gradleApi())
    compileOnly(libs.android.gradlePlugin.api)
    implementation(libs.javapoet)

    testImplementation(gradleApi())
    testImplementation(libs.junit)
}
