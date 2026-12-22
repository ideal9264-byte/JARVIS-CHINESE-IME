package com.jarvis.ime

/** Small local conversational supplements. Every shorthand is derived from
 * actual syllables, including mixed full readings and initials. */
internal object ColloquialPinyin {
    private val exact = LinkedHashMap<String, MutableList<String>>()
    private val mixed = LinkedHashMap<String, MutableList<String>>()
    init {
        val phrases = listOf(
            "我靠" to "wo kao", "哇靠" to "wa kao",
            "看到了吗" to "kan dao le ma", "快到了吗" to "kuai dao le ma",
            "看到了么" to "kan dao le me", "看到了没" to "kan dao le mei",
            "我去" to "wo qu", "真的假的" to "zhen de jia de",
            "不会吧" to "bu hui ba", "不是吧" to "bu shi ba",
            "好家伙" to "hao jia huo", "我的天" to "wo de tian",
            "啥意思" to "sha yi si", "咋回事" to "za hui shi",
            "行不行" to "xing bu xing", "怎么了" to "zen me le",
            "没事吧" to "mei shi ba", "慢慢来" to "man man lai"
        )
        fun add(table: MutableMap<String, MutableList<String>>, key: String, word: String) {
            table.getOrPut(key) { ArrayList() }.let { if (word !in it) it.add(word) }
        }
        phrases.forEach { (word, reading) ->
            val units = reading.split(" ")
            check(units.size == word.length)
            add(exact, units.joinToString(""), word)
            for (mask in 1 until (1 shl units.size)) {
                val key = units.mapIndexed { i, unit ->
                    if ((mask and (1 shl i)) != 0) unit.take(1) else unit
                }.joinToString("")
                add(mixed, key, word)
            }
        }
    }
    fun exact(key: String): List<String> = exact[key].orEmpty()
    fun mixed(key: String): List<String> = mixed[key].orEmpty()
    fun find(key: String): List<String> {
        val a = exact(key); val b = mixed(key)
        return if (a.isEmpty()) b else if (b.isEmpty()) a else a + b
    }
}
