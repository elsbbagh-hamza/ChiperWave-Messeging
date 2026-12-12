package com.example.data

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "AiComposerRepo"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

enum class MessageTone(val label: String, val instruction: String) {
    CASUAL("Casual", "natural, warm, conversational everyday text message"),
    WITTY("Witty", "playful, clever, light-hearted with subtle charm"),
    WARM("Heartfelt", "warm, affectionate, sincere and thoughtful"),
    PROFESSIONAL("Crisp Pro", "clear, polite, concise and executive-ready"),
    POETIC("Poetic", "expressive, vivid, atmospheric and memorable"),
    ULTRA_SHORT("Punchy", "brief 1-sentence text message under 18 words")
}

class AiComposerRepository {

    private fun createComposerModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = content {
                text(
                    "You are CipherWave's private message crafting assistant. " +
                        "Write ready-to-send text messages for the user. " +
                        "Output ONLY the message text itself—no quotes, no explanations, no markdown wrappers."
                )
            },
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryComposerModel by lazy {
        createComposerModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackComposerModel by lazy {
        createComposerModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    private val smartReplySchema = Schema.obj(
        properties = mapOf(
            "replies" to Schema.array(
                items = Schema.string(description = "A concise natural reply under 14 words"),
                description = "Three distinct suggested replies"
            )
        )
    )

    private fun smartReplyConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = smartReplySchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryReplyModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = smartReplyConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackReplyModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = smartReplyConfig(ThinkingLevel.MINIMAL)
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    fun composeMessageStream(
        promptText: String,
        tone: MessageTone,
        recentContext: List<String> = emptyList()
    ): Flow<String> = flow {
        val contextSection = if (recentContext.isNotEmpty()) {
            "\nRecent conversation context:\n${recentContext.takeLast(4).joinToString("\n")}"
        } else ""
        val fullPrompt = "Tone: ${tone.label} (${tone.instruction})." +
            "$contextSection\nWrite or rewrite this message: $promptText"

        val finalResult = runWithFallback(primaryComposerModel, fallbackComposerModel) { model ->
            val accumulated = StringBuilder()
            model.generateContentStream(fullPrompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    emit(accumulated.toString())
                }
            }
            accumulated.toString()
        }
        if (finalResult.isBlank()) {
            throw IllegalStateException("AI returned an empty message.")
        }
    }

    suspend fun generateSmartReplies(recentMessages: List<String>): List<String> {
        val contextLines = recentMessages.takeLast(5).joinToString("\n")
        val prompt = "Based on these recent encrypted messages, suggest 3 short, natural replies:\n$contextLines"
        val jsonString = runWithFallback(primaryReplyModel, fallbackReplyModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }
        if (jsonString.isBlank()) return emptyList()
        val json = JSONObject(jsonString)
        val arr = json.optJSONArray("replies") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { idx ->
            arr.optString(idx).takeIf { it.isNotBlank() }
        }.take(3)
    }
}
