import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// The PC version: the same game sources as the phone app, plus a stand-in for the parts of Android they use.
plugins { kotlin("jvm") version "2.0.21" }

kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }
java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }

// The stand-in is plain Java and is compiled first, on its own.
val android: SourceSet by sourceSets.creating
dependencies { implementation(android.output) }

sourceSets.main {
    kotlin.srcDir("../app/src/main/java")
    resources.srcDir("../app/src/main/assets")
}

tasks.jar { archiveFileName.set("game.jar"); from(android.output) }

/** Everything jpackage needs, in build/app. */
tasks.register<Sync>("appFiles") {
    from(tasks.jar)
    from(configurations.runtimeClasspath.map { c -> c.filter { it.name.endsWith(".jar") } })
    into(layout.buildDirectory.dir("app"))
}
