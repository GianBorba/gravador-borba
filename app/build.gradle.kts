plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.borba.gravador"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.borba.gravador"
        minSdk = 26
        targetSdk = 34
        versionCode = 12
        versionName = "1.6.1"
    }

    // Assinatura fixa de verdade: a chave vai dentro do projeto
    // (gravadorborba.keystore na raiz) e vale pra debug E release.
    // Antes a chave vinha dos Secrets, mas o workflow do GitHub
    // compila debug e nao usava os segredos: cada compilacao
    // gerava uma chave temporaria diferente e o Android exigia
    // desinstalar pra instalar a versao nova.
    signingConfigs {
        getByName("debug") {
            storeFile = file("../gravadorborba.keystore")
            storePassword = "FYgvcBeWM5FnfTq06fstXb8lalSa"
            keyAlias = "gravadorborba"
            keyPassword = "FYgvcBeWM5FnfTq06fstXb8lalSa"
        }
        create("release") {
            storeFile = file("../gravadorborba.keystore")
            storePassword = "FYgvcBeWM5FnfTq06fstXb8lalSa"
            keyAlias = "gravadorborba"
            keyPassword = "FYgvcBeWM5FnfTq06fstXb8lalSa"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debug")
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

// Sem biblioteca AndroidX: o app usa so o Android puro,
// entao compila em qualquer projeto.
