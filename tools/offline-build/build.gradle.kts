// Compiles the app's Kotlin sources against a framework jar without the Android Gradle Plugin.
// Used by build_apk.sh when Google's Android SDK servers are not reachable.
plugins { kotlin("jvm") version "2.0.21" }
repositories { mavenCentral() }
val androidJar: String = (findProperty("androidJar") as String?) ?: "libs/android-all.jar"
dependencies {
    compileOnly(files(androidJar))
    implementation("org.jetbrains.kotlin:kotlin-stdlib:2.0.21")
}
sourceSets { main { kotlin.srcDir("../../app/src/main/java"); kotlin.srcDir("../../app/src/site/java") } }
kotlin { jvmToolchain(21) }
java { sourceCompatibility = JavaVersion.VERSION_1_8; targetCompatibility = JavaVersion.VERSION_1_8 }
tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_1_8)
        freeCompilerArgs.addAll("-Xlambdas=class", "-Xsam-conversions=class", "-Xstring-concat=inline", "-Xno-param-assertions", "-Xno-call-assertions")
    }
}
tasks.register<Copy>("runtimeJars") { from(configurations.runtimeClasspath); into("build/rt") }
