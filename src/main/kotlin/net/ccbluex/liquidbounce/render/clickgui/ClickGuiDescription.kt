package net.ccbluex.liquidbounce.render.clickgui

/**
 * 【FIX】ClickGUI 底部模块描述。
 * LiquidBounce 的语言文件在 jar 的 resources/liquidbounce/lang/zh_cn.json
 * (不属于原版 assets 目录), I18n 查不到 — 这里直接从 classpath 正则解析
 * (语言文件是扁平的 "key": "value" 结构, 无嵌套)。
 */
object ClickGuiDescription {

    @Volatile
    private var table: Map<String, String>? = null

    private val ENTRY = Regex("\"([^\"]+)\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")

    private fun unescape(raw: String): String {
        val sb = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            if (c == '\\' && i + 1 < raw.length) {
                when (val n = raw[i + 1]) {
                    'n' -> { sb.append('\n'); i += 2 }
                    't' -> { sb.append('\t'); i += 2 }
                    'r' -> { sb.append('\r'); i += 2 }
                    'b' -> { sb.append('\b'); i += 2 }
                    '"' -> { sb.append('"'); i += 2 }
                    '\\' -> { sb.append('\\'); i += 2 }
                    '/' -> { sb.append('/'); i += 2 }
                    'u' -> if (i + 5 < raw.length) {
                        sb.append(raw.substring(i + 2, i + 6).toInt(16).toChar()); i += 6
                    } else { sb.append(n); i += 2 }
                    else -> { sb.append(n); i += 2 }
                }
            } else {
                sb.append(c); i++
            }
        }
        return sb.toString()
    }

    private fun load(): Map<String, String> {
        table?.let { return it }
        val loaded: Map<String, String> = runCatching {
            val stream = ClickGuiDescription::class.java.classLoader
                .getResourceAsStream("resources/liquidbounce/lang/zh_cn.json")
                ?: return@runCatching emptyMap<String, String>()
            val text = stream.bufferedReader(Charsets.UTF_8).readText()
            val map = HashMap<String, String>()
            for (m in ENTRY.findAll(text)) {
                map[unescape(m.groupValues[1])] = unescape(m.groupValues[2])
            }
            map
        }.getOrDefault(emptyMap())
        table = loaded
        return loaded
    }

    fun describe(moduleName: String): String? {
        val map = load()
        val decap = moduleName.replaceFirstChar { it.lowercase() }
        for (key in listOf(
            "liquidbounce.module.$moduleName.description",
            "liquidbounce.module.$decap.description",
            "liquidbounce.module.${moduleName.lowercase()}.description",
        )) {
            map[key]?.takeIf { it.isNotBlank() }?.let { return it }
        }
        return null
    }
}
