plugins {
    alias(libs.plugins.taktfahrplan.android.app)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "app.taktfahrplan"
    defaultConfig.applicationId = "app.taktfahrplan"

    androidResources {
        generateLocaleConfig = true
        localeFilters += listOf("en", "de")
    }
}

dependencies {
    implementation(project(":core:data"))
    implementation(project(":core:model"))
    implementation(libs.androidx.activity.compose)
}
