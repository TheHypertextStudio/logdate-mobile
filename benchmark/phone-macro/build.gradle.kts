import com.android.build.api.dsl.ManagedVirtualDevice

plugins {
    id("app.logdate.benchmark")
    alias(libs.plugins.androidx.baselineprofile)
}

android {
    namespace = "app.logdate.benchmark.phone"
    targetProjectPath = ":app:android-main"

    packaging {
        jniLibs {
            keepDebugSymbols += "**/libbenchmarkNative.so"
            keepDebugSymbols += "**/libtracing_perfetto.so"
        }
    }

    testOptions {
        managedDevices {
            lateinit var flagshipPhoneApi36: ManagedVirtualDevice
            localDevices {
                flagshipPhoneApi36 =
                    create("flagshipPhoneApi36") {
                        device = "Pixel 9 Pro"
                        apiLevel = 36
                        // Perfetto loses ftrace pages on the 16 KB-page emulator kernel
                        // (FTRACE_STATUS_PARTIAL_PAGE_READ), which leaves every trace empty and
                        // breaks frame metrics, so benchmarks measure on 4 KB pages.
                        systemImageSource = "google"
                    }
            }
            groups {
                create("phoneBenchmarkDevices") {
                    targetDevices.add(flagshipPhoneApi36)
                }
            }
        }
    }
}

baselineProfile {
    managedDevices += "flagshipPhoneApi36"
    useConnectedDevices = false
}

dependencies {
    implementation(libs.androidx.benchmark.macro.junit4)
    implementation(libs.androidx.test.ext.junit)
    implementation(libs.androidx.test.runner)
    implementation(libs.androidx.test.uiautomator)
}
