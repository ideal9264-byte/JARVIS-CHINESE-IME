import java.net.URL
import java.io.File
import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.jarvis.ime"
    compileSdk = 35
    buildToolsVersion = "35.0.0"
    testOptions.unitTests.isIncludeAndroidResources = true

    defaultConfig {
        applicationId = "com.jarvis.ime.v26"
        manifestPlaceholders["imeName"] = "JARVIS 中文输入法 2.6"
        minSdk = 26
        targetSdk = 35
        testInstrumentationRunner = "com.jarvis.ime.smoke.KeyboardSmoke"
        versionCode = 18
        versionName = "2.6.0"
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    // CI debug signatures rotate. Keep the preview separate from the user's
    // previous keyboard and data, and never weaken the install signature check.
    buildTypes.getByName("debug") {
        applicationIdSuffix = ".preview"
        manifestPlaceholders["imeName"] = "JARVIS 输入法 2.6 预览版"
    }
    packaging.jniLibs.useLegacyPackaging = true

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


val downloadCharacterPinyinDictionary by tasks.registering {
    val dict = file("src/main/assets/character_pinyin.txt")
    val notice = file("src/main/assets/pinyin-data-LICENSE.txt")
    val phraseNotice = file("src/main/assets/phrase-pinyin-data-LICENSE.txt")
    outputs.files(dict, notice, phraseNotice)
    doLast {
        fun download(url: String, target: File) {
            target.parentFile.mkdirs()
            val tmp = File(target.parentFile, target.name + ".tmp")
            URL(url).openStream().use { source -> tmp.outputStream().use { source.copyTo(it) } }
            check(tmp.length() > 100) { "Incomplete dictionary asset" }
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
        download("https://raw.githubusercontent.com/mozillazg/pinyin-data/v0.15.0/pinyin.txt", dict)
        check(dict.length() > 100_000L)
        download("https://raw.githubusercontent.com/mozillazg/pinyin-data/v0.15.0/LICENSE", notice)
        download("https://raw.githubusercontent.com/mozillazg/phrase-pinyin-data/99b9fa87503f6598c94dd7c083c170b71675410b/LICENSE", phraseNotice)
    }
}
tasks.named("preBuild").configure { dependsOn(downloadCharacterPinyinDictionary) }

dependencies {
    implementation(files("libs/sherpa-onnx-2.0.4.aar").builtBy("prepareWhisperRuntime"))
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
}


val downloadFrequencyDictionary by tasks.registering {
    val dict = file("src/main/assets/word_frequency.txt")
    val license = file("src/main/assets/jieba-LICENSE.txt")
    outputs.files(dict, license)
    doLast {
        dict.parentFile.mkdirs()
        val root = "https://raw.githubusercontent.com/fxsjy/jieba/1e20c89b66f56c9301b0feed211733ffaa1bd72a/"
        URL(root + "jieba/dict.txt").openStream().use { source ->
            dict.outputStream().use { source.copyTo(it) }
        }
        check(dict.length() > 100_000L)
        URL(root + "LICENSE").openStream().use { source ->
            license.outputStream().use { source.copyTo(it) }
        }
    }
}
tasks.named("preBuild").configure { dependsOn(downloadFrequencyDictionary) }


// Unmodified, separately packaged Rime five-stroke data and its license.
val downloadStrokeDictionary by tasks.registering {
    val root = "https://raw.githubusercontent.com/rime/rime-stroke/f82e1d854e8bed022a743e6bbdeb798b6193ce07/"
    val files = mapOf("stroke.dict.yaml" to "stroke.dict.yaml", "LICENSE" to "rime-stroke-LICENSE.txt",
        "AUTHORS" to "rime-stroke-AUTHORS.txt")
    outputs.files(files.values.map { file("src/main/assets/$it") })
    doLast {
        files.forEach { (remote, local) ->
            val dest = file("src/main/assets/$local")
            dest.parentFile.mkdirs()
            URL(root + remote).openStream().use { input -> dest.outputStream().use { input.copyTo(it) } }
        }
        check(file("src/main/assets/stroke.dict.yaml").length() > 100000)
        file("src/main/assets/rime-stroke-SOURCE.txt").writeText(root + "stroke.dict.yaml\nhttps://github.com/rime/rime-stroke/tree/f82e1d854e8bed022a743e6bbdeb798b6193ce07\n")
    }
}
tasks.named("preBuild").configure { dependsOn(downloadStrokeDictionary) }

// Offline OpenAI Whisper small multilingual model, quantized by sherpa-onnx.
val prepareWhisperRuntime by tasks.registering {
    val aar = file("libs/sherpa-onnx-2.0.4.aar")
    outputs.file(aar)
    doLast {
        aar.parentFile.mkdirs()
        val expected = "1a0408dd0b315e20c2f7a340476c56e5581e923f44e0dc38e9f7750640905efc"
        fun digest() = MessageDigest.getInstance("SHA-256").let { md ->
            aar.inputStream().use { stream ->
                val buffer = ByteArray(65536)
                while (true) { val n = stream.read(buffer); if (n < 0) break; md.update(buffer, 0, n) }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        }
        if (!aar.isFile || digest() != expected) {
            URL("https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.4/sherpa-onnx-2.0.4.aar").openStream().use { input ->
                aar.outputStream().use { output -> input.copyTo(output) }
            }
        }
        check(digest() == expected) { "Sherpa runtime checksum mismatch" }
    }
}

// Model files are delivered separately and saved in private app storage.
tasks.named("preBuild").configure { dependsOn(prepareWhisperRuntime) }

// Ship a read-only, directly mappable index. Keep the original phrase data
// for the dictionary management activity, plus all upstream notices.
val prepareImeAssets by tasks.registering(Sync::class) {
    dependsOn(downloadPhrasePinyinDictionary, downloadCharacterPinyinDictionary,
        downloadFrequencyDictionary, downloadStrokeDictionary)
    from("src/main/assets") {
        exclude("character_pinyin.txt", "word_frequency.txt", "whisper-small/**")
    }
    into(layout.buildDirectory.dir("generated/imeNotices"))
}
android.sourceSets.getByName("main").assets.setSrcDirs(listOf(
    layout.buildDirectory.dir("generated/imeAssets"),
    layout.buildDirectory.dir("generated/imeNotices")
))
android.androidResources.noCompress += "jidx"
tasks.named("preBuild").configure { dependsOn(":dictionary:packPinyin", prepareImeAssets) }

// The table remains unmodified and carries its own source and license.
val downloadWubi by tasks.registering {
    val root = "https://raw.githubusercontent.com/rime/rime-wubi/3c3ae84262477f41dadb20aff6bc2b39fa3b38de/"
    val assets = file("src/main/assets")
    val dictionary = assets.resolve("wubi86.dict.yaml")
    val license = assets.resolve("rime-wubi-LICENSE.txt")
    outputs.files(dictionary, license)
    doLast {
        assets.mkdirs()
        for ((name,dest) in listOf("wubi86.dict.yaml" to dictionary, "LICENSE" to license)) {
            URL(root + name).openStream().use { input ->
                dest.outputStream().use { out -> input.copyTo(out) }
            }
        }
        check(dictionary.length() > 100000L)
        assets.resolve("rime-wubi-SOURCE.txt").writeText(root + "wubi86.dict.yaml\n")
    }
}
prepareImeAssets.configure { dependsOn(downloadWubi) }
