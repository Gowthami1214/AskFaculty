package com.example.askfaculty.data.remote

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Invokes the authenticated, rate-limited `aiAssist` Firebase Cloud Function
 * so no AI provider API keys are bundled in the Android APK.
 */
@Singleton
class AiDataSource @Inject constructor(
    private val auth: FirebaseAuth,
    private val functions: FirebaseFunctions,
) {

    companion object {
        private const val MAX_INPUT_LENGTH = 3000
    }

    suspend fun getSuggestedResponse(question: String, context: String): Result<String> = runCatching {
        callAiFunction(
            mode = "suggest_response",
            text = question,
            context = context,
        )
    }

    suspend fun getQuestionSummary(question: String): Result<String> = runCatching {
        callAiFunction(
            mode = "summarize",
            text = question,
            context = "",
        )
    }

    suspend fun getSimilarDoubts(topic: String, facultyId: String): Result<Int> = runCatching {
        0
    }

    suspend fun explainConcept(topic: String, context: String): Result<String> = runCatching {
        callAiFunction(
            mode = "explain",
            text = topic,
            context = context,
        )
    }

    suspend fun rephraseQuestion(question: String): Result<String> = runCatching {
        callAiFunction(
            mode = "rephrase",
            text = question,
            context = "",
        )
    }

    suspend fun generateStudyNotes(subject: String, topic: String): Result<String> = runCatching {
        callAiFunction(
            mode = "study_notes",
            text = topic,
            context = subject,
        )
    }

    suspend fun generatePracticeQuestions(subject: String, topic: String): Result<List<String>> = runCatching {
        val raw = callAiFunction(
            mode = "practice_questions",
            text = topic,
            context = subject,
        )
        raw.lines()
            .map { it.trim().removePrefix("-").removePrefix("•").trim() }
            .filter { it.isNotBlank() }
    }

    private suspend fun callAiFunction(
        mode: String,
        text: String,
        context: String,
    ): String {
        if (auth.currentUser == null) {
            throw SecurityException("Authentication required to use AI assistance.")
        }
        val trimmed = text.trim()
        require(trimmed.isNotEmpty()) { "Input text must not be empty." }
        require(trimmed.length <= MAX_INPUT_LENGTH) {
            "Input exceeds maximum length of $MAX_INPUT_LENGTH characters."
        }

        val payload = hashMapOf(
            "mode" to mode,
            "text" to trimmed,
            "context" to context.trim().take(300),
        )

        val result = functions
            .getHttpsCallable("aiAssist")
            .call(payload)
            .await()

        val data = result.getData() as? Map<*, *>
        return (data?.get("result") as? String)?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: throw Exception("Empty response from AI service.")
    }
}
