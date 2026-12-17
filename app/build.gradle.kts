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

    defaultConfig {
        applicationId = "com.jarvis.ime"
        minSdk = 26
        targetSdk = 35
        versionCode = 10
        versionName = "2.0.0-test"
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
val prepareWhisperModel by tasks.registering {
    val dir = file("src/main/assets/whisper-small")
    val names = mapOf("small-encoder.int8.onnx" to 100_000_000L,
        "small-decoder.int8.onnx" to 250_000_000L, "small-tokens.txt" to 100_000L)
    outputs.files(names.keys.map { File(dir, it) })
    doLast {
        dir.mkdirs()
        for ((name, minSize) in names) {
            val dest = File(dir, name)
            if (!dest.isFile || dest.length() < minSize) {
                val tmp = File(dir, name + ".tmp")
                URL("https://huggingface.co/csukuangfj/sherpa-onnx-whisper-small/resolve/8f3c18b/$name").openStream().use { input ->
                    tmp.outputStream().use { output -> input.copyTo(output) }
                }
                check(tmp.length() >= minSize) { "Incomplete Whisper model: $name" }
                tmp.copyTo(dest, overwrite = true); tmp.delete()
            }
        }
        File(dir, "LICENSE-Whisper.txt").writeText(URL("https://raw.githubusercontent.com/openai/whisper/main/LICENSE").readText())
        File(dir, "LICENSE-Sherpa.txt").writeText(URL("https://raw.githubusercontent.com/k2-fsa/sherpa-onnx/v2.0.4/LICENSE").readText())
    }
}
tasks.named("preBuild").configure { dependsOn(prepareWhisperRuntime, prepareWhisperModel) }
