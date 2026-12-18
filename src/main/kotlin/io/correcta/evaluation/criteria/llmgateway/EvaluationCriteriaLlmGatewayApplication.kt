package io.correcta.evaluation.criteria.llmgateway

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.context.properties.ConfigurationPropertiesScan
import org.springframework.boot.runApplication

@ConfigurationPropertiesScan
@SpringBootApplication
class EvaluationCriteriaLlmGatewayApplication

fun main(args: Array<String>) {
    runApplication<EvaluationCriteriaLlmGatewayApplication>(*args)
}
