package io.correcta.evaluation.criteria.llmgateway.messaging.dispatch.models

/*
 * Copy of core-service's DispatchLLMGatewayRequest (io.correcta.evaluation.messaging.evaluation.models).
 * Change both together.
 */
data class DispatchLlmGatewayRequest(
    /* Id of the evaluation (submission) or preview execution. */
    val dispatcherId: String,

    val statement: String,

    val harness: String = "",
    val sourceCode: String,
    val language: String,

    val criteria: List<DispatchCriterion>,
)
