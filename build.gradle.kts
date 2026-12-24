buildscript {
    dependencies {
        // AGP 9 trae Kotlin integrado; esta línea fija la versión del compilador.
        classpath(libs.kotlin.gradle.plugin)
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
}
