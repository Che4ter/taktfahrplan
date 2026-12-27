plugins {
    alias(libs.plugins.taktfahrplan.android.library)
    alias(libs.plugins.kotlin.compose)
}

dependencies {
    api(project(":core:model"))
    api(project(":core:designsystem"))
    implementation(libs.androidx.core)

    testImplementation(project(":core:testing"))
}
