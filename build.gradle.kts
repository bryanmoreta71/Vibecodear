plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.room) apply false
}

// Modules without tests yet (core, database, design_system, app) still get Hilt-generated test sources.
subprojects { tasks.withType<Test>().configureEach { failOnNoDiscoveredTests = false } }
