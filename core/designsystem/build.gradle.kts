plugins {
    alias(libs.plugins.taktfahrplan.android.library)
    alias(libs.plugins.kotlin.compose)
}

dependencies {
    api(libs.androidx.navigation3.ui)
    implementation(libs.androidx.adaptive.navigation3)
}
