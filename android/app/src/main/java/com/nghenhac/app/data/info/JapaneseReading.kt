package com.nghenhac.app.data.info

import com.atilika.kuromoji.ipadic.Token
import com.atilika.kuromoji.ipadic.Tokenizer

/** Đổi câu tiếng Nhật sang chữ katakana đúng cách đọc. Từ điển nặng, tạo lúc cần rồi bỏ, đừng giữ lại. */
internal class JapaneseReading {
    private val tokenizer = Tokenizer()

    fun kana(line: String): String {
        val out = StringBuilder()
        for (token in tokenizer.tokenize(line)) {
            if (out.isNotEmpty() && !joinsPrevious(token)) out.append(' ')
            out.append(if (token.surface == "を") "オ" else token.pronunciation.takeIf { it != UNKNOWN } ?: token.surface)
        }
        return out.replace(INSIDE_BRACKETS, "").replace(SPACES, " ").trim()
    }

    /** Đuôi động từ và dấu câu viết liền với từ đứng trước. */
    private fun joinsPrevious(token: Token): Boolean =
        token.partOfSpeechLevel1 == "助動詞" || token.partOfSpeechLevel2 in TAILS ||
            token.partOfSpeechLevel1 == "記号" && token.partOfSpeechLevel2 != "括弧開"

    private companion object {
        const val UNKNOWN = "*"
        val TAILS = setOf("接続助詞", "接尾")
        val INSIDE_BRACKETS = Regex("(?<=[(（「『])\\s+|\\s+(?=[)）」』])")
        val SPACES = Regex("\\s+")
    }
}
