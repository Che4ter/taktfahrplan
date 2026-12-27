plugins {
    alias(libs.plugins.taktfahrplan.android.library)
    alias(libs.plugins.kotlin.compose)
}

dependencies {
    implementation(project(":core:data"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:model"))
    implementation(project(":core:ui"))
    implementation(libs.androidx.glance.appwidget)
    testImplementation(project(":core:testing"))
    testImplementation(libs.androidx.work.testing)
    testImplementation(libs.kotlinx.coroutines.test)
}
