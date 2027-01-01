plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "app.chua"
    compileSdk = 36
    defaultConfig {
        // Endereço do servidor: -PchuaApi=https://... ou chuaApi=... em gradle.properties. Vazio: só no aparelho.
        buildConfigField("String", "API_URL", "\"${(project.findProperty("chuaApi") as String?) ?: ""}\"")
        // http só na versão de teste, que fala com o servidor local do emulador.
        manifestPlaceholders["rede"] = if ((project.findProperty("chuaApi") as String?)?.startsWith("http://") == true) "rede_teste" else "rede"
        applicationId = "app.chua.basquete"
        minSdk = 26
        targetSdk = 36
        versionCode = 51
        versionName = "0.51"
    }
    buildTypes {
        // "prova": rápida como a final, mas abre um treino direto com um vídeo no lugar da câmera.
        create("prova") { initWith(getByName("release")); matchingFallbacks += "release"; isMinifyEnabled = false; isShrinkResources = false; signingConfig = signingConfigs.getByName("debug"); buildConfigField("boolean", "TEST", "true") }
        debug { buildConfigField("boolean", "TEST", "true") }
        release {
            buildConfigField("boolean", "TEST", "false")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Chave de depuração só para instalar direto no aparelho. Para a Play Store, crie a sua.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    splits { abi { isEnable = true; reset(); include("arm64-v8a", "armeabi-v7a", "x86_64"); isUniversalApk = false } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    // Bibliotecas comprimidas dentro do APK: o arquivo fica abaixo do limite de 100 MB do GitHub.
    packaging { jniLibs { useLegacyPackaging = true } }
    buildFeatures { compose = true; buildConfig = true }
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
dependencies {
    implementation(project(":core"))
    testImplementation("junit:junit:4.13.2")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation(platform("androidx.compose:compose-bom:2025.05.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    val camerax = "1.4.2"
    implementation("androidx.camera:camera-core:$camerax")
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-view:$camerax")
    implementation("androidx.camera:camera-video:$camerax")
    // Esqueleto do jogador; o modelo vai dentro do APK e roda sem internet.
    implementation("com.google.mlkit:pose-detection:18.0.0-beta5")
    // O mesmo leitor, com o modelo maior: mede com calma cada arremesso do Raio-X.
    implementation("com.google.mlkit:pose-detection-accurate:18.0.0-beta5")
    // Aviso na hora das mensagens, com o app fechado.
    implementation("com.google.firebase:firebase-messaging:24.1.1")
    // Roda o modelo que acha aro, bola e jogadores (assets/visao.onnx).
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.22.0")
}
