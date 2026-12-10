package com.example.uncensoredllm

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
