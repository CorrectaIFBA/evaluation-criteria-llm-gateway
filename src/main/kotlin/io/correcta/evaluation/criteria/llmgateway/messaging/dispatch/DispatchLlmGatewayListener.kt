package io.correcta.evaluation.criteria.llmgateway.messaging.dispatch

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import io.correcta.evaluation.criteria.llmgateway.messaging.dispatch.models.DispatchLlmGatewayRequest
import io.correcta.evaluation.criteria.llmgateway.service.CriteriaEvaluationService
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.springframework.amqp.core.Message
import org.springframework.amqp.rabbit.annotation.RabbitListener
import org.springframework.stereotype.Component

/*
 * Consumes criteria dispatches published by core-service's outbox. The outbox
 * delivers at least once, so handling must be idempotent on dispatcherId.
 * A failure is retried in place, then dead-lettered (see spring.rabbitmq.listener.*).
 *
 * The body is read with the application ObjectMapper, not the message converter:
 * core-service's type headers name its own classes, which do not exist here.
 */
@Component
class DispatchLlmGatewayListener(
    val criteriaEvaluationService: CriteriaEvaluationService,
    val objectMapper: ObjectMapper,
) {

    private val log: Logger = LoggerFactory.getLogger(DispatchLlmGatewayListener::class.java)

    @RabbitListener(queues = [DispatchMessaging.DISPATCH_LLM_GATEWAY_QUEUE])
    fun onDispatch(message: Message) {
        val request = objectMapper.readValue<DispatchLlmGatewayRequest>(message.body)

        log.info(
            "Criteria dispatch received for {} ({} criteria, message {}).",
            request.dispatcherId,
            request.criteria.size,
            message.messageProperties.messageId,
        )

        criteriaEvaluationService.evaluate(request)
    }
}
