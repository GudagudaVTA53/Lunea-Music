package com.nghenhac.app.data.video

/** Một file video trong máy. Không lưu vào database, đọc thẳng từ MediaStore mỗi lần. */
data class VideoItem(
    val id: Long,
    val contentUri: String,
    val title: String,
    val fileName: String,
    val folder: String,
    /** Thư mục chứa video, theo cách MediaStore chia. */
    val bucketId: String,
    val bucketName: String,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val dateModified: Long,
    val sizeBytes: Long,
)
