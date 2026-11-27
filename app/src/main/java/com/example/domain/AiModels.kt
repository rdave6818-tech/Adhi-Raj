package com.example.domain

import android.graphics.Bitmap

enum class CognitiveMode(
    val displayName: String,
    val badge: String,
    val description: String,
    val systemHint: String
) {
    CORE(
        displayName = "Aether Core",
        badge = "All-Purpose",
        description = "Balanced intelligence for daily questions, writing, and synthesis",
        systemHint = "Provide clear, structured, actionable answers with concise markdown formatting."
    ),
    ARCHITECT(
        displayName = "Code Architect",
        badge = "Engineering",
        description = "System design, clean Kotlin/Python/TS implementations, and debugging",
        systemHint = "Focus on clean architecture, edge cases, and copy-ready fenced code blocks."
    ),
    STRATEGIST(
        displayName = "Deep Strategist",
        badge = "Reasoning",
        description = "First-principles analysis, trade-offs, and multi-step decision trees",
        systemHint = "Deconstruct assumptions, evaluate trade-offs, and show step-by-step reasoning."
    ),
    CREATIVE(
        displayName = "Creative Studio",
        badge = "Ideation",
        description = "Storytelling, product naming, copywriting, and divergent brainstorming",
        systemHint = "Offer distinctive angles, vivid voice options, and structured variations."
    ),
    VISION(
        displayName = "Vision Analyst",
        badge = "Multimodal",
        description = "Inspect attached images, diagrams, UI screenshots, and visual notes",
        systemHint = "Analyze visual structure, hierarchy, and actionable details from images."
    )
}

enum class ReasoningDepth(
    val label: String,
    val latencyNote: String,
    val modelId: String
) {
    INSTANT("Fast", "gemini-3.5-flash-lite", "gemini-3.5-flash-lite"),
    BALANCED("Balanced", "gemini-3.8-flash", "gemini-3.8-flash"),
    DEEP_THINK("Deep Reason", "gemini-4-argon", "gemini-4-argon")
}

enum class ThemePreference(val label: String) {
    DARK("Obsidian Dark"),
    LIGHT("Daylight Light"),
    SYSTEM("System Default")
}

enum class ImageAspectOption(val label: String) {
    SQUARE("1:1"),
    LANDSCAPE("16:9"),
    PORTRAIT("9:16"),
    CLASSIC("4:3")
}

data class PromptTool(
    val id: String,
    val title: String,
    val subtitle: String,
    val mode: CognitiveMode,
    val depth: ReasoningDepth,
    val starterPrompt: String
)

data class AiGenerationRequest(
    val prompt: String,
    val mode: CognitiveMode,
    val depth: ReasoningDepth,
    val personaName: String,
    val personaSystemPrompt: String,
    val imageUri: String? = null,
    val useSearchGrounding: Boolean = false,
    val conversationHistory: List<Pair<String, String>> = emptyList()
)

data class AiStreamEvent(
    val thinkingText: String = "",
    val answerText: String = "",
    val followUps: List<String> = emptyList(),
    val groundingSources: List<String> = emptyList(),
    val isComplete: Boolean = false
)

data class VoiceTurnResult(
    val userTranscript: String,
    val assistantReply: String
)

data class GroundedPlacesResult(
    val summaryMarkdown: String,
    val places: List<PlaceRecommendation>,
    val sources: List<String>
)

data class PlaceRecommendation(
    val name: String,
    val category: String,
    val highlight: String,
    val mapQuery: String
)

data class GeneratedImageResult(
    val bitmap: Bitmap,
    val prompt: String
)

object BuiltInPromptTools {
    val tools: List<PromptTool> = listOf(
        PromptTool(
            id = "arch_review",
            title = "Architecture Blueprint",
            subtitle = "Design scalable mobile or backend modules with trade-offs",
            mode = CognitiveMode.ARCHITECT,
            depth = ReasoningDepth.DEEP_THINK,
            starterPrompt = "Design a resilient offline-first sync architecture for an Android app. Include data flow, conflict resolution, and Kotlin interfaces."
        ),
        PromptTool(
            id = "decision_matrix",
            title = "Decision Matrix",
            subtitle = "Compare competing choices with weighted criteria & risks",
            mode = CognitiveMode.STRATEGIST,
            depth = ReasoningDepth.DEEP_THINK,
            starterPrompt = "Build a weighted decision matrix comparing building a native Kotlin app vs cross-platform for a hardware-heavy product."
        ),
        PromptTool(
            id = "feynman_tutor",
            title = "Feynman Deep Tutor",
            subtitle = "Master complex topics from intuition up to technical depth",
            mode = CognitiveMode.CORE,
            depth = ReasoningDepth.BALANCED,
            starterPrompt = "Explain how transformer attention mechanisms work using an intuitive analogy first, then walk through queries, keys, and values."
        ),
        PromptTool(
            id = "creative_launch",
            title = "Product Launch Studio",
            subtitle = "Generate positioning angles, taglines, and launch narrative",
            mode = CognitiveMode.CREATIVE,
            depth = ReasoningDepth.BALANCED,
            starterPrompt = "Craft 3 distinct positioning angles and launch headlines for a next-generation personal AI workspace app."
        ),
        PromptTool(
            id = "ui_critique",
            title = "Visual & UI Critique",
            subtitle = "Attach a screenshot or photo for layout, hierarchy & polish review",
            mode = CognitiveMode.VISION,
            depth = ReasoningDepth.BALANCED,
            starterPrompt = "Review the visual hierarchy, spacing, contrast, and usability of the attached screen and suggest concrete improvements."
        ),
        PromptTool(
            id = "code_refactor",
            title = "Code Refactor & Audit",
            subtitle = "Spot concurrency bugs, state leaks, and simplify logic",
            mode = CognitiveMode.ARCHITECT,
            depth = ReasoningDepth.BALANCED,
            starterPrompt = "Audit a Kotlin Coroutine + StateFlow pattern for cancellation safety, memory leaks, and cleaner error handling."
        )
    )
}
