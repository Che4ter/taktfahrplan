plugins {
    alias(libs.plugins.taktfahrplan.android.library)
}

dependencies {
    api(project(":core:data"))
    implementation(project(":core:ui"))
    implementation(libs.androidx.core)
    implementation(libs.androidx.datastore.preferences)
    testImplementation(project(":core:testing"))
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
}
