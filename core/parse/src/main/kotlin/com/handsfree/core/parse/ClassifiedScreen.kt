package com.handsfree.core.parse

import com.handsfree.core.model.InputField
import com.handsfree.core.model.Option
import com.handsfree.core.model.UssdScreen

data class ParsedOption(
    val key: String,
    val label: String,
)

sealed interface ScreenClass {
    data class Input(val isPassword: Boolean) : ScreenClass
    data object Error : ScreenClass
    data object Transient : ScreenClass
    data object Menu : ScreenClass
    data object Result : ScreenClass
    data object Unknown : ScreenClass
}

data class ClassifiedScreen(
    val screenClass: ScreenClass,
    val title: String,
    val rawText: String,
    val options: List<ParsedOption> = emptyList(),
    val inputField: InputField? = null,
    val buttons: List<String> = emptyList(),
    val sourcePackage: String = "",
) {
    fun toUssdScreen(): UssdScreen = UssdScreen(
        sourcePackage = sourcePackage,
        messageText = title,
        options = options.map { Option(index = it.key.toIntOrNull(), label = it.label) },
        inputField = inputField,
        buttons = buttons,
    )
}
