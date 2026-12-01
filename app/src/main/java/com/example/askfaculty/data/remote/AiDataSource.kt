package com.example.askfaculty.data.remote

import com.example.askfaculty.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Calls the Groq Chat Completions API for AI-powered doubt analysis,
 * faculty draft generation, and student study assistance.
 */
@Singleton
class AiDataSource @Inject constructor() {

    companion object {
        private const val GROQ_URL = "https://api.groq.com/openai/v1/chat/completions"
        private const val GROQ_MODEL = "openai/gpt-oss-120b"
    }

    suspend fun getSuggestedResponse(question: String, context: String): Result<String> = runCatching {
        callGroq(
            systemPrompt = "You are a helpful university faculty teaching assistant. Draft a clear, accurate, concise academic explanation in response to the student's doubt. Include key principles, trade-offs or steps where helpful. Output plain text only — do not use Markdown formatting such as #, *, **, _, `, ---, or - [ ].",
            userPrompt = "Subject/Topic: $context\n\nStudent Doubt:\n$question",
        )
    }

    suspend fun getQuestionSummary(question: String): Result<String> = runCatching {
        callGroq(
            systemPrompt = "You are an academic teaching assistant. Summarize the student's question in 2-3 crisp sentences highlighting the core concept and what the student is asking for. Output plain text only — no Markdown symbols like # or *.",
            userPrompt = question,
        )
    }

    suspend fun getSimilarDoubts(topic: String, facultyId: String): Result<Int> = runCatching {
        0
    }

    suspend fun explainConcept(topic: String, context: String): Result<String> = runCatching {
        callGroq(
            systemPrompt = "You are an expert university tutor. Provide a structured, clear explanation of the concept with core principles, key analytical insights, and common pitfalls. Output plain text only — do not use Markdown symbols such as #, *, **, _, `, or ---.",
            userPrompt = "Subject: $context\nTopic: $topic",
        )
    }

    suspend fun generateStudyNotes(subject: String, topic: String): Result<String> = runCatching {
        callGroq(
            systemPrompt = "You are an academic tutor. Generate concise, well-structured revision notes with essential definitions, key steps/algorithms, and exam tips. Output plain text only — do not use Markdown symbols such as #, *, **, _, `, or ---.",
            userPrompt = "Subject: $subject\nTopic: $topic",
        )
    }

    suspend fun generatePracticeQuestions(subject: String, topic: String): Result<List<String>> = runCatching {
        val raw = callGroq(
            systemPrompt = "You are an academic examiner. Generate exactly 4 conceptual/analytical practice questions for the given subject and topic. Return them as a numbered list (Q1: ..., Q2: ..., Q3: ..., Q4: ...), one per line, in plain text without Markdown symbols.",
            userPrompt = "Subject: $subject\nTopic: $topic",
        )
        raw.lines()
            .map { it.trim() }
            .filter { it.isNotBlank() }
    }

    suspend fun rephraseQuestion(question: String): Result<String> = runCatching {
        callGroq(
            systemPrompt = "Rewrite the student's draft question so it is clear, polite, well-structured, and specific for a university professor. Output only the improved question in plain text without Markdown symbols.",
            userPrompt = question,
        )
    }

    private suspend fun callGroq(systemPrompt: String, userPrompt: String): String = withContext(Dispatchers.IO) {
        val apiKey = BuildConfig.GROQ_API_KEY.trim()
        if (apiKey.isBlank()) {
            throw IllegalStateException("Groq API key is not configured.")
        }

        val payload = JSONObject().apply {
            put("model", GROQ_MODEL)
            put("temperature", 0.4)
            put("max_tokens", 2048)
            put(
                "messages",
                JSONArray().apply {
                    put(JSONObject().apply {
                        put("role", "system")
                        put("content", systemPrompt)
                    })
                    put(JSONObject().apply {
                        put("role", "user")
                        put("content", userPrompt)
                    })
                }
            )
        }

        val url = URL(GROQ_URL)
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Authorization", "Bearer $apiKey")
            doOutput = true
            connectTimeout = 15_000
            readTimeout = 25_000
        }

        conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }

        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val body = stream?.bufferedReader()?.readText().orEmpty()
        if (code !in 200..299) {
            val errMsg = runCatching {
                JSONObject(body).optJSONObject("error")?.optString("message")
            }.getOrNull()?.takeIf { it.isNotBlank() } ?: "HTTP $code"
            throw Exception("Groq API error: $errMsg")
        }

        val rawContent = JSONObject(body)
            .getJSONArray("choices")
            .getJSONObject(0)
            .getJSONObject("message")
            .getString("content")
            .trim()
        val content = stripMarkdown(rawContent)
        if (content.isBlank()) throw Exception("Empty response from Groq API")
        content
    }

    private fun stripMarkdown(text: String): String {
        return text
            .replace(Regex("(?m)^\\s{0,3}#{1,6}\\s+"), "")
            .replace(Regex("(?m)^\\s*[-*_]{3,}\\s*$"), "")
            .replace(Regex("(?m)^\\s*[-*]\\s+\\[[ xX]\\]\\s+"), "• ")
            .replace(Regex("(?m)^\\s*[-*]\\s+"), "• ")
            .replace(Regex("\\*\\*(.+?)\\*\\*"), "$1")
            .replace(Regex("__(.+?)__"), "$1")
            .replace(Regex("(?<!\\*)\\*(?!\\*)(.+?)(?<!\\*)\\*(?!\\*)"), "$1")
            .replace(Regex("```[a-zA-Z0-9]*\\n?"), "")
            .replace("`", "")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
    }
}
