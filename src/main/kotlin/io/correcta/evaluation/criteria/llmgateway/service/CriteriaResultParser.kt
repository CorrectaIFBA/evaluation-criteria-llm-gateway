package io.correcta.evaluation.criteria.llmgateway.service

import com.fasterxml.jackson.annotation.JsonProperty
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import io.correcta.evaluation.criteria.llmgateway.messaging.dispatch.models.DispatchCriterion
import io.correcta.evaluation.criteria.llmgateway.messaging.event.models.CriterionEvaluationEvidence
import io.correcta.evaluation.criteria.llmgateway.messaging.event.models.CriterionEvaluationResult
import io.correcta.evaluation.criteria.llmgateway.messaging.event.models.CriterionEvidenceType
import java.math.BigDecimal
import java.math.RoundingMode
import org.springframework.stereotype.Component

/* Thrown when the LLM output does not follow the contract of prompts/system-message.st. */
class InvalidCriteriaResultException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

/*
 * Turns the LLM output into one result per criterion of the dispatch.
 * The output must be the JSON array of prompts/system-message.st (section 9), with exactly
 * one entry per criterion. Ratings and impacts are rounded to 2 decimals, as core-service stores them.
 */
@Component
class CriteriaResultParser(val objectMapper: ObjectMapper) {

    fun parse(output: String, criteria: List<DispatchCriterion>): List<CriterionEvaluationResult> {
        val entries = try {
            objectMapper.readValue<List<LlmCriterionResult>>(stripCodeFence(output))
        } catch (exception: Exception) {
            throw InvalidCriteriaResultException("LLM output is not the expected JSON array: ${exception.message}", exception)
        }

        val expectedIds = criteria.map { it.id }.toSet()
        val receivedIds = entries.map { it.criterionId }

        val duplicated = receivedIds.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
        if (duplicated.isNotEmpty()) throw InvalidCriteriaResultException("LLM rated criteria more than once: $duplicated")

        val unknown = receivedIds.toSet() - expectedIds
        if (unknown.isNotEmpty()) throw InvalidCriteriaResultException("LLM rated unknown criteria: $unknown")

        val missing = expectedIds - receivedIds.toSet()
        if (missing.isNotEmpty()) throw InvalidCriteriaResultException("LLM did not rate criteria: $missing")

        return entries.map { it.toResult() }
    }

    private fun LlmCriterionResult.toResult(): CriterionEvaluationResult {
        val rating = score.setScale(2, RoundingMode.HALF_UP)
        if (rating < BigDecimal.ZERO || rating > BigDecimal.ONE) {
            throw InvalidCriteriaResultException("Score of $criterionId out of 0..1: $score")
        }

        return CriterionEvaluationResult(
            criterionId = criterionId,
            rating = rating,
            evidences = evidences.map { it.toEvidence(criterionId) },
        )
    }

    private fun LlmEvidence.toEvidence(criterionId: String): CriterionEvaluationEvidence {
        val impact = impact.setScale(2, RoundingMode.HALF_UP)

        if (impact < MINUS_ONE || impact > BigDecimal.ONE) {
            throw InvalidCriteriaResultException("Evidence impact of $criterionId out of -1..1: ${this.impact}")
        }

        positions.firstOrNull { !it.isValidPosition() }?.let {
            throw InvalidCriteriaResultException("Invalid source position in $criterionId: $it")
        }

        return CriterionEvaluationEvidence(type = type, impact = impact, comment = comment, positions = positions.map { it.withColumnsOnOneLineOnly() })
    }

    /* Same rules as core-service's SourcePosition.parse, so core-service never rejects a position the gateway sent. */
    private fun String.isValidPosition(): Boolean {
        LINE_AND_COLUMN.matchEntire(this)?.destructured?.let { (startLine, startColumn, endLine, endColumn) ->
            val (sl, sc, el, ec) = listOf(startLine, startColumn, endLine, endColumn).map { it.toInt() }
            return sl in 1..el && sc >= 1 && ec >= 1 && (el > sl || ec >= sc)
        }

        LINE.matchEntire(this)?.destructured?.let { (startLine, endLine) ->
            return startLine.toInt() >= 1 && endLine.toInt() >= startLine.toInt()
        }

        return false
    }

    /* Columns are kept only within one line, as the prompt asks; a span over several lines becomes its whole lines. */
    private fun String.withColumnsOnOneLineOnly(): String {
        val (startLine, _, endLine) = LINE_AND_COLUMN.matchEntire(this)?.destructured ?: return this

        return if (startLine == endLine) this else "$startLine-$endLine"
    }

    /* Models sometimes wrap the array in a Markdown code block despite the prompt. */
    private fun stripCodeFence(output: String): String =
        output.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()

    private data class LlmCriterionResult(
        @param:JsonProperty("criterion_id", required = true) val criterionId: String,
        @param:JsonProperty("score", required = true) val score: BigDecimal,
        @param:JsonProperty("evidences") val evidences: List<LlmEvidence> = emptyList(),
    )

    private data class LlmEvidence(
        @param:JsonProperty("type", required = true) val type: CriterionEvidenceType,
        @param:JsonProperty("impact", required = true) val impact: BigDecimal,
        @param:JsonProperty("comment", required = true) val comment: String,
        @param:JsonProperty("positions") val positions: List<String> = emptyList(),
    )

    companion object {
        private val MINUS_ONE = BigDecimal.ONE.negate()
        private val LINE_AND_COLUMN = Regex("""^(\d+):(\d+)-(\d+):(\d+)$""")
        private val LINE = Regex("""^(\d+)-(\d+)$""")
    }
}
