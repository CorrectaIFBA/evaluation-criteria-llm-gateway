package io.correcta.evaluation.criteria.llmgateway.service

import com.fasterxml.jackson.databind.ObjectMapper
import io.correcta.evaluation.criteria.llmgateway.messaging.dispatch.models.DispatchLlmGatewayRequest
import io.correcta.evaluation.criteria.llmgateway.messaging.event.EvaluationEventPublisher
import io.correcta.evaluation.criteria.llmgateway.messaging.event.models.CriterionEvaluationResult
import io.correcta.evaluation.criteria.llmgateway.messaging.event.models.EvaluationEvent
import java.time.Clock
import org.slf4j.LoggerFactory
import org.springframework.ai.chat.client.ChatClient
import org.springframework.beans.factory.annotation.Value
import org.springframework.core.io.Resource
import org.springframework.stereotype.Service

/*
 * Rates the source code of one dispatch against each of its criteria with the LLM.
 *
 * Every attempt publishes the same sequence: CriteriaEvaluationStarted (#1), then
 * CriteriaEvaluationCompleted (#2) on success. A failure throws, so the listener retries;
 * after the last attempt CriteriaEvaluationFailedRecoverer publishes CriteriaEvaluationFailed (#2).
 * core-service skips an event it already applied, so a retry or a redelivery repeats no change.
 */
@Service
class CriteriaEvaluationService(
    val chatClient: ChatClient,
    @param:Value("classpath:/prompts/system-message.st") val systemPrompt: Resource,
    @param:Value("classpath:/prompts/user-message.st") val userPrompt: Resource,
    val objectMapper: ObjectMapper,
    val criteriaResultParser: CriteriaResultParser,
    val sourceBlockCloser: SourceBlockCloser,
    val eventPublisher: EvaluationEventPublisher,
    val clock: Clock,
) {

    fun evaluate(request: DispatchLlmGatewayRequest) {
        log.debug("Evaluating {} criteria of {}.", request.criteria.size, request.dispatcherId)

        eventPublisher.publish(
            EvaluationEvent.CriteriaEvaluationStarted(
                dispatcherId = request.dispatcherId,
                sequenceNumber = STARTED_SEQUENCE_NUMBER,
                occurredAt = clock.instant(),
            ),
        )

        val results = try {
            rate(request)
        } catch (exception: Exception) {
            // The listener retry logs nothing about a failed attempt, so say here why this one failed.
            log.warn("Criteria evaluation attempt of {} failed: {}", request.dispatcherId, exception.message, exception)
            throw exception
        }

        eventPublisher.publish(
            EvaluationEvent.CriteriaEvaluationCompleted(
                dispatcherId = request.dispatcherId,
                sequenceNumber = FINAL_SEQUENCE_NUMBER,
                occurredAt = clock.instant(),
                results = results,
            ),
        )

        log.info("Criteria evaluation of {} completed: {} criteria rated.", request.dispatcherId, results.size)
    }

    private fun rate(request: DispatchLlmGatewayRequest): List<CriterionEvaluationResult> {
        val output = chatClient.prompt()
            .system { it.text(systemPrompt) }
            .user {
                it.text(userPrompt)
                    .param("language", request.language)
                    .param("harness", request.harness)
                    .param("statement", request.statement)
                    .param("criteria", objectMapper.writeValueAsString(request.criteria))
                    .param("source_code", request.sourceCode)
            }
            .call()
            .content()
            ?: throw InvalidCriteriaResultException("LLM returned no content.")

        val results = criteriaResultParser.parse(output, request.criteria)

        return sourceBlockCloser.close(results, request.sourceCode)
    }

    /* Called once, after the last attempt failed. */
    fun fail(dispatcherId: String, cause: Throwable) {
        eventPublisher.publish(
            EvaluationEvent.CriteriaEvaluationFailed(
                dispatcherId = dispatcherId,
                sequenceNumber = FINAL_SEQUENCE_NUMBER,
                occurredAt = clock.instant(),
                errorMessage = (cause.message ?: cause::class.simpleName ?: "Unknown error").take(MAX_ERROR_MESSAGE_LENGTH),
            ),
        )

        log.warn("Criteria evaluation of {} failed.", dispatcherId, cause)
    }

    companion object {
        private val log = LoggerFactory.getLogger(CriteriaEvaluationService::class.java)

        const val STARTED_SEQUENCE_NUMBER = 1L
        const val FINAL_SEQUENCE_NUMBER = 2L
        private const val MAX_ERROR_MESSAGE_LENGTH = 2000
    }
}
