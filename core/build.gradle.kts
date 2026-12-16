plugins { id("org.jetbrains.kotlin.jvm") }
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
dependencies { testImplementation("junit:junit:4.13.2") }
tasks.test {
    // Frames brutos de vídeos reais (opcional): ver RealVideoTest
    systemProperty("chua.videos", System.getenv("CHUA_VIDEOS") ?: "")
    maxHeapSize = "3g"
    testLogging { showStandardStreams = true; events("passed", "failed", "skipped") }
}
