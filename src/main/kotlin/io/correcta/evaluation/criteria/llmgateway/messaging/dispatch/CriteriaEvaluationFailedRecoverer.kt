package io.correcta.evaluation.criteria.llmgateway.messaging.dispatch

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import io.correcta.evaluation.criteria.llmgateway.messaging.dispatch.models.DispatchLlmGatewayRequest
import io.correcta.evaluation.criteria.llmgateway.service.CriteriaEvaluationService
import org.slf4j.LoggerFactory
import org.springframework.amqp.core.Message
import org.springframework.amqp.rabbit.retry.MessageRecoverer
import org.springframework.amqp.rabbit.retry.RejectAndDontRequeueRecoverer
import org.springframework.stereotype.Component

/*
 * Spring Boot hands the listener retry this recoverer (spring.rabbitmq.listener.simple.retry.*).
 * It runs once, after the last attempt failed: it tells core-service the criteria evaluation
 * failed, then rejects the message so it is dead-lettered.
 *
 * If the failure event cannot be published, the message is still dead-lettered and
 * core-service keeps the criteria RUNNING until someone replays it.
 */
@Component
class CriteriaEvaluationFailedRecoverer(
    val criteriaEvaluationService: CriteriaEvaluationService,
    val objectMapper: ObjectMapper,
) : MessageRecoverer {

    private val reject = RejectAndDontRequeueRecoverer()

    override fun recover(message: Message, cause: Throwable) {
        val dispatcherId = try {
            objectMapper.readValue<DispatchLlmGatewayRequest>(message.body).dispatcherId
        } catch (exception: Exception) {
            log.error("Dead-lettering unreadable criteria dispatch (message {}).", message.messageProperties.messageId, exception)
            null
        }

        if (dispatcherId != null) {
            try {
                criteriaEvaluationService.fail(dispatcherId, cause.cause ?: cause)
            } catch (exception: Exception) {
                log.error("Could not publish the failure of {}; dead-lettering it.", dispatcherId, exception)
            }
        }

        reject.recover(message, cause)
    }

    companion object {
        private val log = LoggerFactory.getLogger(CriteriaEvaluationFailedRecoverer::class.java)
    }
}
