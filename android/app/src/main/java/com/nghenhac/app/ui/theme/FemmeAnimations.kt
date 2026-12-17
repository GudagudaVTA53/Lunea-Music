package com.nghenhac.app.ui.theme

import androidx.annotation.ArrayRes
import com.nghenhac.app.R

/*
 * Mọi hoạt cảnh Femme. Nguồn ảnh: docs/nguon-anh.md.
 * Khung hình nằm trong res/values/femme_animations.xml. Hai file này sinh bằng cùng một script.
 */

enum class FemmeGroup(val label: String) {
    DANCE("Nhún nhảy"),
    GESTURE("Cử chỉ"),
    CHEERS("Nâng ly"),
    DRINK("Uống"),
    FACE("Biểu cảm"),
    DRUNK("Say và mệt"),
    GHOST("Bóng ma"),
    FRAME("Khung hiệu ứng"),
}

/** Một hoạt cảnh. [id] được lưu trong cài đặt nên không đổi. */
class FemmeAnimation(
    val id: String,
    val name: String,
    val group: FemmeGroup,
    @param:ArrayRes val frames: Int,
    /** Khung nhỏ 192 px cho widget và ô xem trước. */
    @param:ArrayRes val smallFrames: Int,
    @param:ArrayRes val durationsMs: Int,
    /** Độ mạnh của động tác: 1 nhẹ, 2 vừa, 3 mạnh, 4 chỉ dành cho đoạn cao trào. Dùng để xếp điệu nhảy theo nhạc. */
    val level: Int,
    /** Giữa người Femme nằm ở đâu theo chiều ngang khung hình (0 trái, 1 phải), để đổi động tác không bị giật ngang. */
    val centerX: Float,
)

object FemmeAnimations {
    val all: List<FemmeAnimation> = listOf(
        FemmeAnimation("result_ac", "Nhún nhảy hai tay", FemmeGroup.DANCE, R.array.femme_result_ac, R.array.femme_result_ac_small, R.array.femme_result_ac_ms, 2, 0.499f),
        FemmeAnimation("standby_ab", "Lắc lư", FemmeGroup.DANCE, R.array.femme_standby_ab, R.array.femme_standby_ab_small, R.array.femme_standby_ab_ms, 2, 0.509f),
        FemmeAnimation("standby_ab_02", "Vung tay cổ vũ", FemmeGroup.DANCE, R.array.femme_standby_ab_02, R.array.femme_standby_ab_02_small, R.array.femme_standby_ab_02_ms, 3, 0.477f),
        FemmeAnimation("standby_ac_05", "Cánh tay vẫy", FemmeGroup.DANCE, R.array.femme_standby_ac_05, R.array.femme_standby_ac_05_small, R.array.femme_standby_ac_05_ms, 3, 0.329f),
        FemmeAnimation("standby_ac_07", "Đầu co giãn", FemmeGroup.DANCE, R.array.femme_standby_ac_07, R.array.femme_standby_ac_07_small, R.array.femme_standby_ac_07_ms, 3, 0.557f),
        FemmeAnimation("win_ab", "Cười khoái chí", FemmeGroup.DANCE, R.array.femme_win_ab, R.array.femme_win_ab_small, R.array.femme_win_ab_ms, 3, 0.554f),
        FemmeAnimation("result_aa_02", "Vẫy tai cười hiền", FemmeGroup.DANCE, R.array.femme_result_aa_02, R.array.femme_result_aa_02_small, R.array.femme_result_aa_02_ms, 1, 0.545f),
        FemmeAnimation("result_ab_02", "Vẫy tai cười ranh", FemmeGroup.DANCE, R.array.femme_result_ab_02, R.array.femme_result_ab_02_small, R.array.femme_result_ab_02_ms, 1, 0.545f),
        FemmeAnimation("bow_a", "Cúi chào", FemmeGroup.GESTURE, R.array.femme_bow_a, R.array.femme_bow_a_small, R.array.femme_bow_a_ms, 2, 0.502f),
        FemmeAnimation("shuffle_ab", "Đưa tay xáo bài", FemmeGroup.GESTURE, R.array.femme_shuffle_ab, R.array.femme_shuffle_ab_small, R.array.femme_shuffle_ab_ms, 1, 0.493f),
        FemmeAnimation("yes_aa", "Chỉ tay đồng ý", FemmeGroup.GESTURE, R.array.femme_yes_aa, R.array.femme_yes_aa_small, R.array.femme_yes_aa_ms, 1, 0.438f),
        FemmeAnimation("yes_ab", "Chỉ tay cười tít", FemmeGroup.GESTURE, R.array.femme_yes_ab, R.array.femme_yes_ab_small, R.array.femme_yes_ab_ms, 2, 0.438f),
        FemmeAnimation("yes_ac", "Chỉ tay đỏ mặt", FemmeGroup.GESTURE, R.array.femme_yes_ac, R.array.femme_yes_ac_small, R.array.femme_yes_ac_ms, 2, 0.438f),
        FemmeAnimation("suggest_aa", "Xòe tay mời", FemmeGroup.GESTURE, R.array.femme_suggest_aa, R.array.femme_suggest_aa_small, R.array.femme_suggest_aa_ms, 1, 0.483f),
        FemmeAnimation("suggest_ab", "Xòe tay cười ranh", FemmeGroup.GESTURE, R.array.femme_suggest_ab, R.array.femme_suggest_ab_small, R.array.femme_suggest_ab_ms, 2, 0.483f),
        FemmeAnimation("suggest_ac", "Xòe tay đỏ mặt", FemmeGroup.GESTURE, R.array.femme_suggest_ac, R.array.femme_suggest_ac_small, R.array.femme_suggest_ac_ms, 2, 0.483f),
        FemmeAnimation("old_win", "Khoe tay quái vật", FemmeGroup.GESTURE, R.array.femme_old_win, R.array.femme_old_win_small, R.array.femme_old_win_ms, 3, 0.5f),
        FemmeAnimation("old_dance", "Nâng ly rồi hạ", FemmeGroup.CHEERS, R.array.femme_old_dance, R.array.femme_old_dance_small, R.array.femme_old_dance_ms, 2, 0.5f),
        FemmeAnimation("cheers_aa", "Nâng ly", FemmeGroup.CHEERS, R.array.femme_cheers_aa, R.array.femme_cheers_aa_small, R.array.femme_cheers_aa_ms, 2, 0.49f),
        FemmeAnimation("cheers_aa_still", "Cầm ly đứng yên", FemmeGroup.CHEERS, R.array.femme_cheers_aa_still, R.array.femme_cheers_aa_still_small, R.array.femme_cheers_aa_still_ms, 1, 0.502f),
        FemmeAnimation("cheers_ab", "Nâng ly hò reo", FemmeGroup.CHEERS, R.array.femme_cheers_ab, R.array.femme_cheers_ab_small, R.array.femme_cheers_ab_ms, 3, 0.474f),
        FemmeAnimation("cheers_ac_01", "Giơ ly từ dưới lên", FemmeGroup.CHEERS, R.array.femme_cheers_ac_01, R.array.femme_cheers_ac_01_small, R.array.femme_cheers_ac_01_ms, 3, 0.465f),
        FemmeAnimation("cheers_ac_02", "Nâng ly say sưa", FemmeGroup.CHEERS, R.array.femme_cheers_ac_02, R.array.femme_cheers_ac_02_small, R.array.femme_cheers_ac_02_ms, 3, 0.487f),
        FemmeAnimation("standby_ac_06", "Tung ly", FemmeGroup.CHEERS, R.array.femme_standby_ac_06, R.array.femme_standby_ac_06_small, R.array.femme_standby_ac_06_ms, 3, 0.5f),
        FemmeAnimation("drink_aa_01", "Uống một hơi", FemmeGroup.DRINK, R.array.femme_drink_aa_01, R.array.femme_drink_aa_01_small, R.array.femme_drink_aa_01_ms, 1, 0.497f),
        FemmeAnimation("drink_aa_02", "Uống một hơi rồi bùng nổ", FemmeGroup.DRINK, R.array.femme_drink_aa_02, R.array.femme_drink_aa_02_small, R.array.femme_drink_aa_02_ms, 3, 0.552f),
        FemmeAnimation("drink_ba_01", "Uống ngụm lớn", FemmeGroup.DRINK, R.array.femme_drink_ba_01, R.array.femme_drink_ba_01_small, R.array.femme_drink_ba_01_ms, 2, 0.502f),
        FemmeAnimation("drink_ba_02", "Uống ngụm lớn rồi bùng nổ", FemmeGroup.DRINK, R.array.femme_drink_ba_02, R.array.femme_drink_ba_02_small, R.array.femme_drink_ba_02_ms, 3, 0.552f),
        FemmeAnimation("drink_ac_01", "Uống ngửa người", FemmeGroup.DRINK, R.array.femme_drink_ac_01, R.array.femme_drink_ac_01_small, R.array.femme_drink_ac_01_ms, 2, 0.54f),
        FemmeAnimation("drink_ac_02", "Uống ngửa người rồi bùng nổ", FemmeGroup.DRINK, R.array.femme_drink_ac_02, R.array.femme_drink_ac_02_small, R.array.femme_drink_ac_02_ms, 3, 0.5f),
        FemmeAnimation("drink_a_key", "Nuốt chìa khóa", FemmeGroup.DRINK, R.array.femme_drink_a_key, R.array.femme_drink_a_key_small, R.array.femme_drink_a_key_ms, 2, 0.547f),
        FemmeAnimation("standby_aa_mabataki", "Chớp mắt", FemmeGroup.FACE, R.array.femme_standby_aa_mabataki, R.array.femme_standby_aa_mabataki_small, R.array.femme_standby_aa_mabataki_ms, 1, 0.502f),
        FemmeAnimation("standby_aa_01", "Mắt tròn", FemmeGroup.FACE, R.array.femme_standby_aa_01, R.array.femme_standby_aa_01_small, R.array.femme_standby_aa_01_ms, 1, 0.502f),
        FemmeAnimation("standby_aa_02", "Cười nhẹ", FemmeGroup.FACE, R.array.femme_standby_aa_02, R.array.femme_standby_aa_02_small, R.array.femme_standby_aa_02_ms, 1, 0.502f),
        FemmeAnimation("standby_aa_03", "Cười lim dim", FemmeGroup.FACE, R.array.femme_standby_aa_03, R.array.femme_standby_aa_03_small, R.array.femme_standby_aa_03_ms, 1, 0.502f),
        FemmeAnimation("standby_aa_05", "Cười tít mắt", FemmeGroup.FACE, R.array.femme_standby_aa_05, R.array.femme_standby_aa_05_small, R.array.femme_standby_aa_05_ms, 1, 0.502f),
        FemmeAnimation("standby_aa_15", "Cười hết cỡ", FemmeGroup.FACE, R.array.femme_standby_aa_15, R.array.femme_standby_aa_15_small, R.array.femme_standby_aa_15_ms, 1, 0.502f),
        FemmeAnimation("standby_aa_13", "Cười mệt", FemmeGroup.FACE, R.array.femme_standby_aa_13, R.array.femme_standby_aa_13_small, R.array.femme_standby_aa_13_ms, 1, 0.502f),
        FemmeAnimation("standby_aa_06", "Nhắm mắt thở", FemmeGroup.FACE, R.array.femme_standby_aa_06, R.array.femme_standby_aa_06_small, R.array.femme_standby_aa_06_ms, 1, 0.502f),
        FemmeAnimation("standby_aa_close", "Nhắm mắt đứng yên", FemmeGroup.FACE, R.array.femme_standby_aa_close, R.array.femme_standby_aa_close_small, R.array.femme_standby_aa_close_ms, 1, 0.5f),
        FemmeAnimation("standby_aa_07", "Ngạc nhiên", FemmeGroup.FACE, R.array.femme_standby_aa_07, R.array.femme_standby_aa_07_small, R.array.femme_standby_aa_07_ms, 1, 0.502f),
        FemmeAnimation("standby_aa_14", "Hoảng hốt", FemmeGroup.FACE, R.array.femme_standby_aa_14, R.array.femme_standby_aa_14_small, R.array.femme_standby_aa_14_ms, 1, 0.502f),
        FemmeAnimation("standby_aa_08", "Buồn ngủ", FemmeGroup.FACE, R.array.femme_standby_aa_08, R.array.femme_standby_aa_08_small, R.array.femme_standby_aa_08_ms, 1, 0.502f),
        FemmeAnimation("standby_aa_09", "Nghiêm mặt", FemmeGroup.FACE, R.array.femme_standby_aa_09, R.array.femme_standby_aa_09_small, R.array.femme_standby_aa_09_ms, 1, 0.502f),
        FemmeAnimation("standby_aa_10", "Lườm", FemmeGroup.FACE, R.array.femme_standby_aa_10, R.array.femme_standby_aa_10_small, R.array.femme_standby_aa_10_ms, 1, 0.502f),
        FemmeAnimation("standby_aa_11", "Chán đời", FemmeGroup.FACE, R.array.femme_standby_aa_11, R.array.femme_standby_aa_11_small, R.array.femme_standby_aa_11_ms, 1, 0.502f),
        FemmeAnimation("standby_aa_12", "Đỏ mặt đổ mồ hôi", FemmeGroup.FACE, R.array.femme_standby_aa_12, R.array.femme_standby_aa_12_small, R.array.femme_standby_aa_12_ms, 1, 0.502f),
        FemmeAnimation("standby_aa_04", "Chảy dãi", FemmeGroup.FACE, R.array.femme_standby_aa_04, R.array.femme_standby_aa_04_small, R.array.femme_standby_aa_04_ms, 1, 0.502f),
        FemmeAnimation("stand1", "Đứng cả người", FemmeGroup.FACE, R.array.femme_stand1, R.array.femme_stand1_small, R.array.femme_stand1_ms, 1, 0.5f),
        FemmeAnimation("stand2", "Đứng cả người tối mặt", FemmeGroup.FACE, R.array.femme_stand2, R.array.femme_stand2_small, R.array.femme_stand2_ms, 1, 0.5f),
        FemmeAnimation("old_result_c", "Ngồi ôm mặt", FemmeGroup.DRUNK, R.array.femme_old_result_c, R.array.femme_old_result_c_small, R.array.femme_old_result_c_ms, 1, 0.5f),
        FemmeAnimation("old_result_a", "Ngồi chớp mắt", FemmeGroup.DRUNK, R.array.femme_old_result_a, R.array.femme_old_result_a_small, R.array.femme_old_result_a_ms, 1, 0.5f),
        FemmeAnimation("old_result_b", "Ngồi liếc nhìn", FemmeGroup.DRUNK, R.array.femme_old_result_b, R.array.femme_old_result_b_small, R.array.femme_old_result_b_ms, 1, 0.5f),
        FemmeAnimation("old_sleep", "Gục ngủ", FemmeGroup.DRUNK, R.array.femme_old_sleep, R.array.femme_old_sleep_small, R.array.femme_old_sleep_ms, 2, 0.5f),
        FemmeAnimation("puke_a_03", "Bịt miệng", FemmeGroup.DRUNK, R.array.femme_puke_a_03, R.array.femme_puke_a_03_small, R.array.femme_puke_a_03_ms, 3, 0.519f),
        FemmeAnimation("old_puke1", "Nôn", FemmeGroup.DRUNK, R.array.femme_old_puke1, R.array.femme_old_puke1_small, R.array.femme_old_puke1_ms, 2, 0.5f),
        FemmeAnimation("old_puke2", "Nôn rồi gục", FemmeGroup.DRUNK, R.array.femme_old_puke2, R.array.femme_old_puke2_small, R.array.femme_old_puke2_ms, 2, 0.5f),
        FemmeAnimation("puke_a_04", "Lảo đảo rồi tan biến", FemmeGroup.DRUNK, R.array.femme_puke_a_04, R.array.femme_puke_a_04_small, R.array.femme_puke_a_04_ms, 3, 0.437f),
        FemmeAnimation("puke_a_05", "Phun mực đen", FemmeGroup.DRUNK, R.array.femme_puke_a_05, R.array.femme_puke_a_05_small, R.array.femme_puke_a_05_ms, 1, 0.501f),
        FemmeAnimation("standby_ac_01", "Ló đầu ngơ ngác", FemmeGroup.GHOST, R.array.femme_standby_ac_01, R.array.femme_standby_ac_01_small, R.array.femme_standby_ac_01_ms, 2, 0.472f),
        FemmeAnimation("standby_ac_03", "Nghiêng đầu ám đỏ", FemmeGroup.GHOST, R.array.femme_standby_ac_03, R.array.femme_standby_ac_03_small, R.array.femme_standby_ac_03_ms, 2, 0.5f),
        FemmeAnimation("standby_ac_04", "Bóng đen nhảy múa", FemmeGroup.GHOST, R.array.femme_standby_ac_04, R.array.femme_standby_ac_04_small, R.array.femme_standby_ac_04_ms, 4, 0.516f),
        FemmeAnimation("puke_a_06", "Bóng đen cuồng loạn", FemmeGroup.GHOST, R.array.femme_puke_a_06, R.array.femme_puke_a_06_small, R.array.femme_puke_a_06_ms, 4, 0.488f),
        FemmeAnimation("old_trick_bottle", "Khung bàn tay miệng", FemmeGroup.FRAME, R.array.femme_old_trick_bottle, R.array.femme_old_trick_bottle_small, R.array.femme_old_trick_bottle_ms, 3, 0.5f),
        FemmeAnimation("old_trick_card", "Khung cánh cửa đỏ", FemmeGroup.FRAME, R.array.femme_old_trick_card, R.array.femme_old_trick_card_small, R.array.femme_old_trick_card_ms, 2, 0.5f),
        FemmeAnimation("old_trick_rule", "Khung bàn tay mắt", FemmeGroup.FRAME, R.array.femme_old_trick_rule, R.array.femme_old_trick_rule_small, R.array.femme_old_trick_rule_ms, 3, 0.5f),
        FemmeAnimation("rule_cutin", "Khung mực đen trắng", FemmeGroup.FRAME, R.array.femme_rule_cutin, R.array.femme_rule_cutin_small, R.array.femme_rule_cutin_ms, 2, 0.47f),
        FemmeAnimation("trick2_bottle_bottle", "Hai bàn tay miệng", FemmeGroup.FRAME, R.array.femme_trick2_bottle_bottle, R.array.femme_trick2_bottle_bottle_small, R.array.femme_trick2_bottle_bottle_ms, 3, 0.5f),
        FemmeAnimation("trick2_card_card", "Hai cánh cửa đỏ", FemmeGroup.FRAME, R.array.femme_trick2_card_card, R.array.femme_trick2_card_card_small, R.array.femme_trick2_card_card_ms, 2, 0.5f),
        FemmeAnimation("trick2_rule_rule", "Hai bàn tay mắt", FemmeGroup.FRAME, R.array.femme_trick2_rule_rule, R.array.femme_trick2_rule_rule_small, R.array.femme_trick2_rule_rule_ms, 2, 0.5f),
        FemmeAnimation("trick2_bottle_card", "Tay miệng và cửa đỏ", FemmeGroup.FRAME, R.array.femme_trick2_bottle_card, R.array.femme_trick2_bottle_card_small, R.array.femme_trick2_bottle_card_ms, 2, 0.5f),
        FemmeAnimation("trick2_bottle_rule", "Tay miệng và tay mắt", FemmeGroup.FRAME, R.array.femme_trick2_bottle_rule, R.array.femme_trick2_bottle_rule_small, R.array.femme_trick2_bottle_rule_ms, 3, 0.5f),
        FemmeAnimation("trick2_rule_card", "Tay mắt và cửa đỏ", FemmeGroup.FRAME, R.array.femme_trick2_rule_card, R.array.femme_trick2_rule_card_small, R.array.femme_trick2_rule_card_ms, 2, 0.5f),
    )

    private val byId = all.associateBy { it.id }

    fun byId(id: String?): FemmeAnimation? = byId[id]
}
