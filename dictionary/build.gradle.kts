plugins { id("org.jetbrains.kotlin.jvm") }

kotlin {
    jvmToolchain(17)
    sourceSets.getByName("main").kotlin.apply {
        srcDir("../app/src/main/java")
        include("com/jarvis/ime/BuildDictionary.kt", "com/jarvis/ime/PinyinComposer.kt",
            "com/jarvis/ime/PackedPinyin.kt")
    }
}

val raw = rootProject.file("app/src/main/assets")
val output = project(":app").layout.buildDirectory.file("generated/imeAssets/pinyin.jidx")

tasks.register<JavaExec>("packPinyin") {
    dependsOn("classes", ":app:downloadPhrasePinyinDictionary",
        ":app:downloadCharacterPinyinDictionary", ":app:downloadFrequencyDictionary")
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set("com.jarvis.ime.BuildDictionaryKt")
    inputs.files(listOf("phrase_pinyin.txt", "character_pinyin.txt", "word_frequency.txt").map { raw.resolve(it) })
    outputs.file(output)
    maxHeapSize = "1536m"
    args(raw.absolutePath, output.get().asFile.absolutePath)
}
