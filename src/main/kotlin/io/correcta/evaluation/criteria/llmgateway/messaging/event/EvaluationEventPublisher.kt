package io.correcta.evaluation.criteria.llmgateway.messaging.event

import com.fasterxml.jackson.databind.ObjectMapper
import io.correcta.evaluation.criteria.llmgateway.messaging.dispatch.DispatchMessaging
import io.correcta.evaluation.criteria.llmgateway.messaging.event.models.EvaluationEvent
import java.time.Duration
import org.springframework.amqp.core.Message
import org.springframework.amqp.core.MessageBuilder
import org.springframework.amqp.core.MessageDeliveryMode
import org.springframework.amqp.core.MessageProperties
import org.springframework.amqp.rabbit.core.RabbitTemplate
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component

/*
 * Publishes criteria events to the queue core-service reads the runner's events from.
 * Each publish waits for the broker's confirm; a failure throws to the caller.
 *
 * The body is JSON written by the application ObjectMapper (subtype name in "type"),
 * with no Java type headers. The message id has a "criteria" part, so it never
 * matches the id of a runner event of the same dispatch.
 */
@Component
class EvaluationEventPublisher(
    val rabbitTemplate: RabbitTemplate,
    val objectMapper: ObjectMapper,
    @param:Value("\${correcta.evaluation-events.confirm-timeout:10s}") val confirmTimeout: Duration,
) {

    fun publish(event: EvaluationEvent) {
        val message = toMessage(event)

        rabbitTemplate.invoke { operations ->
            operations.send(DispatchMessaging.EXCHANGE, DispatchMessaging.EVALUATION_EVENTS_KEY, message)
            operations.waitForConfirmsOrDie(confirmTimeout.toMillis())
        }
    }

    fun toMessage(event: EvaluationEvent): Message =
        MessageBuilder.withBody(objectMapper.writeValueAsBytes(event))
            .setContentType(MessageProperties.CONTENT_TYPE_JSON)
            .setContentEncoding("UTF-8")
            .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
            .setMessageId("${event.dispatcherId}:criteria:${event.sequenceNumber}")
            .setCorrelationId(event.dispatcherId)
            .build()
}
