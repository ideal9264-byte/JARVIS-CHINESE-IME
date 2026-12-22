package com.jarvis.ime

/** Display-only segmentation. An explicit apostrophe is always a hard break.
 * Retain incomplete finals so the strip stays readable between keystrokes. */
internal object Readings {
    private val syllables = """
        a ai an ang ao e ei en eng er o ou
        ba bai ban bang bao bei ben beng bi bian biao bie bin bing bo bu
        pa pai pan pang pao pei pen peng pi pian piao pie pin ping po pou pu
        ma mai man mang mao me mei men meng mi mian miao mie min ming miu mo mou mu
        fa fan fang fei fen feng fo fou fu
        da dai dan dang dao de dei den deng di dia dian diao die ding diu dong dou du duan dui dun duo
        ta tai tan tang tao te teng ti tian tiao tie ting tong tou tu tuan tui tun tuo
        na nai nan nang nao ne nei nen neng ni nian niang niao nie nin ning niu nong nou nu nuan nuo nv nve
        la lai lan lang lao le lei leng li lia lian liang liao lie lin ling liu long lou lu luan lun luo lv lve
        ga gai gan gang gao ge gei gen geng gong gou gu gua guai guan guang gui gun guo
        ka kai kan kang kao ke ken keng kong kou ku kua kuai kuan kuang kui kun kuo
        ha hai han hang hao he hei hen heng hong hou hu hua huai huan huang hui hun huo
        ji jia jian jiang jiao jie jin jing jiong jiu ju juan jue jun
        qi qia qian qiang qiao qie qin qing qiong qiu qu quan que qun
        xi xia xian xiang xiao xie xin xing xiong xiu xu xuan xue xun
        zha zhai zhan zhang zhao zhe zhei zhen zheng zhi zhong zhou zhu zhua zhuai zhuan zhuang zhui zhun zhuo
        cha chai chan chang chao che chen cheng chi chong chou chu chua chuai chuan chuang chui chun chuo
        sha shai shan shang shao she shei shen sheng shi shou shu shua shuai shuan shuang shui shun shuo
        ran rang rao re ren reng ri rong rou ru rua ruan rui run ruo
        za zai zan zang zao ze zei zen zeng zi zong zou zu zuan zui zun zuo
        ca cai can cang cao ce cen ceng ci cong cou cu cuan cui cun cuo
        sa sai san sang sao se sen seng si song sou su suan sui sun suo
        ya yan yang yao ye yi yin ying yo yong you yu yuan yue yun
        wa wai wan wang wei wen weng wo wu
    """.trimIndent().split(Regex("\\s+")).toHashSet()
    private val incomplete = syllables.flatMap { word -> (1 until word.length).map { word.take(it) } }.toSet()
    fun display(input: String): String {
        if (input.isEmpty() || input[0].isDigit()) return input
        if (input.contains('\'')) return input.split('\'').joinToString("'") { display(it) }
        if (input in syllables) return input
        val ends = IntArray(input.length)
        val scores = IntArray(input.length + 1)
        for (i in input.indices.reversed()) {
            var best = Int.MAX_VALUE
            for (j in minOf(i + 6,input.length) downTo i + 1) {
                val part = input.substring(i,j)
                val cost = when {
                    part in syllables -> if (part[0] in "aeo" && i > 0) 15 else 10
                    j == input.length && part in incomplete -> 21
                    part == "zh" || part == "sh" || part == "ch" -> 29
                    j == i + 1 -> 32
                    else -> continue
                } + scores[j]
                if (cost < best) { best = cost; ends[i] = j }
            }
            scores[i] = best
        }
        return buildString {
            var i = 0
            while (i < input.length) {
                if (i > 0) append("'")
                append(input,i,ends[i])
                i = ends[i]
            }
        }
    }

    // Digit-to-syllable groups for the nine-key keyboard. The choices are
    // exact legal readings of a prefix, plus initials for partial input.
    private val nineSyllables by lazy { syllables.groupBy { PinyinIndex.toDigits(it) } }
    fun nineOptions(digits: String): List<String> {
        if (digits.isEmpty() || digits.any { it !in '2'..'9' }) return emptyList()
        val full = (minOf(6, digits.length) downTo 2).flatMap { n ->
            nineSyllables[digits.take(n)].orEmpty().sorted()
        }
        val initials = when (digits[0]) {
            '2' -> "abc"; '3' -> "def"; '4' -> "ghi"; '5' -> "jkl"
            '6' -> "mno"; '7' -> "pqrs"; '8' -> "tuv"; else -> "wxyz"
        }.map { it.toString() }
        return (full + initials).distinct().take(4)
    }

    // Xiaohe double pinyin. Derive a legal two-key map from the syllable list.
    private val xiaohe by lazy {
        val finals = mapOf("iu" to 'q', "ei" to 'w', "uan" to 'r', "ue" to 't', "ve" to 't',
            "un" to 'y', "uo" to 'o', "ie" to 'p', "i" to 'i', "ong" to 's', "iong" to 's',
            "ai" to 'd', "en" to 'f', "eng" to 'g', "ang" to 'h', "an" to 'j', "ing" to 'k',
            "uai" to 'k', "iang" to 'l', "uang" to 'l', "ou" to 'z', "ia" to 'x', "ua" to 'x',
            "ao" to 'c', "ui" to 'v', "in" to 'b', "iao" to 'n', "ian" to 'm')
        syllables.associateBy { py ->
            val first = when {
                py.startsWith("sh") -> "u"
                py.startsWith("ch") -> "i"
                py.startsWith("zh") -> "v"
                else -> py.take(1)
            }
            val part = when {
                py[0] in "aoe" -> if (py.length == 2) py.takeLast(1) else py
                py.getOrNull(1) == 'h' -> py.drop(2)
                else -> py.drop(1)
            }
            first + (finals[part] ?: part.first())
        }
    }
    fun doubleParts(input: String) = input.chunked(2).map { xiaohe[it] ?: it }
}

internal class WubiIndex {
    private val entries = HashMap<String, MutableList<Pair<String,Int>>>()
    fun load(lines: Sequence<String>) {
        for (line in lines) {
            if (line.startsWith("#") || '\t' !in line) continue
            val row = line.split('\t')
            val code = row[1]
            if (code.length !in 1..4 || !code.all { it in 'a'..'y' }) continue
            val values = entries.getOrPut(code) { ArrayList() }
            values.add(row[0] to (row.getOrNull(2)?.toIntOrNull() ?: 0))
        }
        entries.values.forEach { if (it.size > 1) it.sortByDescending { item -> item.second } }
    }
    fun match(code: String): List<PinyinComposer.Choice> {
        val out = ArrayList<PinyinComposer.Choice>()
        for (i in code.length downTo 1) {
            val key = code.take(i)
            val options = if ('z' !in key) entries[key].orEmpty()
                else entries.asSequence().filter { (k,_) ->
                    k.length == i && k.indices.all { key[it] == 'z' || k[it] == key[it] }
                }.flatMap { it.value.asSequence() }.sortedByDescending { it.second }.take(64).toList()
            options.take(if (i == code.length) 64 else 2).forEach { out.add(PinyinComposer.Choice(it.first,i)) }
            if (out.isNotEmpty()) break
        }
        out.add(PinyinComposer.Choice(code,code.length))
        return out
    }
}
