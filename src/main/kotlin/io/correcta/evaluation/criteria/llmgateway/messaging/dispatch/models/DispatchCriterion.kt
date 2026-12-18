package io.correcta.evaluation.criteria.llmgateway.messaging.dispatch.models

/* Copy of core-service's AssessmentCriterionView (io.correcta.assessment.api). Change both together. */
data class DispatchCriterion(
    val id: String,
    val questionId: String,
    /* Short name of the criterion, in up to 10 words. */
    val title: String,
    val description: String,
    /* Share of the criterion in the criteria grade. */
    val weight: Double,
    val createdAt: String,
    val updatedAt: String,
)
