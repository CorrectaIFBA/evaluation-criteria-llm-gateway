package io.correcta.evaluation.criteria.llmgateway.config

import org.springframework.ai.chat.client.ChatClient
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/*
 * Spring AI builds the chat model from spring.ai.openai.* (any OpenAI-compatible API).
 * The client is built but does not connect until the first call.
 */
@Configuration
class LlmConfig {

    @Bean
    fun chatClient(builder: ChatClient.Builder): ChatClient =
        // TODO: temporary, remove with PromptPrinterAdvisor.
        builder.defaultAdvisors(PromptPrinterAdvisor()).build()
}
