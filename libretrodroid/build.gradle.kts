plugins {
    id("com.android.library")
    id("kotlin-android")
    id("maven-publish")
}

android {
    namespace = "com.swordfish.libretrodroid"
    // Pin the same NDK used by the verified standalone native build.
    ndkVersion = "30.0.16248370"

    defaultConfig {
        minSdkVersion(deps.android.minSdkVersion)
        targetSdkVersion(deps.android.targetSdkVersion)

        externalNativeBuild {
            cmake {
                // CMake 4.x rejects cmake_minimum_required < 3.5 used by the
                // bundled oboe/libretro-common. Lower the policy floor to match
                // the standalone build that produced the verified library.
                arguments(
                    "-DANDROID_STL=c++_static",
                    "-DCMAKE_POLICY_VERSION_MINIMUM=3.5",
                )
            }
        }

        ndk {
            abiFilters += setOf("arm64-v8a")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    externalNativeBuild {
        cmake {
            version = "4.1.2"
            path = file("src/main/cpp/CMakeLists.txt")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation(kotlin(deps.libs.kotlin.stdlib))
    implementation(deps.libs.androidx.lifecycle.runtime)
}
