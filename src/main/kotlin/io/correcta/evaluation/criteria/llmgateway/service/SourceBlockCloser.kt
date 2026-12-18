package io.correcta.evaluation.criteria.llmgateway.service

import io.correcta.evaluation.criteria.llmgateway.messaging.event.models.CriterionEvaluationResult
import org.springframework.stereotype.Component

/*
 * Extends the line ranges of the evidences so that every block they open also closes inside them.
 *
 * The LLM often ends a range on the last statement of a loop or function and leaves out its "}",
 * which the frontend then shows as a cut highlight. A range "a-b" whose lines leave more braces
 * open than they close is extended down to the line that brings the depth back to the depth
 * before line a. Braces in strings, character literals and comments do not count.
 *
 * Ranges with columns, ranges that close no block, and blocks that never close are kept as the LLM wrote them.
 */
@Component
class SourceBlockCloser {

    fun close(results: List<CriterionEvaluationResult>, sourceCode: String): List<CriterionEvaluationResult> {
        val depths = BraceDepths.of(sourceCode)

        return results.map { result ->
            result.copy(
                evidences = result.evidences.map { evidence ->
                    evidence.copy(positions = evidence.positions.map { closeRange(it, depths) })
                },
            )
        }
    }

    private fun closeRange(position: String, depths: BraceDepths): String {
        val (startLine, endLine) = LINE.matchEntire(position)?.destructured?.let { (start, end) -> start.toInt() to end.toInt() }
            ?: return position

        if (endLine > depths.lineCount) return position

        val depthBefore = depths.beforeLine(startLine)
        if (depths.afterLine(endLine) <= depthBefore) return position

        val closingLine = (endLine + 1..depths.lineCount).firstOrNull { depths.afterLine(it) <= depthBefore }
            ?: return position

        return "$startLine-$closingLine"
    }

    /* Brace depth at the end of every line, from 1 to lineCount. */
    private class BraceDepths(private val afterLine: IntArray) {
        val lineCount: Int get() = afterLine.size - 1

        fun afterLine(line: Int): Int = afterLine[line]

        fun beforeLine(line: Int): Int = afterLine[line - 1]

        companion object {
            fun of(source: String): BraceDepths {
                val lines = source.split('\n')
                val afterLine = IntArray(lines.size + 1)
                var depth = 0
                var inBlockComment = false

                lines.forEachIndexed { index, line ->
                    var quote: Char? = null
                    var position = 0

                    while (position < line.length) {
                        val char = line[position]
                        val next = line.getOrNull(position + 1)

                        when {
                            inBlockComment -> if (char == '*' && next == '/') {
                                inBlockComment = false
                                position++
                            }
                            quote != null -> when (char) {
                                '\\' -> position++
                                quote -> quote = null
                            }
                            char == '/' && next == '/' -> break
                            char == '/' && next == '*' -> {
                                inBlockComment = true
                                position++
                            }
                            char == '"' || char == '\'' -> quote = char
                            char == '{' -> depth++
                            char == '}' -> depth--
                        }

                        position++
                    }

                    afterLine[index + 1] = depth
                }

                return BraceDepths(afterLine)
            }
        }
    }

    companion object {
        private val LINE = Regex("""^(\d+)-(\d+)$""")
    }
}
