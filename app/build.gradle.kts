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
        versionCode = 2
        versionName = "1.0.1"
    }
    // Chave e senha ficam em ~/.gradle/gradle.properties; sem elas, o release sai sem assinatura.
    providers.gradleProperty("gandalf.keystore").orNull?.let { path ->
        val release = signingConfigs.create("release") {
            storeFile = file(path)
            storePassword = providers.gradleProperty("gandalf.password").get()
            keyAlias = "gandalf"
            keyPassword = storePassword
        }
        buildTypes.getByName("release").signingConfig = release
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
