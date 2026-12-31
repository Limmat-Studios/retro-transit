plugins { id("com.android.library") }

android {
    namespace = "retro"
    compileSdk = 36
    defaultConfig { minSdk = 29; manifestPlaceholders["set"] = "com.limmatstudios.sidephone" }
}
