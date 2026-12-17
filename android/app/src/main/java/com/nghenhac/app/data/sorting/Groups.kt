package com.nghenhac.app.data.sorting

/** Hoàn cảnh nghe. */
enum class Situation(val label: String) {
    HYPE("Đi đường cháy"),
    CHILL("Đi đường chill"),
    SLEEP("Đi ngủ"),
}

enum class Mood(val label: String) {
    HAPPY("Vui"),
    SAD("Buồn"),
}

enum class Language(val label: String) {
    VIETNAMESE("Nhạc Việt"),
    JAPANESE("Nhạc Nhật"),
    CHINESE("Nhạc Trung"),
    KOREAN("Nhạc Hàn"),
    ENGLISH("Nhạc Âu Mỹ"),
    INSTRUMENTAL("Không lời"),
}
