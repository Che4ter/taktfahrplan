plugins {
    alias(libs.plugins.taktfahrplan.kmp.library)
}

kotlin {
    sourceSets {
        commonMain.dependencies {
            api(project(":core:data"))
        }
    }
}
