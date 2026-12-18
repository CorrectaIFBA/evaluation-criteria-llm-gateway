package io.correcta.evaluation.criteria.llmgateway.service

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.registerKotlinModule
import io.correcta.evaluation.criteria.llmgateway.messaging.dispatch.models.DispatchCriterion
import io.correcta.evaluation.criteria.llmgateway.messaging.event.models.CriterionEvidenceType
import java.math.BigDecimal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class CriteriaResultParserTests {

    private val parser = CriteriaResultParser(ObjectMapper().registerKotlinModule())

    private fun criterion(id: String) = DispatchCriterion(id, "q1", "title", "description", 1.0, "", "")

    private fun entry(id: String, score: String = "0.85", impact: String = "-0.15", position: String = "215-231") = """
        {
          "criterion_id": "$id",
          "score": $score,
          "evidences": [
            { "type": "WARNING", "impact": $impact, "comment": "Pivô fixo.", "positions": ["$position"] }
          ]
        }
    """

    @Test
    fun `maps every entry to a result with its evidences`() {
        val results = parser.parse("[${entry("c1")}]", listOf(criterion("c1")))

        val result = results.single()
        assertEquals("c1", result.criterionId)
        assertEquals(BigDecimal("0.85"), result.rating)
        assertEquals(CriterionEvidenceType.WARNING, result.evidences.single().type)
        assertEquals(BigDecimal("-0.15"), result.evidences.single().impact)
        assertEquals(listOf("215-231"), result.evidences.single().positions)
    }

    @Test
    fun `accepts output wrapped in a Markdown code block and rounds to 2 decimals`() {
        val results = parser.parse("```json\n[${entry("c1", score = "0.856")}]\n```", listOf(criterion("c1")))

        assertEquals(BigDecimal("0.86"), results.single().rating)
    }

    @Test
    fun `keeps columns within one line and turns a span over several lines into whole lines`() {
        val criteria = listOf(criterion("c1"))

        assertEquals(listOf("10:4-10:25"), parser.parse("[${entry("c1", position = "10:4-10:25")}]", criteria).single().evidences.single().positions)
        assertEquals(listOf("15-19"), parser.parse("[${entry("c1", position = "15:1-19:3")}]", criteria).single().evidences.single().positions)
    }

    @Test
    fun `rejects output that is not the JSON array`() {
        assertFailsWith<InvalidCriteriaResultException> { parser.parse("Aqui está a avaliação.", listOf(criterion("c1"))) }
    }

    @Test
    fun `rejects missing, unknown and repeated criteria`() {
        assertFailsWith<InvalidCriteriaResultException> { parser.parse("[${entry("c1")}]", listOf(criterion("c1"), criterion("c2"))) }
        assertFailsWith<InvalidCriteriaResultException> { parser.parse("[${entry("c1")}, ${entry("c9")}]", listOf(criterion("c1"))) }
        assertFailsWith<InvalidCriteriaResultException> { parser.parse("[${entry("c1")}, ${entry("c1")}]", listOf(criterion("c1"))) }
    }

    @Test
    fun `rejects a score, an impact or a position out of range`() {
        val criteria = listOf(criterion("c1"))

        assertFailsWith<InvalidCriteriaResultException> { parser.parse("[${entry("c1", score = "1.2")}]", criteria) }
        assertFailsWith<InvalidCriteriaResultException> { parser.parse("[${entry("c1", impact = "-1.5")}]", criteria) }
        assertFailsWith<InvalidCriteriaResultException> { parser.parse("[${entry("c1", position = "20-10")}]", criteria) }
        assertFailsWith<InvalidCriteriaResultException> { parser.parse("[${entry("c1", position = "line 3")}]", criteria) }
    }
}
