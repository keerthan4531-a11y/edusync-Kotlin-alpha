package com.edusync.core.model

enum class Stage1Difficulty(val label: String, val readingSeconds: Int) {
    EASY("Easy", 80),
    MEDIUM("Medium", 60),
    HARD("Hard", 30)
}

data class Stage1McqQuestion(
    val id: String,
    val question: String,
    val options: List<String>,
    val correctIndex: Int
)

data class ReadingChallenge(
    val id: String,
    val title: String,
    val passage: String,
    val difficulty: Stage1Difficulty,
    val questions: List<Stage1McqQuestion>
)

data class ListeningGapItem(
    val id: String,
    val sentenceWithBlank: String,
    val audioScript: String,
    val missingWord: String
)

data class ListeningDirectionItem(
    val id: String,
    val audioScript: String,
    val expectedMoves: List<String> // e.g. ["UP", "RIGHT", "UP"]
)

data class ListeningToneItem(
    val id: String,
    val audioScript: String,
    val speakerContext: String,
    val options: List<String>,
    val correctIndex: Int
)

data class WritingOutPrompt(
    val id: String,
    val original: String,
    val bannedWords: List<String>,
    val hints: Map<String, List<String>>
)

data class VocabWord(
    val id: String,
    val word: String,
    val meaning: String,
    val tamil: String,
    val example: String,
    val notes: String = "",
    val category: String = "Daily",
    val seen: Int = 0,
    val correct: Int = 0,
    val flagged: Boolean = false
)

data class Stage1ChatMessage(
    val id: String,
    val isUser: Boolean,
    val content: String,
    val timeLabel: String
)
