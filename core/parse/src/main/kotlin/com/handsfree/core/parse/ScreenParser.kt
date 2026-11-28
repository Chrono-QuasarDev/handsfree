package com.handsfree.core.parse

import com.handsfree.core.model.InputField

object ScreenParser {

    private val FAILURE_PHRASES = listOf(
        "request failed",
        "not available",
        "try again later",
        "insufficient",
        "you don't have enough",
    )

    private val CREDIT_OFFER_PHRASES = listOf(
        "advance",
        "borrow",
        "loan",
        "credit",
        "overdraft",
        "xtratime",
        "eligible",
    )

    private val WORKING_PHRASES = listOf(
        "running",
        "processing",
        "please wait",
        "loading",
    )

    fun parse(root: ParseNode, sourcePackage: String = ""): ClassifiedScreen {
        val state = TreeSummary()
        collect(root, state)

        val rawText = state.textBlocks.joinToString("\n").trim()
        if (rawText.isEmpty() && !state.hasPassword && !state.hasProgressBar && state.editText == null && state.buttons.isEmpty()) {
            return ClassifiedScreen(
                screenClass = ScreenClass.Unknown,
                title = "",
                rawText = "",
                buttons = state.buttons,
                sourcePackage = sourcePackage,
            )
        }

        val extracted = OptionExtractor.extract(rawText)
        val inputField = when {
            state.hasPassword -> InputField(isPassword = true, hint = state.passwordHint ?: state.editText?.hintText)
            state.editText != null -> InputField(isPassword = false, hint = state.editText?.hintText)
            else -> null
        }

        val screenClass = classify(
            rawText = rawText,
            state = state,
            options = extracted.options,
        )

        return ClassifiedScreen(
            screenClass = screenClass,
            title = extracted.title,
            rawText = rawText,
            options = extracted.options,
            inputField = inputField,
            buttons = state.buttons,
            sourcePackage = sourcePackage,
        )
    }

    private fun classify(
        rawText: String,
        state: TreeSummary,
        options: List<ParsedOption>,
    ): ScreenClass {
        if (state.hasPassword) return ScreenClass.Input(isPassword = true)

        val lower = rawText.lowercase()
        if (FAILURE_PHRASES.any { lower.contains(it) } || CREDIT_OFFER_PHRASES.any { lower.contains(it) }) {
            return ScreenClass.Error
        }

        if (state.hasProgressBar && WORKING_PHRASES.any { lower.contains(it) }) {
            return ScreenClass.Transient
        }

        if (options.isNotEmpty()) {
            return ScreenClass.Menu
        }

        if (state.editText != null && lower.contains("thank you for using")) {
            return ScreenClass.Result
        }

        if (state.editText != null) {
            return ScreenClass.Input(isPassword = false)
        }

        if (rawText.isNotBlank() && state.buttons.any { it.equals("OK", ignoreCase = true) }) {
            return ScreenClass.Result
        }

        return ScreenClass.Unknown
    }

    private fun collect(node: ParseNode, state: TreeSummary) {
        val cls = node.className.orEmpty()
        if (node.isPassword) {
            state.hasPassword = true
            if (state.passwordHint == null && !node.hintText.isNullOrBlank()) {
                state.passwordHint = node.hintText
            }
        }
        if (cls.contains("ProgressBar", ignoreCase = true)) {
            state.hasProgressBar = true
        }
        if (node.isEditable || cls.contains("EditText", ignoreCase = true)) {
            if (state.editText == null) {
                state.editText = node
            }
        } else if (cls.contains("Button", ignoreCase = true)) {
            val label = node.text?.trim()
            if (!label.isNullOrEmpty()) {
                state.buttons += label
            }
        } else if (!node.isPassword) {
            val txt = node.text
            if (!txt.isNullOrBlank()) {
                state.textBlocks += txt
            }
        }

        for (child in node.children) {
            collect(child, state)
        }
    }

    private class TreeSummary {
        var hasPassword: Boolean = false
        var passwordHint: String? = null
        var hasProgressBar: Boolean = false
        var editText: ParseNode? = null
        val buttons = mutableListOf<String>()
        val textBlocks = mutableListOf<String>()
    }
}
