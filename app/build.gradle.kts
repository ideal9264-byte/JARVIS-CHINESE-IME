import java.net.URL

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.jarvis.ime"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.jarvis.ime"
        minSdk = 26
        targetSdk = 35
        versionCode = 3
        versionName = "1.3.0-test"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

// The dictionary is fetched at build time and packaged into the APK.
// No dictionary network request is made by the installed keyboard.
val downloadPhrasePinyinDictionary by tasks.registering {
    val dictionary = file("src/main/assets/phrase_pinyin.txt")
    outputs.file(dictionary)
    doLast {
        if (!dictionary.exists() || dictionary.length() < 100_000L) {
            dictionary.parentFile.mkdirs()
            val source = URL(
                "https://raw.githubusercontent.com/mozillazg/phrase-pinyin-data/99b9fa87503f6598c94dd7c083c170b71675410b/pinyin.txt"
            )
            source.openStream().use { input ->
                dictionary.outputStream().use { output -> input.copyTo(output) }
            }
        }
        check(dictionary.length() > 100_000L) { "Chinese pinyin dictionary download is incomplete" }
    }
}

tasks.named("preBuild").configure { dependsOn(downloadPhrasePinyinDictionary) }
