package com.jarvis.ime

/** Syllable boundaries for the pre-edit line. Explicit separators always win.
 * A short, valid final prefix costs less than two unrelated initials. */
internal object PinyinDisplay {
    private val syllables = """
        a ai an ang ao ba bai ban bang bao bei ben beng bi bian biao bie bin bing bo bu
        ca cai can cang cao ce cen ceng cha chai chan chang chao che chen cheng chi chong chou chu chua chuai chuan chuang chui chun chuo ci cong cou cu cuan cui cun cuo
        da dai dan dang dao de dei den deng di dia dian diao die ding diu dong dou du duan dui dun duo
        e ei en eng er fa fan fang fei fen feng fo fou fu
        ga gai gan gang gao ge gei gen geng gong gou gu gua guai guan guang gui gun guo
        ha hai han hang hao he hei hen heng hong hou hu hua huai huan huang hui hun huo
        ji jia jian jiang jiao jie jin jing jiong jiu ju juan jue jun
        ka kai kan kang kao ke ken keng kong kou ku kua kuai kuan kuang kui kun kuo
        la lai lan lang lao le lei leng li lia lian liang liao lie lin ling liu lo long lou lu luan lun luo lv lve
        ma mai man mang mao me mei men meng mi mian miao mie min ming miu mo mou mu
        na nai nan nang nao ne nei nen neng ni nian niang niao nie nin ning niu nong nou nu nuan nuo nv nve
        o ou pa pai pan pang pao pei pen peng pi pian piao pie pin ping po pou pu
        qi qia qian qiang qiao qie qin qing qiong qiu qu quan que qun
        ran rang rao re ren reng ri rong rou ru rua ruan rui run ruo
        sa sai san sang sao se sen seng sha shai shan shang shao she shei shen sheng shi shou shu shua shuai shuan shuang shui shun shuo si song sou su suan sui sun suo
        ta tai tan tang tao te teng ti tian tiao tie ting tong tou tu tuan tui tun tuo
        wa wai wan wang wei wen weng wo wu xi xia xian xiang xiao xie xin xing xiong xiu xu xuan xue xun
        ya yan yang yao ye yi yin ying yo yong you yu yuan yue yun
        za zai zan zang zao ze zei zen zeng zha zhai zhan zhang zhao zhe zhei zhen zheng zhi zhong zhou zhu zhua zhuai zhuan zhuang zhui zhun zhuo zi zong zou zu zuan zui zun zuo
    """.trim().split(Regex("\\s+")).toHashSet()
    private val prefixes = syllables.flatMap { s -> (1 until s.length).map { s.take(it) } }.toHashSet()
    private val literals = setOf("ok","ai","app","wifi","usb","cpu","gpu","id","apk","pdf","hi","hello")
    fun isSyllable(key: String) = key in syllables
    fun format(raw: String): String {
        if (raw.length < 2 || raw in syllables || raw in literals || raw.first().isDigit()) return raw
        if ('\'' in raw) return raw.split('\'').joinToString("'") { format(it) }
        val n = raw.length
        val cost = IntArray(n + 1) { 100000 }
        val step = IntArray(n)
        cost[n] = 0
        for (i in n - 1 downTo 0) {
            for (j in minOf(i + 6, n) downTo i + 1) {
                val part = raw.substring(i, j)
                val score = when {
                    part in syllables -> if (i > 0 && part[0] in "aoe") 5 else 2
                    j == n && part in prefixes -> 8
                    j == i + 1 -> 12
                    else -> continue
                } + cost[j]
                if (score < cost[i]) { cost[i] = score; step[i] = j }
            }
        }
        return buildString {
            var i = 0
            while (i < n) {
                if (i > 0) append('\'')
                append(raw, i, step[i]); i = step[i]
            }
        }
    }

    /** Curated colloquial readings, with the same full / mixed / initial spellings
     * as the packed phrase index. Do not shadow valid single syllables. */
    private const val chat = """
        这是 zhe shi
        这是什么 zhe shi shen me
        这是啥 zhe shi sha
        这是怎么回事 zhe shi zen me hui shi
        这才是 zhe cai shi
        这个是 zhe ge shi
        这就是 zhe jiu shi
        怎么了 zen me le
        怎么回事 zen me hui shi
        怎么办 zen me ban
        干啥 gan sha
        干啥呢 gan sha ne
        啥意思 sha yi si
        为啥 wei sha
        说啥 shuo sha
        你说啥 ni shuo sha
        啥玩意 sha wan yi
        玩意儿 wan yi er
        什么意思 shen me yi si
        你看 ni kan
        看看 kan kan
        看一下 kan yi xia
        看好了 kan hao le
        看到了 kan dao le
        看到了吗 kan dao le ma
        看不懂 kan bu dong
        懂了 dong le
        懂了吗 dong le ma
        明白了 ming bai le
        明白了吗 ming bai le ma
        知道了 zhi dao le
        知道吗 zhi dao ma
        听不懂 ting bu dong
        学不会 xue bu hui
        学会了 xue hui le
        不会 bu hui
        不会吗 bu hui ma
        不用了 bu yong le
        跟着 gen zhe
        我的哥 wo de ge
        我的歌 wo de ge
        我的天 wo de tian
        真的很 zhen de hen
        我觉得 wo jue de
        没有啊 mei you a
        你在吗 ni zai ma
        在吗 zai ma
        你好吗 ni hao ma
        好了吗 hao le ma
        可以吗 ke yi ma
        可以了 ke yi le
        行不行 xing bu xing
        好不好 hao bu hao
        没问题 mei wen ti
        没关系 mei guan xi
        等一下 deng yi xia
        等我一下 deng wo yi xia
        马上到 ma shang dao
        收到了 shou dao le
        谢谢你 xie xie ni
        不客气 bu ke qi
        有时间吗 you shi jian ma
        晚点聊 wan dian liao
        下班了 xia ban le
        我到了 wo dao le
        回来了 hui lai le
        吃饭了吗 chi fan le ma
        辛苦了 xin ku le
        到家了 dao jia le
        早点休息 zao dian xiu xi
        输入法 shu ru fa
        打不出来 da bu chu lai
        拼音输入 pin yin shu ru
        中文输入法 zhong wen shu ru fa
        语音输入 yu yin shu ru
        手写输入 shou xie shu ru
        安装包 an zhuang bao
        剪贴板 jian tie ban
    """
    private val mixedKeys = HashSet<String>()
    fun abbreviation(key: String) = key in mixedKeys || key == "sh" || key == "ch" || key == "zh"
    val phrases: Map<String,List<String>> = buildMap<String,MutableList<String>> {
        for (line in chat.trimIndent().lines()) {
            val tokens = line.trim().split(' ')
            val parts = tokens.drop(1)
            for (mask in 0 until (1 shl parts.size)) {
                val key = buildString {
                    for ((i, part) in parts.withIndex()) append(if (mask and (1 shl i) == 0) part else part.take(1))
                }
                if (mask != 0 && (key in syllables || key in prefixes || key in literals)) continue
                if (mask != 0) mixedKeys.add(key)
                val dest = getOrPut(key) { ArrayList() }
                if (tokens.first() !in dest) dest.add(tokens.first())
            }
        }
    }
}
