package io.correcta.evaluation.criteria.llmgateway.service

import io.correcta.evaluation.criteria.llmgateway.messaging.event.models.CriterionEvaluationEvidence
import io.correcta.evaluation.criteria.llmgateway.messaging.event.models.CriterionEvaluationResult
import io.correcta.evaluation.criteria.llmgateway.messaging.event.models.CriterionEvidenceType
import java.math.BigDecimal
import kotlin.test.Test
import kotlin.test.assertEquals

class SourceBlockCloserTests {

    private val closer = SourceBlockCloser()

    private val source = """
        |void printRows(int *row, int rowLength)
        |{
        |  for (int j = 0; j < rowLength; j++)
        |  {
        |    printf("%d {", row[j]);
        |    if (j > 0)
        |    {
        |      putchar(' '); // }
        |    }
        |  }
        |  /* { */
        |}
    """.trimMargin()

    private fun closed(vararg positions: String): List<String> {
        val result = CriterionEvaluationResult(
            criterionId = "c1",
            rating = BigDecimal.ONE,
            evidences = listOf(CriterionEvaluationEvidence(CriterionEvidenceType.INFO, BigDecimal.ZERO, "x", positions.toList())),
        )

        return closer.close(listOf(result), source).single().evidences.single().positions
    }

    @Test
    fun `extends a range to the brace that closes the blocks it opens`() {
        assertEquals(listOf("3-10"), closed("3-8"))
        assertEquals(listOf("6-9"), closed("6-8"))
        assertEquals(listOf("1-12"), closed("1-10"))
    }

    @Test
    fun `ignores braces in strings, characters and comments`() {
        assertEquals(listOf("5-5"), closed("5-5"))
        assertEquals(listOf("8-8"), closed("8-8"))
        assertEquals(listOf("11-11"), closed("11-11"))
    }

    @Test
    fun `keeps closed ranges, inner ranges, column ranges and ranges past the end`() {
        assertEquals(listOf("3-10"), closed("3-10"))
        assertEquals(listOf("5-6", "5:5-5:10", "3-40"), closed("5-6", "5:5-5:10", "3-40"))
    }
}
