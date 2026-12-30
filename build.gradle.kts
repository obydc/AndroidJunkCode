plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.android) apply false
    id("io.github.obydc.android-junk-code") apply false
    alias(libs.plugins.dexcount) apply false
}