package com.gifted.mediapulse.data.model

data class TikTokPost(
    val id: String,
    val title: String,
    val authorName: String,
    val authorHandle: String,
    val authorAvatarUrl: String,
    val coverUrl: String,
    val durationSeconds: Int,
    val videoUrl: String?,
    val hdVideoUrl: String?,
    val watermarkVideoUrl: String?,
    val audioUrl: String?,
    val audioTitle: String,
    val audioAuthor: String,
    val slideImages: List<String>,
) {
    val isSlideshow: Boolean
        get() = slideImages.isNotEmpty()
}

data class TikTokSaveProgress(
    val label: String,
    val currentStep: Int,
    val totalSteps: Int,
    val progress: Float?,
    val isRunning: Boolean = true,
)
