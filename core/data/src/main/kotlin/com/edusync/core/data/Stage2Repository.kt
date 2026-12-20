package com.edusync.core.data

import com.edusync.core.data.remote.EduSyncApiClient
import com.edusync.core.data.remote.RemoteCodeRunHistoryItem
import com.edusync.core.data.remote.RemoteStage2CodeRunResult
import com.edusync.core.data.remote.RemoteCodingChallenge
import com.edusync.core.data.remote.ShopAndCertRemoteApi
import com.edusync.core.data.remote.Stage2RemoteApi
import com.edusync.core.model.BugChallenge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.edusync.core.model.CodePuzzleItem
import com.edusync.core.model.CodingChallenge
import com.edusync.core.model.CodingShopItem
import com.edusync.core.model.CourseModuleTopic
import com.edusync.core.model.DevPathCourse
import com.edusync.core.model.DevPathLesson
import com.edusync.core.model.LanguageCourse
import com.edusync.core.model.OutputPredictQuestion
import com.edusync.core.model.QuestMission
import com.edusync.core.model.QuestWorld
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object Stage2Repository {

    val codingChallenges = listOf(
        CodingChallenge(
            id = "two-sum",
            title = "Two Sum",
            description = "Given an array of integers nums and an integer target, return indices of the two numbers such that they add up to target.",
            difficulty = "Easy",
            languages = listOf("python", "javascript"),
            rewardXp = 100,
            rewardCoins = 50,
            initialCode = mapOf(
                "python" to "def twoSum(nums, target):\n    # Write your code here\n    pass",
                "javascript" to "function twoSum(nums, target) {\n    // Write your code here\n    return [];\n}"
            ),
            testCases = listOf("[2,7,11,15], 9" to "[0,1]", "[3,2,4], 6" to "[1,2]")
        ),
        CodingChallenge(
            id = "reverse-string",
            title = "Reverse String",
            description = "Write a function that reverses a string.",
            difficulty = "Easy",
            languages = listOf("python", "javascript"),
            rewardXp = 75,
            rewardCoins = 35,
            initialCode = mapOf(
                "python" to "def reverseString(s):\n    return s[::-1]",
                "javascript" to "function reverseString(s) {\n    return s.split('').reverse().join('');\n}"
            ),
            testCases = listOf("\"hello\"" to "olleh", "\"Hannah\"" to "hannaH")
        ),
        CodingChallenge(
            id = "factorial",
            title = "Factorial",
            description = "Write a recursive function to calculate the factorial of a positive integer n.",
            difficulty = "Medium",
            languages = listOf("python", "javascript"),
            rewardXp = 120,
            rewardCoins = 60,
            initialCode = mapOf(
                "python" to "def factorial(n):\n    # Write your code here\n    pass",
                "javascript" to "function factorial(n) {\n    return 1;\n}"
            ),
            testCases = listOf("5" to "120", "3" to "6")
        )
    )

    val questWorlds = listOf(
        QuestWorld(
            level = 1,
            id = "syntax-village",
            name = "Syntax Village",
            description = "Master basic variables, output printing, and arithmetic expressions.",
            unlocked = true,
            missions = listOf(
                QuestMission(
                    "sv-1",
                    "Welcome to Syntax Village",
                    "The mayor of Syntax Village needs a welcoming program for new villagers.",
                    "Define variable name = 'Adventurer' and print 'Welcome, Adventurer!'",
                    "name = 'Adventurer'\nprint(f'Welcome, {name}!')",
                    "python",
                    50,
                    20
                ),
                QuestMission(
                    "sv-2",
                    "Village Gold Calculator",
                    "Calculate total coins collected by villagers from 3 chests.",
                    "Create c1 = 15, c2 = 25, c3 = 40 and print their sum.",
                    "c1, c2, c3 = 15, 25, 40\nprint(c1 + c2 + c3)",
                    "python",
                    60,
                    25
                )
            )
        ),
        QuestWorld(
            level = 2,
            id = "loop-forest",
            name = "Loop Forest",
            description = "Navigate repeating patterns using for and while loops.",
            unlocked = true,
            missions = listOf(
                QuestMission(
                    "lf-1",
                    "Count the Trees",
                    "Print numbers 1 to 5 using a for loop.",
                    "Use range(1, 6) to print each tree index.",
                    "for i in range(1, 6):\n    print(i)",
                    "python",
                    75,
                    30
                )
            )
        )
    )

    val bugChallenges = listOf(
        BugChallenge(
            id = "find-max",
            title = "Find Maximum Element in Array",
            description = "Find the largest number in a list of integers.",
            difficulty = "Easy",
            buggyCode = "def find_max(arr):\n    max_val = 0\n    for i in arr:\n        if i < max_val:\n            max_val = i\n    return max_val\n\nprint(find_max([3, 7, 2, 9, 4]))",
            bugLine = 4,
            bugExplanation = "The comparison operator `if i < max_val:` is inverted! It should be `if i > max_val:`.",
            hint = "Check the comparison operator inside the for loop: `<` vs `>`.",
            expectedOutput = "9"
        ),
        BugChallenge(
            id = "count-vowels",
            title = "Count Vowels in Sentence",
            description = "Count total vowel characters in a string.",
            difficulty = "Easy",
            buggyCode = "def count_vowels(s):\n    vowels = 'aeiou'\n    count = 0\n    for char in s:\n        if char in vowels:\n            count += 2\n    return count\n\nprint(count_vowels('hello world'))",
            bugLine = 6,
            bugExplanation = "Counter increments by 2 instead of 1 (`count += 2`).",
            hint = "Check how much `count` increases per vowel.",
            expectedOutput = "3"
        )
    )

    val puzzleItems = listOf(
        CodePuzzleItem(
            id = "fib-lock",
            doorTitle = "Vault Door #1 — Fibonacci Password",
            story = "The ancient vault door requires a Fibonacci password sequence to release its magnetic lock.",
            clues = listOf(
                "Sequence starts with 0, 1",
                "Every subsequent number = sum of the previous two numbers",
                "The 10th Fibonacci number F(10) unlocks the door."
            ),
            initialCode = "def fib(n):\n    if n <= 0: return 0\n    if n == 1: return 1\n    a, b = 0, 1\n    for _ in range(2, n + 1):\n        a, b = b, a + b\n    return b\n\nprint(fib(10))",
            expectedKey = "55"
        ),
        CodePuzzleItem(
            id = "cipher-lock",
            doorTitle = "Secret Gate #2 — Caesar Shift Password",
            story = "Decipher the encrypted password 'KHOOR' shifted backwards by 3 letters.",
            clues = listOf(
                "Caesar cipher shifts each character by -3 positions.",
                "Output the decrypted uppercase word to unlock the gate."
            ),
            initialCode = "cipher = 'KHOOR'\ndecrypted = ''.join(chr(ord(c) - 3) for c in cipher)\nprint(decrypted)",
            expectedKey = "HELLO"
        )
    )

    val outputQuestions = listOf(
        OutputPredictQuestion(
            id = "oq1",
            codeSnippet = "x = [1, 2, 3]\nprint(x[::-1])",
            options = listOf("[1, 2, 3]", "[3, 2, 1]", "3", "SyntaxError"),
            correctIndex = 1,
            explanation = "`x[::-1]` reverses the list to `[3, 2, 1]`."
        ),
        OutputPredictQuestion(
            id = "oq2",
            codeSnippet = "a = '5' + '5'\nprint(int(a) * 2)",
            options = listOf("10", "55", "110", "25"),
            correctIndex = 2,
            explanation = "'5' + '5' = '55', int('55') * 2 = 110."
        ),
        OutputPredictQuestion(
            id = "oq3",
            codeSnippet = "print(type(1 / 2))",
            options = listOf("<class 'int'>", "<class 'float'>", "<class 'double'>", "0.5"),
            correctIndex = 1,
            explanation = "In Python 3, `/` always returns `<class 'float'>`."
        )
    )

    private val _courses = MutableStateFlow(
        listOf(
            LanguageCourse(
                id = "c",
                title = "C Programming Mastery",
                description = "Fundamentals of C programming — the mother of modern languages.",
                difficulty = "Beginner",
                duration = "6 weeks",
                totalCredits = 500,
                modules = listOf(
                    CourseModuleTopic("c_1", "Introduction to C", listOf("History", "Environment", "First Program"), 30),
                    CourseModuleTopic("c_2", "Variables & Data Types", listOf("Types", "Constants", "Type casting"), 40),
                    CourseModuleTopic("c_3", "Operators & Control Flow", listOf("Loops", "Switch", "Bitwise"), 50),
                    CourseModuleTopic("c_4", "Pointers & Memory", listOf("Pointer basics", "malloc/free", "Arrays"), 65)
                )
            ),
            LanguageCourse(
                id = "cpp",
                title = "C++ Object-Oriented Programming",
                description = "Master OOP concepts, Inheritance, Polymorphism, Templates & STL.",
                difficulty = "Intermediate",
                duration = "5 weeks",
                totalCredits = 600,
                modules = listOf(
                    CourseModuleTopic("cpp_1", "C++ Basics & I/O", listOf("Namespaces", "cin/cout", "References"), 35),
                    CourseModuleTopic("cpp_2", "OOP Fundamentals", listOf("Classes", "Constructors", "Encapsulation"), 45),
                    CourseModuleTopic("cpp_3", "Inheritance & Polymorphism", listOf("Virtual functions", "Override"), 60),
                    CourseModuleTopic("cpp_4", "STL Containers & Algorithms", listOf("Vector", "Map", "Sort"), 65)
                )
            ),
            LanguageCourse(
                id = "python",
                title = "Python Programming & Data Science",
                description = "Learn Python for automation, data structures, and ML workflows.",
                difficulty = "Intermediate",
                duration = "8 weeks",
                totalCredits = 800,
                modules = listOf(
                    CourseModuleTopic("py_1", "Python Basics", listOf("Variables", "Types", "Slicing"), 30),
                    CourseModuleTopic("py_2", "Control Structures & Functions", listOf("Loops", "Lambda", "Recursion"), 45),
                    CourseModuleTopic("py_3", "Data Structures", listOf("Lists", "Dicts", "Sets", "Tuples"), 55),
                    CourseModuleTopic("py_4", "Boss: Snake Charmer Engine", listOf("Grid movement", "Coordinates"), 100)
                )
            )
        )
    )
    val courses: StateFlow<List<LanguageCourse>> = _courses.asStateFlow()

    val devPaths = listOf(
        DevPathCourse(
            "python",
            "Python Developer Path",
            "From basic variables to syntax conditionals and the Snake Charmer Game boss battle.",
            listOf(
                DevPathLesson("py_1", "Intro & Variables", "Create variable y = 100 and print(y).", "y = 100\nprint(y)", "python", "Write y = 100 then print(y)."),
                DevPathLesson("py_2", "Loops (For)", "Print numbers 0, 1, 2 using range(3).", "for i in range(3):\n    print(i)", "python", "Use range(3)."),
                DevPathLesson("py_boss", "Boss: Snake Charmer Game", "Compute final (x, y) coordinates for moves 'UUURR'.", "def charm_snake(moves):\n    x, y = 0, 0\n    for m in moves:\n        if m == 'U': y += 1\n        elif m == 'D': y -= 1\n        elif m == 'R': x += 1\n        elif m == 'L': x -= 1\n    return (x, y)\nprint(charm_snake('UUURR'))", "python", "Return (x, y) tuple.", isBoss = true)
            )
        ),
        DevPathCourse(
            "c",
            "C Programming Master",
            "Pointers and memory allocations structure.",
            listOf(
                DevPathLesson("c_1", "Introduction & Hello", "Compile a basic Hello C printer.", "#include <stdio.h>\nint main() {\n    printf(\"Hello C\\n\");\n    return 0;\n}", "cpp", "Use printf."),
                DevPathLesson("c_boss", "Boss: Memory Leak Monster", "Allocate int with malloc, print 42, and call free(ptr).", "#include <stdio.h>\n#include <stdlib.h>\nint main() {\n    int* ptr = (int*)malloc(sizeof(int));\n    *ptr = 42;\n    printf(\"%d\\n\", *ptr);\n    free(ptr);\n    return 0;\n}", "cpp", "Always call free(ptr).", isBoss = true)
            )
        ),
        DevPathCourse(
            "cpp",
            "C++ Programming Path",
            "Object Oriented Programming and Class Inheritance Dragon.",
            listOf(
                DevPathLesson("cpp_1", "Intro & Classes", "Create class Greeter with greet() printing Hello C++.", "#include <iostream>\nusing namespace std;\nclass Greeter {\npublic:\n    void greet() { cout << \"Hello C++\" << endl; }\n};\nint main() { Greeter g; g.greet(); return 0; }", "cpp", "Call g.greet()."),
                DevPathLesson("cpp_boss", "Boss: Class Inheritance Dragon", "Dog inherits from Animal and overrides speak() to print Woof!.", "#include <iostream>\nusing namespace std;\nclass Animal { public: virtual void speak() { cout << \"Generic\" << endl; } };\nclass Dog : public Animal { public: void speak() override { cout << \"Woof!\" << endl; } };\nint main() { Dog d; d.speak(); return 0; }", "cpp", "Use public inheritance.", isBoss = true)
            )
        ),
        DevPathCourse(
            "web",
            "Web Developer Path",
            "HTML layouts and responsive tags.",
            listOf(
                DevPathLesson("web_1", "HTML Tags", "Output '<h1>Hello Web</h1>' to stdout.", "console.log('<h1>Hello Web</h1>');", "javascript", "Use console.log.")
            )
        )
    )

    private val _shopItems = MutableStateFlow(
        listOf(
            CodingShopItem("theme_cyberpunk", "Cyberpunk Synth Theme", "Vibrant neon-pink and violet glow border overlays.", 400, "🌆"),
            CodingShopItem("theme_dracula", "Dracula Midnight Theme", "Classic premium dark purple border accents.", 300, "🧛"),
            CodingShopItem("item_duck", "AI Debugging Duck", "Get dynamic hints on coding errors inside compiler.", 150, "🦆"),
            CodingShopItem("item_shield", "Streak Shield Guard", "Protects your coding streak if you skip a day.", 100, "🛡️")
        )
    )
    val shopItems: StateFlow<List<CodingShopItem>> = _shopItems.asStateFlow()

    private val _chestClaimed = MutableStateFlow(false)
    val chestClaimed: StateFlow<Boolean> = _chestClaimed.asStateFlow()

    private val _remoteChallenges = MutableStateFlow<List<RemoteCodingChallenge>>(emptyList())
    val remoteChallenges: StateFlow<List<RemoteCodingChallenge>> = _remoteChallenges.asStateFlow()

    private val _runHistory = MutableStateFlow<List<RemoteCodeRunHistoryItem>>(emptyList())
    val runHistory: StateFlow<List<RemoteCodeRunHistoryItem>> = _runHistory.asStateFlow()

    suspend fun syncFromBackend() {
        if (!EduSyncApiClient.hasToken()) return
        Stage2RemoteApi.fetchChallenges().onSuccess { _remoteChallenges.value = it }
        Stage2RemoteApi.fetchRunHistory().onSuccess { _runHistory.value = it }
    }

    suspend fun runCodeLive(
        language: String,
        sourceCode: String,
        stdin: String? = null,
        challengeId: String? = null
    ): Result<RemoteStage2CodeRunResult> {
        val result = Stage2RemoteApi.executeCode(language, sourceCode, stdin, challengeId)
        result.onSuccess { res ->
            Stage2RemoteApi.fetchRunHistory().onSuccess { _runHistory.value = it }
            if (res.xpAwarded > 0) {
                SessionRepository.restoreRemoteSessionIfPresent()
            }
        }
        return result
    }

    private var saveStore: ((String) -> Unit)? = null

    @Synchronized
    fun attachStore(load: () -> String?, save: (String) -> Unit) {
        saveStore = save
        val raw = runCatching { load() }.getOrNull()
        if (!raw.isNullOrBlank()) {
            restoreState(raw)
        }
    }

    fun purchaseShopItem(itemId: String): String {
        val item = _shopItems.value.find { it.id == itemId } ?: return "Item not found"
        if (item.owned) return "Already owned"
        if (!SessionRepository.spendCoins(item.cost)) return "Not enough coins (need ${item.cost})"
        _shopItems.value = _shopItems.value.map { if (it.id == itemId) it.copy(owned = true) else it }
        persist()
        if (EduSyncApiClient.hasToken()) {
            CoroutineScope(Dispatchers.IO).launch {
                ShopAndCertRemoteApi.purchaseShopItem(itemId)
                    .onSuccess { SessionRepository.restoreRemoteSessionIfPresent() }
            }
        }
        return "Purchased ${item.name}!"
    }

    fun claimWeeklyChest(): String {
        if (_chestClaimed.value) return "Weekly chest already claimed"
        val streak = SessionRepository.session.value?.currentStreak ?: 0
        if (streak < 7) return "Reach a 7-day streak to unlock (Current: ${streak}d)"
        _chestClaimed.value = true
        SessionRepository.awardXpAndCoins(100, 50)
        persist()
        return "Weekly Streak Chest Claimed! +100 XP & +50 Coins!"
    }

    fun toggleCourseModuleComplete(courseId: String, moduleId: String) {
        _courses.value = _courses.value.map { course ->
            if (course.id == courseId) {
                course.copy(
                    modules = course.modules.map { mod ->
                        if (mod.id == moduleId) {
                            val nowDone = !mod.completed
                            if (nowDone) SessionRepository.awardXpAndCoins(mod.credits, 15)
                            mod.copy(completed = nowDone)
                        } else mod
                    }
                )
            } else course
        }
        persist()
    }

    private fun persist() {
        saveStore?.let { save -> runCatching { save(serializeState()) } }
    }

    internal fun serializeState(): String = buildString {
        appendLine(PersistenceCodec.joinFields("CH", _chestClaimed.value))
        _shopItems.value.filter { it.owned }.forEach { item ->
            appendLine(PersistenceCodec.joinFields("SO", item.id))
        }
        _courses.value.forEach { c ->
            c.modules.filter { it.completed }.forEach { mod ->
                appendLine(PersistenceCodec.joinFields("CM", c.id, mod.id))
            }
        }
    }

    internal fun restoreState(raw: String) {
        var claimed = false
        val ownedIds = mutableSetOf<String>()
        val completedModules = mutableSetOf<Pair<String, String>>()
        raw.lineSequence().filter { it.isNotBlank() }.forEach { line ->
            runCatching {
                val p = PersistenceCodec.splitFields(line)
                when (p.firstOrNull()) {
                    "CH" -> if (p.size >= 2) claimed = p[1].toBoolean()
                    "SO" -> if (p.size >= 2) ownedIds += p[1]
                    "CM" -> if (p.size >= 3) completedModules += (p[1] to p[2])
                }
            }
        }
        _chestClaimed.value = claimed
        _shopItems.value = _shopItems.value.map { it.copy(owned = it.id in ownedIds) }
        _courses.value = _courses.value.map { c ->
            c.copy(modules = c.modules.map { m -> m.copy(completed = (c.id to m.id) in completedModules) })
        }
    }
}
