import com.android.build.api.dsl.ManagedVirtualDevice

plugins {
    id("app.logdate.benchmark")
    alias(libs.plugins.androidx.baselineprofile)
}

android {
    namespace = "app.logdate.benchmark.wear"
    targetProjectPath = ":app:wear"

    defaultConfig {
        minSdk = 34
    }

    testOptions {
        managedDevices {
            lateinit var wearSmallRoundApi35: ManagedVirtualDevice
            localDevices {
                wearSmallRoundApi35 =
                    create("wearSmallRoundApi35") {
                        device = "Wear OS Small Round"
                        // On the API 34 watch image, Android's profman crashes while it writes the profile out.
                        // Google publishes the stable Wear OS 5.1 image only under this extension version.
                        sdkVersion = 35
                        sdkExtensionVersion = 15
                        pageAlignment = ManagedVirtualDevice.PageAlignment.FORCE_4KB_PAGES
                        systemImageSource = "android-wear"
                    }
            }
            groups {
                create("wearBenchmarkDevices") {
                    targetDevices.add(wearSmallRoundApi35)
                }
            }
        }
    }
}

baselineProfile {
    managedDevices += "wearSmallRoundApi35"
    useConnectedDevices = false
}

dependencies {
    implementation(libs.androidx.benchmark.macro.junit4)
    implementation(libs.androidx.test.ext.junit)
    implementation(libs.androidx.test.runner)
    implementation(libs.androidx.test.uiautomator)
}
