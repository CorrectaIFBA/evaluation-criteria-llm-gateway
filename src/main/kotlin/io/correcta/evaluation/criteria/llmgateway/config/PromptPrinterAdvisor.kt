package io.correcta.evaluation.criteria.llmgateway.config

import org.springframework.ai.chat.client.ChatClientRequest
import org.springframework.ai.chat.client.ChatClientResponse
import org.springframework.ai.chat.client.advisor.api.CallAdvisor
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain

/*
 * TODO: temporary, remove. Prints the final prompt, with the template values already replaced.
 * It prints the student's source code, so do not release it.
 */
class PromptPrinterAdvisor : CallAdvisor {

    override fun getName(): String = "PromptPrinterAdvisor"

    override fun getOrder(): Int = 0

    override fun adviseCall(request: ChatClientRequest, chain: CallAdvisorChain): ChatClientResponse {
        println(
            request.prompt().instructions.joinToString(separator = "\n", postfix = "\n===== END OF PROMPT =====") {
                "===== ${it.messageType} =====\n${it.text}"
            },
        )

        return chain.nextCall(request)
    }
}
