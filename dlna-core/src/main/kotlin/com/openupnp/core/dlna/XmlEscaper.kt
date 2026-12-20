package com.openupnp.core.dlna

object XmlEscaper {
    /**
     * Escapes XML 1.0 special characters and strips invalid XML 1.0 characters
     * (control codes, U+FFFE/U+FFFF, and unpaired UTF-16 surrogates) so arbitrary
     * filenames never invalidate DIDL-Lite or UPnP responses.
     */
    fun escape(input: String): String {
        val sb = StringBuilder(input.length + 16)
        var i = 0
        val len = input.length
        while (i < len) {
            val ch = input[i]
            when {
                ch == '&' -> sb.append("&amp;")
                ch == '<' -> sb.append("&lt;")
                ch == '>' -> sb.append("&gt;")
                ch == '"' -> sb.append("&quot;")
                ch == '\'' -> sb.append("&apos;")
                ch == '\t' || ch == '\n' || ch == '\r' -> sb.append(ch)
                Character.isHighSurrogate(ch) -> {
                    if (i + 1 < len && Character.isLowSurrogate(input[i + 1])) {
                        sb.append(ch)
                        sb.append(input[i + 1])
                        i++
                    }
                    // Unpaired high surrogates are illegal in XML 1.0; drop them.
                }
                Character.isLowSurrogate(ch) -> {
                    // Unpaired low surrogates are illegal in XML 1.0; drop them.
                }
                else -> {
                    val code = ch.code
                    if ((code in 0x20..0xD7FF) || (code in 0xE000..0xFFFD)) {
                        sb.append(ch)
                    }
                }
            }
            i++
        }
        return sb.toString()
    }
}
