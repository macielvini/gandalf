plugins {
    id("com.android.application") version "9.5.3"
}

android {
    namespace = "dev.vini.gandalf"
    compileSdk = 36
    defaultConfig {
        applicationId = "dev.vini.gandalf"
        minSdk = 29
        targetSdk = 36
    }
}
