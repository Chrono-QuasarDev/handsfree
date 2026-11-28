package com.handsfree.core.parse

class StabilityTracker {

    private var previousHash: String? = null

    fun observe(screen: ClassifiedScreen): Boolean {
        val hash = structureHash(screen)
        val stable = hash == previousHash
        previousHash = hash
        return stable
    }

    fun reset() {
        previousHash = null
    }

    companion object {
        fun structureHash(screen: ClassifiedScreen): String {
            val sortedOptions = screen.options
                .sortedWith(compareBy({ it.key }, { it.label }))
                .joinToString("|") { "${it.key}:${it.label}" }
            val inputSig = screen.inputField?.let { "input:${it.isPassword}" } ?: "no-input"
            val buttonSig = screen.buttons.sorted().joinToString(",")
            return "${screen.screenClass}::$sortedOptions::$inputSig::$buttonSig"
        }
    }
}
