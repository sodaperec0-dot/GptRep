package ru.mesh.expressive.data.model

internal data class HomeworkStep(val id: String, val text: String, val done: Boolean = false)

internal data class StudyReviewPoint(
    val id: String,
    val x: Float,
    val y: Float,
    val topic: String,
    val mistake: String,
    val question: String,
    val practiced: Boolean = false
)

internal data class StudyReview(
    val id: String,
    val title: String,
    val photo: String? = null,
    val points: List<StudyReviewPoint> = emptyList()
)
