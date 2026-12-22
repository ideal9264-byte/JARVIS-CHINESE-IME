package com.jarvis.ime

import java.io.StringReader
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class PinyinComposerTest {
    @Test fun conversationalMixedPinyinBeatsAccidentalCorrections() {
        val full = mapOf("nihao" to listOf("你好"), "lianxiang" to listOf("联想"),
            "kao" to listOf("靠", "考"), "ni" to listOf("你"), "hao" to listOf("好"))
        val mixed = mapOf("lianx" to listOf("联想"), "w" to listOf("我"),
            "nijao" to listOf("无关词"))
        val exact: (String) -> List<String> = { ColloquialPinyin.exact(it) + full[it].orEmpty() }
        val lookup: (String) -> List<String> = { exact(it) + ColloquialPinyin.mixed(it) + mixed[it].orEmpty() }
        val known: (String) -> List<String> = {
            ColloquialPinyin.mixed(it) + if (it == "lianx") listOf("联想") else emptyList()
        }
        val composer = PinyinComposer(lookup, exact, enableCorrection = true, knownMixedLookup = known)
        for ((input, expected) in mapOf("wkao" to "我靠", "wokao" to "我靠",
            "kdlm" to "看到了吗", "lianx" to "联想", "nihao" to "你好", "nijao" to "你好")) {
            val choices = composer.choices(input)
            assertEquals(input, expected, choices.first().text)
            assertEquals(input.length, choices.first().consumed)
            assertEquals(input, choices.last().text)
        }
    }

    @Test fun shippingMixedPinyinWithConversationalSupplement() {
        val index = packedIndex()
        val composer = PinyinComposer(
            lookup = { ColloquialPinyin.find(it) + index.find(it) },
            exactLookup = { ColloquialPinyin.exact(it) + index.findExact(it) },
            frequency = index::weight,
            enableCorrection = true,
            knownMixedLookup = { ColloquialPinyin.mixed(it) + index.findAbbreviation(it) }
        )
        for ((input, expected) in mapOf("wkao" to "我靠", "wokao" to "我靠", "kdlm" to "看到了吗")) {
            val choices = composer.choices(input)
            assertEquals(input, expected, choices.first().text)
            assertEquals(input.length, choices.first().consumed)
        }
        assertTrue(composer.choices("lianx").take(3).any { it.text == "联想" })
        assertEquals("你好", composer.choices("nihao").first().text)
    }

    @Test fun fullAndMixedPinyin() {
        val dictionary = mapOf(
            "n" to listOf("你"), "ni" to listOf("你"),
            "nihao" to listOf("你好"), "hao" to listOf("好"),
            "zai" to listOf("在"), "gan" to listOf("干"),
            "ma" to listOf("嘛"), "ganma" to listOf("干嘛"),
            "shijie" to listOf("世界"), "women" to listOf("我们"),
            "jintian" to listOf("今天")
        )
        val composer = PinyinComposer(dictionary)
        assertEquals("你好世界", composer.choices("nihaoshijie").first().text)
        assertEquals("你在干嘛", composer.choices("nzaiganma").first().text)
        assertEquals("我们今天", composer.choices("womenjintian").first().text)
        assertEquals(5, composer.choices("nihaox").first().consumed)
        assertEquals("你好", composer.choices("nihaox").first().text)
        assertEquals("xyz", composer.choices("xyz").last().text)
    }

    @Test fun indexMatchesSyllableBoundariesAndCharacters() {
        val index = PinyinIndex.load(
            StringReader("你好: nǐ hǎo\n干嘛: gàn má\n中国: zhōng guó\n旅行: lǚ xíng\n"),
            StringReader("U+4E2D: zhōng,zhòng # 中\nU+946B: xīn # 鑫\n")
        )
        assertTrue("你好" in index.find("nihao"))
        assertTrue("你好" in index.find("nh"))
        assertTrue("你好" in index.find("nhao"))
        assertTrue("干嘛" in index.find("ganm"))
        assertTrue("中国" in index.find("zg"))
        assertTrue("旅行" in index.find("lvxing"))
        assertTrue("鑫" in index.find("xin"))
        assertTrue("中" in index.find("zhong"))
    }

    @Test fun longInitialsAndMixedPinyinUseRealPhrase() {
        val index = PinyinIndex.load(StringReader(
            "连续打中文: lián xù dǎ zhōng wén\n明天一起玩: míng tiān yì qǐ wán\n你在干什么: nǐ zài gàn shén me\n"
        ))
        val composer = PinyinComposer(index::find, index::findExact, index::weight, true)
        for (query in listOf("lxdzw", "lianxudzw", "lxdzhongwen", "lianxudazhongwen")) {
            val choice = composer.choices(query).first()
            assertEquals("连续打中文", choice.text)
            assertEquals(query.length, choice.consumed)
        }
        assertEquals("明天一起玩", composer.choices("mtyqw").first().text)
        assertEquals("你在干什么", composer.choices("nzgsm").first().text)
    }

    @Test fun polyphonicCorpusWordsAndAbbreviationsRemainAvailable() {
        val index = PinyinIndex.load(
            StringReader("银行: yín háng\n行为: xíng wéi\n行走: xíng zǒu\n银: yín\n"),
            StringReader("U+884C: xíng,háng # 行\nU+94F6: yín # 银\n"),
            StringReader("行银 900 n\n银行 1000 n\n")
        )
        assertTrue("行银" in index.find("xy"))
        assertTrue("行银" in index.find("hangyin"))
        assertTrue("银行" in index.find("yh"))
    }

    @Test fun abbreviationCollisionDoesNotHidePhrase() {
        val composer = PinyinComposer(
            lookup = { if (it == "sh") listOf("是", "生活", "时候") else emptyList() },
            exactLookup = { if (it == "sh") listOf("是") else emptyList() }
        )
        val candidates = composer.choices("sh").map { it.text }
        assertTrue("生活" in candidates)
        assertTrue("时候" in candidates)
    }

    @Test fun fullSentenceBeatsAccidentalAbbreviation() {
        val full = mapOf("ni" to listOf("你"), "hao" to listOf("好"),
            "shijie" to listOf("世界"), "nihao" to listOf("你好"))
        val composer = PinyinComposer(
            lookup = { if (it == "nihaoshijie") listOf("无关词") else full[it].orEmpty() },
            exactLookup = { full[it].orEmpty() }
        )
        assertEquals("你好世界", composer.choices("nihaoshijie").first().text)
    }

    @Test fun missingLetterAndTransposedLettersHaveCorrectionCandidates() {
        val dict = mapOf("nihao" to listOf("你好"))
        val composer = PinyinComposer({ dict[it].orEmpty() }, { dict[it].orEmpty() },
            enableCorrection = true)
        for (input in listOf("nih ao".replace(" ", "").replace("h", ""), "niaho")) {
            assertTrue("你好" in composer.choices(input).map { it.text })
        }
    }

    @Test fun plausibleNeighborCorrectionDoesNotReplaceLiteralPinyin() {
        val dict = mapOf("lanzheliuchang" to listOf("拦着流畅"), "kanzheliuchang" to listOf("看着流畅"))
        val composer = PinyinComposer({ dict[it].orEmpty() }, { dict[it].orEmpty() }, enableCorrection = true)
        val options = composer.choices("lanzheliuchang")
        assertEquals("拦着流畅", options.first().text)
        assertEquals("看着流畅", options[1].text)
        assertEquals("lanzheliuchang", options.last().text)
    }

    @Test fun adjacentCorrectionAlsoComposesIndependentWords() {
        val dict = mapOf(
            "lanzhe" to listOf("拦着"), "kanzhe" to listOf("看着"),
            "liuchang" to listOf("流畅"),
            "wangong" to listOf("完工"), "wanshang" to listOf("晚上"),
            "chifan" to listOf("吃饭"), "chifam" to listOf("吃烦")
        )
        fun run(raw: String, typed: String, alternative: String) {
            assertFalse(raw in dict)
            val exact: (String) -> List<String> = { dict[it].orEmpty() }
            val ordered = PinyinComposer(exact, exact, enableCorrection = true).choices(raw).map { it.text }
            assertEquals(typed, ordered.first())
            assertTrue(ordered.take(3).contains(alternative))
            assertEquals(raw, ordered.last())
            assertFalse(PinyinComposer(exact, exact).choices(raw).any { it.text == alternative })
        }
        run("lanzheliuchang", "拦着流畅", "看着流畅")
        run("wanshangchifam", "晚上吃烦", "晚上吃饭")
    }

    @Test fun adjacentTypoRanksAboveUnrelatedInitials() {
        val full = mapOf("nihao" to listOf("你好"))
        val composer = PinyinComposer(
            lookup = { if (it == "nihao") full[it].orEmpty() else if (it == "nijao") listOf("无关词") else emptyList() },
            exactLookup = { full[it].orEmpty() },
            enableCorrection = true
        )
        assertEquals("你好", composer.choices("nijao").first().text)
        assertEquals("你好", composer.choices("nihao").first().text)
    }

    @Test fun interruptedDecodeDoesNotPublishStaleCandidates() {
        val composer = PinyinComposer(mapOf("nihao" to listOf("你好")))
        try {
            Thread.currentThread().interrupt()
            assertTrue(composer.choices("nihaoshijie").isEmpty())
        } finally {
            Thread.interrupted()
        }
        assertEquals("你好", composer.choices("nihao").first().text)
    }

    @Test fun typoInsideSentencePreservesCorrectWords() {
        val dict = mapOf("women" to listOf("我们"), "jintian" to listOf("今天"), "qu" to listOf("去"), "wan" to listOf("玩"))
        val composer = PinyinComposer({ dict[it].orEmpty() }, { dict[it].orEmpty() }, enableCorrection = true)
        val input = "womenjintiamquwan"
        val choices = composer.choices(input)
        assertTrue(choices.any { it.text == "我们今天去玩" && it.consumed == input.length })
        assertEquals("我们今天去玩", composer.choices("womenjintianquwan").first().text)
    }

    private fun packedFile(): File = listOf(
        File("build/generated/imeAssets/pinyin.jidx"), File("app/build/generated/imeAssets/pinyin.jidx")
    ).first { it.isFile }

    private fun packedIndex(): PackedPinyin = packedFile().inputStream().channel.use { file ->
        PackedPinyin(file.map(java.nio.channels.FileChannel.MapMode.READ_ONLY, 0, file.size()))
    }

    @Test fun shippingIndexHasAllModesAndRejectsTruncation() {
        val index = packedIndex()
        assertTrue("你好" in index.findExact("nihao"))
        assertTrue(index.findAbbreviation("nh").isNotEmpty())
        assertTrue("你好" in index.findDigits(PinyinIndex.toDigits("nihao")))
        assertTrue(index.findExact("zzzzzzzzzzzzzzzz").isEmpty())
        assertTrue(index.weight("中国") > 0)
        assertEquals(0, index.weight("zzzzzzzzzzzzzzzz"))
        val header = ByteArray(PackedPinyin.HEADER)
        packedFile().inputStream().use { java.io.DataInputStream(it).readFully(header) }
        assertThrows(IllegalArgumentException::class.java) { PackedPinyin(java.nio.ByteBuffer.wrap(header)) }
    }

    @Test fun continuousTypingWithRealDictionary() {
        val index = packedIndex()
        val composer = PinyinComposer(index::find, index::findExact, index::weight, true)
        val inputs = listOf("nihaoshijie", "womenjintianquwan", "woxiangshuruzhongwen", "nihao", "zhongguo")
        val times = ArrayList<Long>()
        for (input in inputs) {
            val sequence = (1..input.length).map { input.take(it) } +
                (input.length - 1 downTo 1).map { input.take(it) }
            for (query in sequence) {
                val start = System.nanoTime()
                val choices = composer.choices(query, 64)
                times.add(System.nanoTime() - start)
                assertTrue(choices.isNotEmpty())
                assertTrue(choices.size <= 64)
                assertTrue(choices.all { it.consumed in 1..query.length })
                assertEquals(query, choices.last().text)
            }
        }
        val ordered = times.sorted()
        println("Real dictionary decode: samples=" + ordered.size +
            ", p50_ms=" + ordered[ordered.size / 2] / 1e6 +
            ", p95_ms=" + ordered[(ordered.size * 95 / 100).coerceAtMost(ordered.lastIndex)] / 1e6)
    }

    @Test fun numericIndexPreparationDoesNotBlockFullPinyinLookup() {
        val index = PinyinIndex.load(StringReader("你好: nǐ hǎo\n中国: zhōng guó\n"))
        assertFalse(index.digitsReady)
        assertTrue(index.findDigits(PinyinIndex.toDigits("nihao")).isEmpty())
        assertTrue("你好" in index.findExact("nihao"))
        index.prepareDigits()
        assertTrue(index.digitsReady)
        assertTrue("你好" in index.findDigits(PinyinIndex.toDigits("nihao")))
        index.prepareDigits()
        assertTrue("你好" in index.findExact("nihao"))
    }

    @Test fun compiledDictionaryRoundTripPreservesRankingAndAbbreviations() {
        val index = PinyinIndex.load(StringReader("你好: nǐ hǎo\n中国: zhōng guó\n"),
            null, StringReader("你好 1000 n\n中国 500 n\n"))
        val bytes = java.io.ByteArrayOutputStream()
        index.writeCompiled(bytes)
        val data = bytes.toByteArray()
        val restored = PinyinIndex.readCompiled(data.inputStream())
        assertEquals(index.keyCount, restored.keyCount)
        for (key in listOf("nihao", "nh", "zg", "zhongguo", "nhao")) {
            assertEquals(index.find(key), restored.find(key))
        }
        assertEquals(index.weight("你好"), restored.weight("你好"))
        restored.prepareDigits()
        assertTrue("你好" in restored.findDigits(PinyinIndex.toDigits("nihao")))
        assertTrue(runCatching { PinyinIndex.readCompiled(data.copyOf(5).inputStream()) }.isFailure)
    }

    @Test fun packagedDataContainsRealWordsAndCharacters() {
        fun asset(name: String): File = listOf(
            File("src/main/assets", name), File("app/src/main/assets", name)
        ).first { it.isFile }
        val index = asset("phrase_pinyin.txt").reader().use { p ->
            asset("character_pinyin.txt").reader().use { c -> PinyinIndex.load(p,c) }
        }
        assertTrue(index.keyCount > 10000)
        assertTrue("你好" in index.find("nihao"))
        assertTrue("干嘛" in index.find("ganma"))
        assertTrue("鑫" in index.find("xin"))
        assertTrue("中" in index.find("zhong"))
    }

    @Test fun rapidPrefixAndDeletionSequenceKeepsCorrectCandidates() {
        val dict = mapOf("n" to listOf("你"), "ni" to listOf("你"),
            "nh" to listOf("你好"), "nihao" to listOf("你好"),
            "hao" to listOf("好"), "shijie" to listOf("世界"))
        val composer = PinyinComposer(dict)
        repeat(40) {
            var typed = ""
            for (letter in "nihaoshijie") {
                typed += letter
                val result = composer.choices(typed)
                assertTrue(result.all { it.consumed in 1..typed.length })
            }
            assertEquals("你好世界", composer.choices(typed).first().text)
            while (typed.length > 2) {
                typed = typed.dropLast(1)
                assertTrue(composer.choices(typed).all { it.consumed <= typed.length })
            }
            assertEquals("你", composer.choices(typed).first().text)
        }
    }

    @Test fun exactPhraseDoesNotGrowInventedSuffixesOrHidePrefixChoices() {
        val index = packedIndex()
        val composer = PinyinComposer(index::find, index::findExact, index::weight, true)
        val words = composer.choices("nihao")
        assertEquals(PinyinComposer.Choice("你好", 5), words.first())
        assertTrue(PinyinComposer.Choice("你", 2) in words)
        assertTrue(words.none { it.text.startsWith("你好") && it.text != "你好" })
        assertEquals("nihao", words.last().text)
        assertEquals(words.size, words.distinctBy { it.text }.size)
    }
}
