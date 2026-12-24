buildscript {
    dependencies {
        // O AGP 9 já traz o suporte a Kotlin; isto só fixa a versão do compilador,
        // que precisa ser a mesma dos plugins abaixo.
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.21")
    }
}

plugins {
    // Mesmos Gradle e AGP do scanner-inteligente: um só cache em ~/.gradle
    id("com.android.application") version "9.2.1" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.4.21" apply false
}
