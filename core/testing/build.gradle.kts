plugins {
    alias(libs.plugins.taktfahrplan.kmp.library)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(project(":core:data"))
            implementation(libs.kotlinx.serialization.json)
        }
    }
}
