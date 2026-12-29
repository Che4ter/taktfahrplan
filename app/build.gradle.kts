plugins {
    alias(libs.plugins.taktfahrplan.android.app)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "app.taktfahrplan"
    defaultConfig.applicationId = "app.taktfahrplan"

    androidResources {
        generateLocaleConfig = true
        localeFilters += listOf("en", "de", "es", "fr", "it", "nl", "pl")
    }
}

dependencies {
    implementation(project(":core:data"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:model"))
    implementation(project(":core:navigation"))
    implementation(project(":core:notifications"))
    implementation(project(":core:ui"))
    implementation(project(":feature:event"))
    implementation(project(":feature:now"))
    implementation(project(":feature:plan"))
    implementation(project(":feature:schedule"))
    implementation(project(":feature:settings"))
    implementation(project(":feature:widget"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3.adaptive)
    implementation(libs.androidx.compose.material3.navigation.suite)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.androidx.work.runtime)
    // Stores update the app themselves, so their build has neither this code nor its permissions.
    "githubImplementation"(project(":core:update"))
    "githubImplementation"(project(":feature:update"))
    testImplementation(project(":core:testing"))
    testImplementation(libs.androidx.work.testing)
}

// The check of this build does not reach the build that has the version codes.
tasks.named("check") { dependsOn(gradle.includedBuild("build-logic").task(":convention:test")) }
