package io.correcta.evaluation.criteria.llmgateway.config

import com.fasterxml.jackson.databind.ObjectMapper
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter
import org.springframework.amqp.support.converter.MessageConverter
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/*
 * Spring Boot applies a single MessageConverter bean to the RabbitTemplate and to the listener containers.
 * Messages are JSON, written and read with the application's ObjectMapper (Kotlin and java.time modules).
 */
@Configuration
class RabbitConfig {

    @Bean
    fun rabbitMessageConverter(objectMapper: ObjectMapper): MessageConverter =
        Jackson2JsonMessageConverter(objectMapper)
}
