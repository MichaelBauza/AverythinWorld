import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// The PC version: the same game sources as the phone app, plus a stand-in for the parts of Android they use.
plugins { kotlin("jvm") version "2.0.21" }

kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }
java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }

sourceSets.main {
    kotlin.srcDir("../app/src/main/java")
    resources.srcDir("../app/src/main/assets")
}

tasks.jar { archiveFileName.set("game.jar") }

/** Everything jpackage needs, in build/app. */
tasks.register<Sync>("appFiles") {
    from(tasks.jar, configurations.runtimeClasspath)
    into(layout.buildDirectory.dir("app"))
}
