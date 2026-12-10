package com.example.uncensoredllm

/**
 * Prompt templates for various uncensored/abliterated model formats.
 * Correct formatting is critical for model performance and instruction following.
 */

object PromptTemplates {

    // ----------------------------------------------------------------------
    // Llama 3 / Dolphin / OpenChat / Zephyr (ChatML-like)
    // ----------------------------------------------------------------------
    fun llama3Instruct(systemPrompt: String, userMessage: String, history: List<ChatMessage> = emptyList()): String {
        val sb = StringBuilder()
        sb.append("<|begin_of_text|>")
        // System
        sb.append("<|start_header_id|>system<|end_header_id|>\n\n")
        sb.append(systemPrompt.trim())
        sb.append("<|eot_id|>")
        // History
        for (msg in history) {
            when (msg.role) {
                ChatRole.USER -> {
                    sb.append("<|start_header_id|>user<|end_header_id|>\n\n")
                    sb.append(msg.content.trim())
                    sb.append("<|eot_id|>")
                }
                ChatRole.ASSISTANT -> {
                    sb.append("<|start_header_id|>assistant<|end_header_id|>\n\n")
                    sb.append(msg.content.trim())
                    sb.append("<|eot_id|>")
                }
                ChatRole.SYSTEM -> { /* skip, already added */ }
            }
        }
        // Current user
        sb.append("<|start_header_id|>user<|end_header_id|>\n\n")
        sb.append(userMessage.trim())
        sb.append("<|eot_id|>")
        // Assistant start
        sb.append("<|start_header_id|>assistant<|end_header_id|>\n\n")
        return sb.toString()
    }

    // ----------------------------------------------------------------------
    // Zephyr / Mistral Instruct (no system header in original, but we add)
    // ----------------------------------------------------------------------
    fun zephyr(systemPrompt: String, userMessage: String, history: List<ChatMessage> = emptyList()): String {
        val sb = StringBuilder()
        sb.append("<|system|>\n")
        sb.append(systemPrompt.trim())
        sb.append("</s>")
        for (msg in history) {
            when (msg.role) {
                ChatRole.USER -> {
                    sb.append("<|user|>\n")
                    sb.append(msg.content.trim())
                    sb.append("</s>")
                }
                ChatRole.ASSISTANT -> {
                    sb.append("<|assistant|>\n")
                    sb.append(msg.content.trim())
                    sb.append("</s>")
                }
                ChatRole.SYSTEM -> { /* skip */ }
            }
        }
        sb.append("<|user|>\n")
        sb.append(userMessage.trim())
        sb.append("</s>")
        sb.append("<|assistant|>\n")
        return sb.toString()
    }

    // ----------------------------------------------------------------------
    // Gemma 2 Instruct
    // ----------------------------------------------------------------------
    fun gemmaInstruct(systemPrompt: String, userMessage: String, history: List<ChatMessage> = emptyList()): String {
        val sb = StringBuilder()
        // Gemma uses <start_of_turn>user/model<end_of_turn>
        // System prompt is prepended to first user turn
        var firstUser = true
        for (msg in history) {
            when (msg.role) {
                ChatRole.USER -> {
                    sb.append("<start_of_turn>user\n")
                    if (firstUser && systemPrompt.isNotBlank()) {
                        sb.append(systemPrompt.trim()).append("\n\n")
                        firstUser = false
                    }
                    sb.append(msg.content.trim())
                    sb.append("<end_of_turn>\n")
                }
                ChatRole.ASSISTANT -> {
                    sb.append("<start_of_turn>model\n")
                    sb.append(msg.content.trim())
                    sb.append("<end_of_turn>\n")
                }
                ChatRole.SYSTEM -> { /* handled in first user */ }
            }
        }
        // Current user
        sb.append("<start_of_turn>user\n")
        if (firstUser && systemPrompt.isNotBlank()) {
            sb.append(systemPrompt.trim()).append("\n\n")
        }
        sb.append(userMessage.trim())
        sb.append("<end_of_turn>\n")
        sb.append("<start_of_turn>model\n")
        return sb.toString()
    }

    // ----------------------------------------------------------------------
    // Qwen 2.5 Chat
    // ----------------------------------------------------------------------
    fun qwenChat(systemPrompt: String, userMessage: String, history: List<ChatMessage> = emptyList()): String {
        val sb = StringBuilder()
        sb.append("<|im_start|>system\n")
        sb.append(systemPrompt.trim())
        sb.append("<|im_end|>\n")
        for (msg in history) {
            when (msg.role) {
                ChatRole.USER -> {
                    sb.append("<|im_start|>user\n")
                    sb.append(msg.content.trim())
                    sb.append("<|im_end|>\n")
                }
                ChatRole.ASSISTANT -> {
                    sb.append("<|im_start|>assistant\n")
                    sb.append(msg.content.trim())
                    sb.append("<|im_end|>\n")
                }
                ChatRole.SYSTEM -> { /* skip */ }
            }
        }
        sb.append("<|im_start|>user\n")
        sb.append(userMessage.trim())
        sb.append("<|im_end|>\n")
        sb.append("<|im_start|>assistant\n")
        return sb.toString()
    }

    // ----------------------------------------------------------------------
    // Phi-3
    // ----------------------------------------------------------------------
    fun phi3(systemPrompt: String, userMessage: String, history: List<ChatMessage> = emptyList()): String {
        val sb = StringBuilder()
        sb.append("<|system|>\n")
        sb.append(systemPrompt.trim())
        sb.append("<|end|>\n")
        for (msg in history) {
            when (msg.role) {
                ChatRole.USER -> {
                    sb.append("<|user|>\n")
                    sb.append(msg.content.trim())
                    sb.append("<|end|>\n")
                }
                ChatRole.ASSISTANT -> {
                    sb.append("<|assistant|>\n")
                    sb.append(msg.content.trim())
                    sb.append("<|end|>\n")
                }
                ChatRole.SYSTEM -> { /* skip */ }
            }
        }
        sb.append("<|user|>\n")
        sb.append(userMessage.trim())
        sb.append("<|end|>\n")
        sb.append("<|assistant|>\n")
        return sb.toString()
    }

    // ----------------------------------------------------------------------
    // Mistral Instruct v0.1/v0.2/v0.3
    // ----------------------------------------------------------------------
    fun mistralInstruct(systemPrompt: String, userMessage: String, history: List<ChatMessage> = emptyList()): String {
        val sb = StringBuilder()
        // Mistral uses [INST] ... [/INST] with system prompt embedded in first user
        var firstUser = true
        for (msg in history) {
            when (msg.role) {
                ChatRole.USER -> {
                    sb.append("[INST] ")
                    if (firstUser && systemPrompt.isNotBlank()) {
                        sb.append("<<SYS>>\n").append(systemPrompt.trim()).append("\n<</SYS>>\n\n")
                        firstUser = false
                    }
                    sb.append(msg.content.trim())
                    sb.append(" [/INST]")
                }
                ChatRole.ASSISTANT -> {
                    sb.append(" ")
                    sb.append(msg.content.trim())
                    sb.append(" </s>")
                }
                ChatRole.SYSTEM -> { /* skip */ }
            }
        }
        sb.append("[INST] ")
        if (firstUser && systemPrompt.isNotBlank()) {
            sb.append("<<SYS>>\n").append(systemPrompt.trim()).append("\n<</SYS>>\n\n")
        }
        sb.append(userMessage.trim())
        sb.append(" [/INST]")
        return sb.toString()
    }

    // ----------------------------------------------------------------------
    // Generic ChatML (OpenAI compatible)
    // ----------------------------------------------------------------------
    fun chatML(systemPrompt: String, userMessage: String, history: List<ChatMessage> = emptyList()): String {
        val sb = StringBuilder()
        sb.append("<|im_start|>system\n")
        sb.append(systemPrompt.trim())
        sb.append("<|im_end|>\n")
        for (msg in history) {
            when (msg.role) {
                ChatRole.USER -> {
                    sb.append("<|im_start|>user\n")
                    sb.append(msg.content.trim())
                    sb.append("<|im_end|>\n")
                }
                ChatRole.ASSISTANT -> {
                    sb.append("<|im_start|>assistant\n")
                    sb.append(msg.content.trim())
                    sb.append("<|im_end|>\n")
                }
                ChatRole.SYSTEM -> { /* skip */ }
            }
        }
        sb.append("<|im_start|>user\n")
        sb.append(userMessage.trim())
        sb.append("<|im_end|>\n")
        sb.append("<|im_start|>assistant\n")
        return sb.toString()
    }

    // ----------------------------------------------------------------------
    // Dispatcher
    // ----------------------------------------------------------------------
    fun format(
        type: PromptTemplateType,
        systemPrompt: String,
        userMessage: String,
        history: List<ChatMessage> = emptyList()
    ): String = when (type) {
        PromptTemplateType.LLAMA3_INSTRUCT -> llama3Instruct(systemPrompt, userMessage, history)
        PromptTemplateType.ZEPHYR -> zephyr(systemPrompt, userMessage, history)
        PromptTemplateType.GEMMA_INSTRUCT -> gemmaInstruct(systemPrompt, userMessage, history)
        PromptTemplateType.QWEN_CHAT -> qwenChat(systemPrompt, userMessage, history)
        PromptTemplateType.PHI3 -> phi3(systemPrompt, userMessage, history)
        PromptTemplateType.MISTRAL_INSTRUCT -> mistralInstruct(systemPrompt, userMessage, history)
        PromptTemplateType.CHATML -> chatML(systemPrompt, userMessage, history)
        PromptTemplateType.CUSTOM -> llama3Instruct(systemPrompt, userMessage, history) // fallback
    }

    // ----------------------------------------------------------------------
    // Stop Sequences per Template (for llama.cpp completion)
    // ----------------------------------------------------------------------
    fun stopSequences(type: PromptTemplateType): List<String> = when (type) {
        PromptTemplateType.LLAMA3_INSTRUCT -> listOf("<|eot_id|>", "<|endoftext|>")
        PromptTemplateType.ZEPHYR -> listOf("</s>", "<|user|>")
        PromptTemplateType.GEMMA_INSTRUCT -> listOf("<end_of_turn>", "<|im_end|>")
        PromptTemplateType.QWEN_CHAT -> listOf("<|im_end|>", "<|im_start|>")
        PromptTemplateType.PHI3 -> listOf("<|end|>", "<|user|>")
        PromptTemplateType.MISTRAL_INSTRUCT -> listOf("</s>", "[INST]")
        PromptTemplateType.CHATML -> listOf("<|im_end|>", "<|im_start|>")
        PromptTemplateType.CUSTOM -> listOf("<|eot_id|>", "<|endoftext|>")
    }
}

// ========================================================================
// Chat Message Data Class
// ========================================================================

enum class ChatRole { USER, ASSISTANT, SYSTEM }

data class ChatMessage(
    val role: ChatRole,
    val content: String,
    val timestamp: Long = System.currentTimeMillis()
) {
    companion object {
        fun user(content: String) = ChatMessage(ChatRole.USER, content)
        fun assistant(content: String) = ChatMessage(ChatRole.ASSISTANT, content)
        fun system(content: String) = ChatMessage(ChatRole.SYSTEM, content)
    }
}