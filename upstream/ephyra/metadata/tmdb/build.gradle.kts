// Read-only metadata adapter. No media-source resolution or Jellyfin dependencies.
plugins { alias(libs.plugins.kotlin.jvm) }
java { toolchain { languageVersion = Versions.JAVA } }
dependencies {
    implementation(projects.domain)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.kotlin.test)
    testRuntimeOnly(libs.junit.platform.launcher)
}
tasks.test { useJUnitPlatform() }
tasks.register("testDebugUnitTest") { dependsOn(tasks.test) }
