package com.edusync.feature.stage1.common

import com.edusync.core.ai.AiServiceLocator
import com.edusync.core.data.Stage1Repository
import com.edusync.core.model.AiFeature
import com.edusync.core.model.AiRequest
import com.edusync.core.model.ReadingChallenge
import com.edusync.core.model.Stage1Difficulty
import com.edusync.core.model.Stage1McqQuestion
import com.edusync.core.model.UserRole
import org.json.JSONObject

/**
 * Stage 1 AI Harness ported from EduSync alpha (`es-engine` + `ai-evaluation-service`):
 * - Generates fresh Reading, Listening, Writing & Speaking exercises via AI
 * - Evaluates student answers & explains mistakes + how to fix them in BOTH English and Tamil (தமிழ்)
 */
object Stage1AiHarness {

    const val CHAT_SYSTEM_PROMPT =
        "You are a friendly, encouraging personal AI English Teacher on EduSync for Tamil-speaking students. " +
        "Converse naturally in clear English (2-4 sentences). " +
        "If the student makes ANY grammar, tense, preposition, or spelling mistake, gently show the corrected sentence AND add a short 'தமிழ்:' line explaining the mistake and how to fix it in simple Tamil."

    private val READING_TOPICS = listOf(
        "a thrilling adventure in a magical forest",
        "how solar panels generate clean electricity",
        "a journey to the planet Mars",
        "the daily routine of a marine biologist",
        "a story about finding a lost treasure",
        "how teamwork helps win a championship"
    )

    private val LISTENING_TOPICS = listOf(
        "traveling to a new city by train",
        "preparing for a college tech fest",
        "ordering food at a busy cafe",
        "daily morning habits and productivity",
        "planning a weekend hiking trip"
    )

    private val WRITING_TOPICS = listOf(
        "your favorite memory from school or college",
        "a skill you want to master this year and why",
        "how technology has changed student life",
        "a time you solved a difficult problem",
        "your dream career and first steps toward it"
    )

    private val SPEAKING_TOPICS = listOf(
        "the importance of daily communication practice",
        "how artificial intelligence helps students learn faster",
        "describing your favorite hobby or weekend routine",
        "teamwork and leadership in college projects"
    )

    suspend fun generateReadingChallenge(difficulty: Stage1Difficulty): ReadingChallenge {
        val fallback = Stage1Repository.readingChallengeFor(difficulty)
        val topic = READING_TOPICS.random()
        val systemPrompt = """
            You are an English teacher generating a reading comprehension exercise.
            CRITICAL: Return ONLY a raw valid JSON object (no markdown fences, no extra text):
            {
              "title": "Short Title",
              "passage": "4-5 clear sentences...",
              "questions": [
                {"id": 1, "question": "Q1?", "options": ["A", "B", "C", "D"], "correctIndex": 0},
                {"id": 2, "question": "Q2?", "options": ["A", "B", "C", "D"], "correctIndex": 1},
                {"id": 3, "question": "Q3?", "options": ["A", "B", "C", "D"], "correctIndex": 2}
              ]
            }
        """.trimIndent()
        val userPrompt = "Generate a ${difficulty.label} difficulty reading passage (4-5 sentences) about $topic with a title and 3 MCQs (4 options each, correctIndex 0-3). Seed: ${System.currentTimeMillis()}"

        val res = AiServiceLocator.gateway.generate(
            AiRequest("stage-1", AiFeature.CHAT, UserRole.STUDENT, userPrompt, systemContext = systemPrompt)
        )
        if (!res.isConfigured) return fallback

        return try {
            val json = extractJsonObject(res.message) ?: return fallback
            val title = json.optString("title").takeIf { it.isNotBlank() } ?: fallback.title
            val passage = json.optString("passage").takeIf { it.length > 30 } ?: return fallback
            val arr = json.optJSONArray("questions") ?: return fallback
            val qs = mutableListOf<Stage1McqQuestion>()
            for (i in 0 until arr.length()) {
                val qObj = arr.optJSONObject(i) ?: continue
                val optsArr = qObj.optJSONArray("options") ?: continue
                val opts = (0 until optsArr.length()).map { optsArr.optString(it) }.filter { it.isNotBlank() }
                if (opts.size < 2) continue
                val correct = qObj.optInt("correctIndex", 0).coerceIn(0, opts.size - 1)
                qs.add(
                    Stage1McqQuestion(
                        id = "ai_r_${i + 1}",
                        question = qObj.optString("question"),
                        options = opts,
                        correctIndex = correct
                    )
                )
            }
            if (qs.size >= 2) ReadingChallenge("ai_${System.currentTimeMillis()}", title, passage, difficulty, qs) else fallback
        } catch (_: Exception) {
            fallback
        }
    }

    suspend fun generateListeningMcq(difficulty: Stage1Difficulty): Pair<String, List<Stage1McqQuestion>> {
        val fallback = Stage1Repository.listeningMcqScript to Stage1Repository.listeningMcqQuestions
        val topic = LISTENING_TOPICS.random()
        val systemPrompt = """
            You are an English teacher creating a listening comprehension quiz.
            CRITICAL: Return ONLY a raw valid JSON object (no markdown fences):
            {
              "content": "2-4 clear spoken sentences...",
              "questions": [
                {"id": 1, "question": "Q1?", "options": ["A", "B", "C", "D"], "correctIndex": 0},
                {"id": 2, "question": "Q2?", "options": ["A", "B", "C", "D"], "correctIndex": 1},
                {"id": 3, "question": "Q3?", "options": ["A", "B", "C", "D"], "correctIndex": 2}
              ]
            }
        """.trimIndent()
        val userPrompt = "Generate a ${difficulty.label} difficulty listening script (3-4 sentences) about $topic and 3 MCQs (4 options each). Seed: ${System.currentTimeMillis()}"

        val res = AiServiceLocator.gateway.generate(
            AiRequest("stage-1", AiFeature.CHAT, UserRole.STUDENT, userPrompt, systemContext = systemPrompt)
        )
        if (!res.isConfigured) return fallback

        return try {
            val json = extractJsonObject(res.message) ?: return fallback
            val script = json.optString("content").takeIf { it.length > 20 } ?: return fallback
            val arr = json.optJSONArray("questions") ?: return fallback
            val qs = mutableListOf<Stage1McqQuestion>()
            for (i in 0 until arr.length()) {
                val qObj = arr.optJSONObject(i) ?: continue
                val optsArr = qObj.optJSONArray("options") ?: continue
                val opts = (0 until optsArr.length()).map { optsArr.optString(it) }.filter { it.isNotBlank() }
                if (opts.size < 2) continue
                qs.add(
                    Stage1McqQuestion(
                        id = "ai_l_${i + 1}",
                        question = qObj.optString("question"),
                        options = opts,
                        correctIndex = qObj.optInt("correctIndex", 0).coerceIn(0, opts.size - 1)
                    )
                )
            }
            if (qs.size >= 2) script to qs else fallback
        } catch (_: Exception) {
            fallback
        }
    }

    suspend fun generateWritingPrompt(mode: String, difficulty: Stage1Difficulty): String {
        val fallback = when (mode) {
            "about" -> Stage1Repository.writingAboutScenarios.random()
            else -> Stage1Repository.writingInPrompts.random()
        }
        val topic = WRITING_TOPICS.random()
        val systemPrompt = "You are an English teacher. Return ONLY a single clear writing prompt sentence (10-18 words) with no quotes or markdown."
        val userPrompt = if (mode == "about") {
            "Generate a vivid ${difficulty.label} visual scene description prompt for a student to describe in English, themed around $topic."
        } else {
            "Generate a ${difficulty.label} English writing prompt asking the student to write a short paragraph about $topic."
        }
        val res = AiServiceLocator.gateway.generate(
            AiRequest("stage-1", AiFeature.WRITING_GRADE, UserRole.STUDENT, userPrompt, systemContext = systemPrompt)
        )
        val cleaned = res.message.trim().trim('"', '\'', '`')
        return if (res.isConfigured && cleaned.length in 12..220 && !cleaned.startsWith("All AI")) cleaned else fallback
    }

    suspend fun generateSpeakingSentence(mode: String, difficulty: Stage1Difficulty): String {
        val fallback = Stage1Repository.speakingSentences.random()
        val topic = SPEAKING_TOPICS.random()
        val systemPrompt = "You are an English speech coach. Return ONLY a single clear English sentence or prompt (12-20 words) for speaking practice. No quotes, no markdown."
        val userPrompt = if (mode == "practice") {
            "Generate a ${difficulty.label} speaking topic asking the student to speak 2-3 sentences about $topic."
        } else {
            "Generate a single clear ${difficulty.label} English sentence (12-18 words) about $topic for pronunciation practice."
        }
        val res = AiServiceLocator.gateway.generate(
            AiRequest("stage-1", AiFeature.SPEAKING_GRADE, UserRole.STUDENT, userPrompt, systemContext = systemPrompt)
        )
        val cleaned = res.message.trim().trim('"', '\'', '`')
        return if (res.isConfigured && cleaned.length in 12..220 && !cleaned.startsWith("All AI")) cleaned else fallback
    }

    suspend fun explainMcqMistakesStream(
        moduleName: String,
        passageOrScript: String,
        questions: List<Stage1McqQuestion>,
        selectedIndices: Map<String, Int>,
        onChunk: suspend (String) -> Unit
    ): String {
        val summary = buildString {
            appendLine("Passage/Script: $passageOrScript")
            questions.forEachIndexed { idx, q ->
                val pickedIdx = selectedIndices[q.id]
                val pickedText = pickedIdx?.let { q.options.getOrNull(it) } ?: "Not answered"
                val correctText = q.options.getOrNull(q.correctIndex) ?: ""
                val status = if (pickedIdx == q.correctIndex) "CORRECT" else "WRONG"
                appendLine("Q${idx + 1}: ${q.question} | Student: $pickedText | Correct: $correctText [$status]")
            }
        }
        val systemPrompt = """
            You are an encouraging bilingual English & Tamil (தமிழ்) tutor for EduSync Stage 1 ($moduleName).
            Review the student's quiz answers:
            1. If any answer is WRONG, clearly explain WHERE the mistake is, WHY the correct option is right, and HOW to spot it next time.
            2. Provide the explanation in BOTH English and simple Tamil (தமிழ்).
            3. Do NOT use any emojis anywhere in your response.
            Keep it clean and concise:
            ### Quiz Review
            ...
        """.trimIndent()

        val res = AiServiceLocator.gateway.generateStream(
            AiRequest("stage-1", AiFeature.CHAT, UserRole.STUDENT, summary, systemContext = systemPrompt),
            onChunk = onChunk
        )
        return if (res.isConfigured) {
            res.message.trim()
        } else {
            val fallback = buildLocalMcqFallback(questions, selectedIndices)
            onChunk(fallback)
            fallback
        }
    }

    suspend fun explainMcqMistakes(
        moduleName: String,
        passageOrScript: String,
        questions: List<Stage1McqQuestion>,
        selectedIndices: Map<String, Int>
    ): String = explainMcqMistakesStream(moduleName, passageOrScript, questions, selectedIndices) {}

    suspend fun evaluateWriting(promptText: String, submissionText: String): String {
        val systemPrompt = """
            CRITICAL INSTRUCTION: Return ONLY a raw JSON object (no markdown, no code fences).
            You are an English & Tamil (தமிழ்) writing tutor evaluating a student's English paragraph.
            Identify exact grammar/spelling/tense mistakes, show how to fix them, and explain in BOTH English and Tamil.
            Exact JSON schema:
            {"score":78,"feedback":"2 sentences of English feedback.","tamilFeedback":"2 sentences in Tamil explaining performance.","grammarIssues":["Wrong -> Correct fix"],"vocabularySuggestions":["Better word suggestion"]}
        """.trimIndent()
        val userPrompt = "Prompt: \"$promptText\"\nStudent Writing: \"$submissionText\"\nEvaluate and return JSON only."

        val res = AiServiceLocator.gateway.generate(
            AiRequest("stage-1", AiFeature.WRITING_GRADE, UserRole.STUDENT, userPrompt, systemContext = systemPrompt)
        )
        if (!res.isConfigured) return res.message

        val json = extractJsonObject(res.message) ?: return res.message.trim()
        val score = json.optInt("score", 75).coerceIn(0, 100)
        val fbEn = json.optString("feedback").ifBlank { "Good effort!" }
        val fbTa = json.optString("tamilFeedback").ifBlank { "நல்ல முயற்சி! தொடர்ந்து பயிற்சி செய்யுங்கள்." }
        val issues = json.optJSONArray("grammarIssues")
        val vocab = json.optJSONArray("vocabularySuggestions")

        return buildString {
            appendLine("Score: $score / 100")
            appendLine()
            appendLine("English Feedback:")
            appendLine(fbEn)
            if (issues != null && issues.length() > 0) {
                appendLine()
                appendLine("Mistakes & How to Fix:")
                for (i in 0 until issues.length()) {
                    appendLine("• ${issues.optString(i)}")
                }
            }
            if (vocab != null && vocab.length() > 0) {
                appendLine()
                appendLine("Better Vocabulary:")
                for (i in 0 until vocab.length()) {
                    appendLine("• ${vocab.optString(i)}")
                }
            }
            appendLine()
            appendLine("தமிழ் விளக்கம்:")
            append(fbTa)
        }
    }

    suspend fun evaluateSpeaking(mode: String, targetSentence: String, spokenText: String): String {
        val systemPrompt = """
            CRITICAL INSTRUCTION: Return ONLY a raw JSON object (no markdown, no code fences).
            You are a bilingual English & Tamil (தமிழ்) speech coach.
            Compare what the student said vs the target (or topic if free-speaking), point out missed/mispronounced words or grammar errors, and explain how to fix them in BOTH English and Tamil.
            Exact JSON schema:
            {"score":80,"feedback":"2 sentences of English feedback & fix.","tamilFeedback":"2 sentences in Tamil explaining mistakes & how to fix.","mispronouncedWords":["word1"]}
        """.trimIndent()
        val userPrompt = "Mode: $mode\nTarget/Topic: \"$targetSentence\"\nStudent Said: \"$spokenText\"\nEvaluate and return JSON only."

        val res = AiServiceLocator.gateway.generate(
            AiRequest("stage-1", AiFeature.SPEAKING_GRADE, UserRole.STUDENT, userPrompt, systemContext = systemPrompt)
        )
        if (!res.isConfigured) return res.message

        val json = extractJsonObject(res.message) ?: return res.message.trim()
        val score = json.optInt("score", 75).coerceIn(0, 100)
        val fbEn = json.optString("feedback").ifBlank { "Clear effort! Keep practicing your pacing." }
        val fbTa = json.optString("tamilFeedback").ifBlank { "நன்றாகப் பேசினீர்கள்! உச்சரிப்பை இன்னும் தெளிவாக்க பயிற்சி செய்யுங்கள்." }
        val missed = json.optJSONArray("mispronouncedWords")

        return buildString {
            appendLine("AI Speech Score: $score / 100")
            appendLine()
            appendLine("English Coach:")
            appendLine(fbEn)
            if (missed != null && missed.length() > 0) {
                val words = (0 until missed.length()).map { missed.optString(it) }.filter { it.isNotBlank() }
                if (words.isNotEmpty()) {
                    appendLine()
                    appendLine("Focus Words: ${words.joinToString(", ")}")
                }
            }
            appendLine()
            appendLine("தமிழ் வழிகாட்டுதல்:")
            append(fbTa)
        }
    }

    private fun buildLocalMcqFallback(
        questions: List<Stage1McqQuestion>,
        selectedIndices: Map<String, Int>
    ): String {
        val wrong = questions.mapIndexedNotNull { idx, q ->
            if (selectedIndices[q.id] != q.correctIndex) {
                "Q${idx + 1}: Correct answer is \"${q.options.getOrNull(q.correctIndex).orEmpty()}\""
            } else null
        }
        return if (wrong.isEmpty()) {
            "English: Perfect score! All answers match the passage.\nதமிழ்: அருமை! அனைத்து கேள்விகளுக்கும் சரியான விடை அளித்துள்ளீர்கள்."
        } else {
            "English:\n${wrong.joinToString("\n")}\n\nதமிழ்:\nமேலே உள்ள சரியான பதில்களைப் படித்து மீண்டும் முயற்சி செய்யுங்கள்."
        }
    }

    private fun extractJsonObject(raw: String): JSONObject? {
        val cleaned = raw.replace("```json", "", ignoreCase = true)
            .replace("```", "")
            .trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start == -1 || end <= start) return null
        return try {
            JSONObject(cleaned.substring(start, end + 1))
        } catch (_: Exception) {
            null
        }
    }
}
