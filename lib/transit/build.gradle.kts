plugins { id("com.android.library") }

android {
    namespace = "retro.transit"
    compileSdk = 36
    defaultConfig { minSdk = 29; manifestPlaceholders["set"] = "com.limmatstudios.sidephone" }
}

dependencies { api(project(":lib:retro")) }
