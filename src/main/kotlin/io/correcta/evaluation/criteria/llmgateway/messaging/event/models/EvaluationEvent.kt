package io.correcta.evaluation.criteria.llmgateway.messaging.event.models

import com.fasterxml.jackson.annotation.JsonSubTypes
import com.fasterxml.jackson.annotation.JsonTypeInfo
import java.math.BigDecimal
import java.time.Instant

/*
 * Events published to RabbitMQ for the criteria evaluation of one dispatch.
 *
 * Wire format: JSON with a "type" field naming the subtype. core-service keeps a copy of these
 * models in its EvaluationEvent (io.correcta.evaluation.messaging.events.models); keep both identical.
 *
 * The names differ from the runner's EXECUTION_* events on purpose: both streams share one queue
 * and one dispatcherId, and core-service applies EXECUTION_* to the test case status.
 *
 * sequenceNumber is the gateway's own sequence for one dispatch and starts at 1. It is independent
 * of the runner's sequence, so core-service must track it apart from the test case events.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.PROPERTY, property = "type")
@JsonSubTypes(
    JsonSubTypes.Type(value = EvaluationEvent.CriteriaEvaluationStarted::class, name = "CRITERIA_EVALUATION_STARTED"),
    JsonSubTypes.Type(value = EvaluationEvent.CriteriaEvaluationCompleted::class, name = "CRITERIA_EVALUATION_COMPLETED"),
    JsonSubTypes.Type(value = EvaluationEvent.CriteriaEvaluationFailed::class, name = "CRITERIA_EVALUATION_FAILED"),
)
sealed class EvaluationEvent {
    abstract val dispatcherId: String
    abstract val dispatchingType: EvaluationType
    abstract val sequenceNumber: Long
    abstract val occurredAt: Instant

    /* Sent before the LLM is called. */
    data class CriteriaEvaluationStarted(
        override val dispatcherId: String,
        override val dispatchingType: EvaluationType = EvaluationType.FINAL,
        override val sequenceNumber: Long,
        override val occurredAt: Instant,
    ) : EvaluationEvent()

    /* Sent once the LLM output is parsed and validated: one result per criterion of the dispatch. */
    data class CriteriaEvaluationCompleted(
        override val dispatcherId: String,
        override val dispatchingType: EvaluationType = EvaluationType.FINAL,
        override val sequenceNumber: Long,
        override val occurredAt: Instant,
        val results: List<CriterionEvaluationResult>,
    ) : EvaluationEvent()

    /* Sent once, after the last retry fails. */
    data class CriteriaEvaluationFailed(
        override val dispatcherId: String,
        override val dispatchingType: EvaluationType = EvaluationType.FINAL,
        override val sequenceNumber: Long,
        override val occurredAt: Instant,
        val errorMessage: String,
    ) : EvaluationEvent()
}

enum class EvaluationType {
    PARTIAL,
    FINAL,
}

/* Rating of one criterion. Maps to core-service's CriterionResult. */
data class CriterionEvaluationResult(
    val criterionId: String,
    /* From 0.00 (criterion not met) to 1.00 (fully met). */
    val rating: BigDecimal,
    val evidences: List<CriterionEvaluationEvidence>,
)

/* One piece of evidence for a rating. Maps to core-service's CriterionEvidence. */
data class CriterionEvaluationEvidence(
    val type: CriterionEvidenceType,
    /* Effect of the evidence on the rating, from -1.00 to 1.00. */
    val impact: BigDecimal,
    val comment: String,
    /* Places in the source code as the LLM wrote them, e.g. "205-213". core-service parses them. */
    val positions: List<String>,
)

/* Copy of core-service's CriterionEvidenceType (io.correcta.evaluation.entities). Change both together. */
enum class CriterionEvidenceType {
    POSITIVE,
    NEGATIVE,
    WARNING,
    INFO,
}
