import com.android.build.gradle.internal.tasks.CompileArtProfileTask

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.android.lint)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    android {
        namespace = "app.openpulse.devicesync"
        compileSdk {
            version = release(37) { minorApiLevel = 2 }
        }
        minSdk = 26
    }

    jvm()

    sourceSets {
        commonMain {
            dependencies {
                implementation(libs.kotlin.stdlib)
                implementation(libs.kotlinx.serialization.json)
                implementation(libs.coroutines.core)
                // The same classes come in two packages, one with the libraries for computers and one
                // with those for Android; each target brings its own below.
                compileOnly(libs.iroh)
                implementation(projects.common)
                implementation(projects.domain)
            }
        }

        androidMain {
            dependencies {
                api(libs.iroh.android)
            }
        }

        jvmMain {
            // Built by scripts/iroh/build.sh for the systems iroh publishes nothing for; elsewhere empty.
            resources.srcDir(rootProject.file("iroh-natives"))
            dependencies {
                implementation(libs.iroh)
            }
        }

        jvmTest {
            dependencies {
                implementation(libs.kotlin.test)
            }
        }
    }
}

tasks.withType<CompileArtProfileTask> {
    enabled = false
}
