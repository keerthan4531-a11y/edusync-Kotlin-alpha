package com.edusync.core.data

import com.edusync.core.data.remote.EduSyncApiClient
import com.edusync.core.data.remote.RemoteStage1Challenge
import com.edusync.core.data.remote.Stage1RemoteApi
import com.edusync.core.model.ListeningDirectionItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.edusync.core.model.ListeningGapItem
import com.edusync.core.model.ListeningToneItem
import com.edusync.core.model.ReadingChallenge
import com.edusync.core.model.Stage1ChatMessage
import com.edusync.core.model.Stage1Difficulty
import com.edusync.core.model.Stage1McqQuestion
import com.edusync.core.model.VocabWord
import com.edusync.core.model.WritingOutPrompt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object Stage1Repository {

    fun readingChallengeFor(difficulty: Stage1Difficulty): ReadingChallenge = when (difficulty) {
        Stage1Difficulty.EASY -> ReadingChallenge(
            id = "read-easy",
            title = "The Power of Daily Habits",
            passage = "Small daily habits compound over time. Reading for fifteen minutes every morning improves vocabulary, focus, and critical thinking without overwhelming your schedule.",
            difficulty = difficulty,
            questions = listOf(
                Stage1McqQuestion("q1", "How long should you read each morning according to the passage?", listOf("5 minutes", "15 minutes", "60 minutes", "2 hours"), 1),
                Stage1McqQuestion("q2", "What do small daily habits do over time?", listOf("Fade away", "Compound", "Cause stress", "Stop working"), 1)
            )
        )
        Stage1Difficulty.MEDIUM -> ReadingChallenge(
            id = "read-med",
            title = "Asynchronous Team Collaboration",
            passage = "Modern engineering teams often work across multiple time zones. Clear written documentation, concise pull request descriptions, and structured status updates reduce unnecessary meetings and keep projects moving.",
            difficulty = difficulty,
            questions = listOf(
                Stage1McqQuestion("q1", "What reduces unnecessary meetings in distributed teams?", listOf("More calls", "Clear written documentation", "Longer emails", "Late-night chats"), 1),
                Stage1McqQuestion("q2", "Why do modern teams rely on async workflows?", listOf("They work across time zones", "They dislike coding", "They have no internet", "They avoid reviews"), 0)
            )
        )
        Stage1Difficulty.HARD -> ReadingChallenge(
            id = "read-hard",
            title = "Cognitive Load in Technical Communication",
            passage = "When presenting complex architectural trade-offs to stakeholders, minimizing extraneous cognitive load is essential. Leading with the decision and supporting it with measurable latency or cost metrics ensures rapid alignment.",
            difficulty = difficulty,
            questions = listOf(
                Stage1McqQuestion("q1", "What should you lead with when presenting architectural trade-offs?", listOf("Raw logs", "The decision", "Unrelated history", "Code snippets"), 1),
                Stage1McqQuestion("q2", "What supports alignment best?", listOf("Vague adjectives", "Measurable metrics", "Longer slides", "Technical jargon"), 1)
            )
        )
    }

    val listeningMcqScript = "Welcome to the EduSync campus tech briefing. Today's workshop on Mobile Architecture starts at 2 PM in Auditorium B. Please bring your laptops with Android Studio pre-installed."
    val listeningMcqQuestions = listOf(
        Stage1McqQuestion("lq1", "What time does the workshop start?", listOf("10 AM", "2 PM", "4 PM", "6 PM"), 1),
        Stage1McqQuestion("lq2", "Where is the workshop held?", listOf("Lab 1", "Library", "Auditorium B", "Cafeteria"), 2)
    )

    val listeningGapItems = listOf(
        ListeningGapItem("g1", "Clear communication builds _____ in engineering teams.", "Clear communication builds trust in engineering teams.", "trust"),
        ListeningGapItem("g2", "Always test your edge cases before _____ your code.", "Always test your edge cases before deploying your code.", "deploying"),
        ListeningGapItem("g3", "Consistent daily practice improves spoken _____ rapidly.", "Consistent daily practice improves spoken fluency rapidly.", "fluency"),
        ListeningGapItem("g4", "Please summarize the key _____ before ending the meeting.", "Please summarize the key takeaways before ending the meeting.", "takeaways")
    )

    val listeningDirections = listOf(
        ListeningDirectionItem(
            "d1",
            "Move one step North, then turn East, and finally move one step North to reach the Science Block.",
            listOf("UP", "RIGHT", "UP")
        ),
        ListeningDirectionItem(
            "d2",
            "Start at the main gate, walk East, then head South, and turn West to enter the Central Library.",
            listOf("RIGHT", "DOWN", "LEFT")
        ),
        ListeningDirectionItem(
            "d3",
            "Go two steps North, then move East, and go one step South to reach the Innovation Lab.",
            listOf("UP", "UP", "RIGHT", "DOWN")
        )
    )

    val listeningTones = listOf(
        ListeningToneItem(
            "t1",
            "I appreciate you flagging this bug early—let's pair up after standup and get a clean fix shipped before the release.",
            "Team Lead replying to a junior developer",
            listOf("Sarcastic & angry", "Supportive & collaborative", "Indifferent", "Confused"),
            1
        ),
        ListeningToneItem(
            "t2",
            "We need to finalize the API contract by five today, or the mobile build will miss tomorrow's QA window.",
            "Project Manager during afternoon sync",
            listOf("Casual & joking", "Urgent & direct", "Apologetic", "Uncertain"),
            1
        ),
        ListeningToneItem(
            "t3",
            "Could you walk me through why this caching layer was chosen over a simple in-memory map?",
            "Senior Architect during design review",
            listOf("Hostile & dismissive", "Curious & analytical", "Exhausted", "Overly excited"),
            1
        )
    )

    val writingInPrompts = listOf(
        "Write a concise 3-sentence status update explaining a bug you fixed and what you will test next.",
        "Describe a technical challenge you overcame recently and what you learned from it."
    )

    val writingAboutScenarios = listOf(
        "Scenario: Two teammates disagree on using REST vs GraphQL for a mobile app. Write a balanced recommendation.",
        "Scenario: A client asks for a last-minute feature 2 hours before demo. Draft a polite, realistic response."
    )

    val writingOutPrompts = listOf(
        WritingOutPrompt(
            "wo1",
            "The weather was very good and I felt happy.",
            listOf("good", "happy", "very"),
            mapOf(
                "good" to listOf("splendid", "pleasant", "delightful"),
                "happy" to listOf("thrilled", "joyful", "elated"),
                "very" to listOf("incredibly", "exceptionally")
            )
        ),
        WritingOutPrompt(
            "wo2",
            "The app UI was nice but the loading speed was bad.",
            listOf("nice", "bad"),
            mapOf(
                "nice" to listOf("polished", "intuitive", "refined"),
                "bad" to listOf("sluggish", "subpar", "unresponsive")
            )
        ),
        WritingOutPrompt(
            "wo3",
            "She was very tired after the big presentation, so she made a small summary.",
            listOf("very", "big", "small"),
            mapOf(
                "very" to listOf("extremely", "utterly"),
                "big" to listOf("major", "pivotal", "extensive"),
                "small" to listOf("concise", "brief", "compact")
            )
        )
    )

    val speakingSentences = listOf(
        "Clear communication is the bridge between confusion and clarity.",
        "Artificial intelligence is transforming the educational landscape globally.",
        "Consistent practice turns complex technical concepts into second nature."
    )

    private val _vocabWords = MutableStateFlow(
        listOf(
            VocabWord("v1", "Concise", "Giving a lot of information clearly in a few words", "சுருக்கமான", "Keep your commit messages concise and clear.", category = "Professional", seen = 2, correct = 2, flagged = false),
            VocabWord("v2", "Resilient", "Able to recover quickly from difficulties", "மீள்திறன் கொண்ட", "Build resilient offline-first mobile apps.", category = "Engineering", seen = 1, correct = 0, flagged = true),
            VocabWord("v3", "Articulate", "Having the ability to speak fluently and coherently", "தெளிவாகப் பேசும்", "She gave an articulate system design presentation.", category = "Communication", seen = 3, correct = 3, flagged = false),
            VocabWord("v4", "Mitigate", "Make less severe, serious, or painful", "குறைக்க", "Automated tests mitigate regression risks.", category = "Engineering", seen = 1, correct = 1, flagged = false)
        )
    )
    val vocabWords: StateFlow<List<VocabWord>> = _vocabWords.asStateFlow()

    private val _chatMessages = MutableStateFlow(
        listOf(
            Stage1ChatMessage(
                id = "welcome",
                isUser = false,
                content = "Hey! I'm your personal English Teacher. Chat with me in English to practice grammar, vocabulary, or conversation!",
                timeLabel = "Now"
            )
        )
    )
    val chatMessages: StateFlow<List<Stage1ChatMessage>> = _chatMessages.asStateFlow()

    private var saveStore: ((String) -> Unit)? = null

    @Synchronized
    fun attachStore(load: () -> String?, save: (String) -> Unit) {
        saveStore = save
        val raw = runCatching { load() }.getOrNull()
        if (!raw.isNullOrBlank()) {
            restoreState(raw)
        }
    }

    fun addWord(word: String, meaning: String, tamil: String, example: String, notes: String = "") {
        val newWord = VocabWord(
            id = "v-${System.currentTimeMillis()}",
            word = word.trim(),
            meaning = meaning.trim(),
            tamil = tamil.trim().ifEmpty { "-" },
            example = example.trim().ifEmpty { "Used in daily conversation." },
            notes = notes.trim()
        )
        _vocabWords.value = listOf(newWord) + _vocabWords.value
        persist()
    }

    fun editWord(id: String, word: String, meaning: String, tamil: String, example: String, notes: String) {
        _vocabWords.value = _vocabWords.value.map { w ->
            if (w.id == id) {
                w.copy(
                    word = word.trim(),
                    meaning = meaning.trim(),
                    tamil = tamil.trim().ifEmpty { "-" },
                    example = example.trim(),
                    notes = notes.trim()
                )
            } else w
        }
        persist()
    }

    private val _remoteChallenges = MutableStateFlow<List<RemoteStage1Challenge>>(emptyList())
    val remoteChallenges: StateFlow<List<RemoteStage1Challenge>> = _remoteChallenges.asStateFlow()

    suspend fun syncFromBackend() {
        if (!EduSyncApiClient.hasToken()) return
        Stage1RemoteApi.fetchChallenges().onSuccess { list ->
            _remoteChallenges.value = list
        }
        Stage1RemoteApi.fetchVocab().onSuccess { remoteWords ->
            if (remoteWords.isNotEmpty()) {
                val masteryByWord = remoteWords.associateBy { it.word.lowercase() }
                _vocabWords.value = _vocabWords.value.map { local ->
                    val r = masteryByWord[local.word.lowercase()]
                    if (r != null) local.copy(seen = maxOf(local.seen, r.masteryLevel), correct = maxOf(local.correct, r.masteryLevel)) else local
                }
                persist()
            }
        }
    }

    suspend fun submitChallengeToBackend(
        challengeId: String,
        kind: String,
        answer: String,
        selectedIndex: Int? = null
    ) {
        if (!EduSyncApiClient.hasToken()) return
        Stage1RemoteApi.submitChallenge(challengeId, kind, answer, selectedIndex).onSuccess { res ->
            if (res.xpAwarded > 0) {
                SessionRepository.restoreRemoteSessionIfPresent()
            }
        }
    }

    fun recordStage1Completion(difficulty: Stage1Difficulty, xp: Int, coins: Int) {
        SessionRepository.awardXpAndCoins(xp, coins)
        val challengeKey = when (difficulty) {
            Stage1Difficulty.EASY -> "easy"
            Stage1Difficulty.MEDIUM -> "medium"
            Stage1Difficulty.HARD -> "hard"
        }
        StudentRepository.completeDailyChallenge(challengeKey)
        if (EduSyncApiClient.hasToken()) {
            val remoteId = when (difficulty) {
                Stage1Difficulty.EASY -> "read-easy"
                Stage1Difficulty.MEDIUM -> "read-med"
                Stage1Difficulty.HARD -> "read-hard"
            }
            CoroutineScope(Dispatchers.IO).launch {
                submitChallengeToBackend(remoteId, "reading", difficulty.name.lowercase(), null)
            }
        }
    }

    fun deleteWord(id: String) {
        _vocabWords.value = _vocabWords.value.filterNot { it.id == id }
        persist()
    }

    fun updateWordMastery(id: String, flagged: Boolean? = null, correctIncrement: Boolean? = null) {
        var matchedWord: String? = null
        _vocabWords.value = _vocabWords.value.map { w ->
            if (w.id == id) {
                matchedWord = w.word
                w.copy(
                    flagged = flagged ?: w.flagged,
                    seen = if (correctIncrement != null) w.seen + 1 else w.seen,
                    correct = if (correctIncrement == true) w.correct + 1 else w.correct
                )
            } else w
        }
        persist()
        val wName = matchedWord
        if (correctIncrement != null && wName != null && EduSyncApiClient.hasToken()) {
            CoroutineScope(Dispatchers.IO).launch {
                Stage1RemoteApi.updateVocab(wName, correctIncrement)
            }
        }
    }

    fun appendChatMessage(isUser: Boolean, content: String): String {
        val msgId = "msg-${System.currentTimeMillis()}-${if (isUser) "u" else "ai"}"
        _chatMessages.value = _chatMessages.value + Stage1ChatMessage(
            id = msgId,
            isUser = isUser,
            content = content,
            timeLabel = "Just now"
        )
        persist()
        return msgId
    }

    fun updateChatMessage(id: String, newContent: String) {
        _chatMessages.value = _chatMessages.value.map { msg ->
            if (msg.id == id) msg.copy(content = newContent) else msg
        }
        persist()
    }

    fun clearChat() {
        _chatMessages.value = listOf(
            Stage1ChatMessage(
                id = "welcome-${System.currentTimeMillis()}",
                isUser = false,
                content = "Fresh session started! Ask me anything in English and I will help you improve.",
                timeLabel = "Now"
            )
        )
        persist()
    }

    private fun persist() {
        saveStore?.let { save -> runCatching { save(serializeState()) } }
    }

    internal fun serializeState(): String = buildString {
        _vocabWords.value.forEach { w ->
            appendLine(
                PersistenceCodec.joinFields(
                    "VW", w.id, w.word, w.meaning, w.tamil, w.example, w.notes,
                    w.category, w.seen, w.correct, w.flagged
                )
            )
        }
        _chatMessages.value.forEach { m ->
            appendLine(PersistenceCodec.joinFields("CM", m.id, m.isUser, m.content, m.timeLabel))
        }
    }

    internal fun restoreState(raw: String) {
        val words = mutableListOf<VocabWord>()
        val msgs = mutableListOf<Stage1ChatMessage>()
        raw.lineSequence().filter { it.isNotBlank() }.forEach { line ->
            runCatching {
                val p = PersistenceCodec.splitFields(line)
                when (p.firstOrNull()) {
                    "VW" -> if (p.size >= 11) {
                        words += VocabWord(
                            id = p[1], word = p[2], meaning = p[3], tamil = p[4],
                            example = p[5], notes = p[6], category = p[7],
                            seen = p[8].toInt(), correct = p[9].toInt(), flagged = p[10].toBoolean()
                        )
                    }
                    "CM" -> if (p.size >= 5) {
                        msgs += Stage1ChatMessage(p[1], p[2].toBoolean(), p[3], p[4])
                    }
                }
            }
        }
        if (words.isNotEmpty()) _vocabWords.value = words
        if (msgs.isNotEmpty()) _chatMessages.value = msgs
    }
}
