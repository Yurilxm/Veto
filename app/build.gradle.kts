plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("org.jetbrains.kotlin.plugin.compose")
}

import java.util.Properties

// Chave de assinatura do release: fica fora do git e, de preferência, fora do repositório.
// scripts/gerar-release.ps1 cria e usa a da pasta do usuário.
val keystorePropertiesFile = listOfNotNull(
    System.getenv("VETO_KEYSTORE_PROPERTIES")?.let(::File),
    rootProject.file("keystore.properties"),
    File(System.getProperty("user.home"), ".veto/keystore.properties")
).firstOrNull { it.exists() }
val keystoreProperties = Properties().apply {
    keystorePropertiesFile?.reader()?.use(::load)
}

android {
    namespace = "com.veto.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.veto.app"
        minSdk = 26
        targetSdk = 34 // Edge-to-edge (targetSdk 35) exige reavaliação de layout: manter 34 por ora
        versionCode = 1
        versionName = "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        create("release") {
            keystoreProperties.getProperty("storeFile")?.let { path ->
                storeFile = rootProject.file(path)
                keyAlias = keystoreProperties.getProperty("keyAlias")
                storePassword = System.getenv("VETO_STORE_PASSWORD")
                    ?: keystoreProperties.getProperty("storePassword")
                // Num keystore PKCS12 (o padrão atual) a chave usa a mesma senha do arquivo
                keyPassword = System.getenv("VETO_KEY_PASSWORD")
                    ?: keystoreProperties.getProperty("keyPassword")
                    ?: storePassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("release")
        }
        debug {
            isDebuggable = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    // Fakes usados pelos testes JVM e pelos instrumentados
    sourceSets {
        getByName("test").kotlin.directories.add("src/sharedTest/java")
        getByName("androidTest").kotlin.directories.add("src/sharedTest/java")
    }

    testOptions {
        // android.util.Log não existe na JVM: devolve valor padrão em vez de lançar
        unitTests.isReturnDefaultValues = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1,LICENSE,NOTICE}"
        }
    }
}

// Sem isto o erro só aparecia no fim do build e não dizia o que fazer.
// :app:minifyReleaseWithR8 continua funcionando sem a chave.
tasks.matching { it.name == "packageRelease" }.configureEach {
    val injected = providers.gradleProperty("android.injected.signing.store.file").isPresent
    val signing = android.signingConfigs.getByName("release")
    val hasKey = signing.storeFile != null
    val hasPassword = !signing.storePassword.isNullOrEmpty()
    doFirst {
        if (injected) return@doFirst
        if (!hasKey) throw GradleException("Falta a chave de assinatura. Rode scripts/gerar-release.ps1 (veja \"APK de release\" no README).")
        if (!hasPassword) throw GradleException("Falta a senha da chave. Rode scripts/gerar-release.ps1 ou defina VETO_STORE_PASSWORD.")
    }
}

dependencies {
    // O BOM define as versões do Compose. A partir de 2026.11 ele exige compileSdk 37.1
    val composeBom = platform("androidx.compose:compose-bom:2026.09.00")
    val coroutines = "1.11.0"
    val lifecycle = "2.11.1"

    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended:1.7.8") // última versão publicada
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:$lifecycle")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:$lifecycle")
    implementation("androidx.navigation:navigation-compose:2.10.2")
    implementation("androidx.core:core-ktx:1.20.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:$coroutines")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.mockito:mockito-core:5.25.0")
    testImplementation("org.mockito.kotlin:mockito-kotlin:6.4.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:$coroutines")

    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0") // a versão que o Compose traz quebra no Android 17
    androidTestImplementation("androidx.test:core:1.7.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest") // Activity vazia dos testes de tela
}
