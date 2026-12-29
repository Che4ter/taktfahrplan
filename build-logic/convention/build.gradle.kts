plugins {
    `kotlin-dsl`
}

kotlin {
    jvmToolchain(libs.versions.jdk.get().toInt())
    compilerOptions { allWarningsAsErrors = true }
}

// compileOnly: the root build puts these plugins on the shared classpath.
dependencies {
    compileOnly(libs.gradlePlugin.android)
    compileOnly(libs.gradlePlugin.kotlin)
    compileOnly(libs.gradlePlugin.roborazzi)
    testImplementation(libs.junit)
}

gradlePlugin {
    plugins {
        register("androidApp") {
            id = "taktfahrplan.android.app"
            implementationClass = "app.taktfahrplan.buildlogic.AndroidAppConventionPlugin"
        }
        register("androidFeature") {
            id = "taktfahrplan.android.feature"
            implementationClass = "app.taktfahrplan.buildlogic.AndroidFeatureConventionPlugin"
        }
        register("androidLibrary") {
            id = "taktfahrplan.android.library"
            implementationClass = "app.taktfahrplan.buildlogic.AndroidLibraryConventionPlugin"
        }
        register("kmpLibrary") {
            id = "taktfahrplan.kmp.library"
            implementationClass = "app.taktfahrplan.buildlogic.KmpLibraryConventionPlugin"
        }
    }
}
