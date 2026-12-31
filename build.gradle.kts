import com.android.build.api.dsl.ApplicationExtension
import java.util.Properties

plugins {
    id("com.android.application") version "9.4.1" apply false
    id("com.android.library") version "9.4.1" apply false
}

// The key the released apps are signed with. An update only installs over an app signed with the same one, so keep a
// copy of keys/ somewhere safe. Without it the debug key signs, which is enough for trying things out.
val keys = Properties().apply { val f = rootDir.resolve("keys/keystore.properties"); if (f.exists()) f.inputStream().use { load(it) } }

// Every app is set up the same way; an app's own build file only applies the plugin.
subprojects {
    plugins.withId("com.android.application") {
        extensions.configure<ApplicationExtension> {
            namespace = "com.limmatstudios.sidephone.${project.name}"
            compileSdk = 36
            defaultConfig {
                applicationId = "com.limmatstudios.sidephone.${project.name}"
                manifestPlaceholders["set"] = "com.limmatstudios.sidephone"
                minSdk = 29
                targetSdk = 34   // the phone runs Android 12; 35 would force edge-to-edge
                versionCode = 1
                versionName = "1.0"
            }
            if (keys.containsKey("storeFile")) signingConfigs.create("release") {
                storeFile = rootDir.resolve(keys.getProperty("storeFile")); storePassword = keys.getProperty("storePassword")
                keyAlias = "apps"; keyPassword = keys.getProperty("storePassword")
            }
            buildTypes {
                release {
                    isMinifyEnabled = true
                    isShrinkResources = true
                    proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
                    signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
                }
            }
        }
        dependencies.add("implementation", project(":lib:retro"))
    }
}
