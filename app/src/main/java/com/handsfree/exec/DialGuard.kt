package com.handsfree.exec

class DialGuard {

    private var hasDialed: Boolean = false

    fun isValidEntry(entry: String): Boolean = DIAL_CODE_REGEX.matches(entry)

    @Synchronized
    fun tryAcquireDial(entry: String): Boolean {
        if (hasDialed || !isValidEntry(entry)) return false
        hasDialed = true
        return true
    }

    @Synchronized
    fun reset() {
        hasDialed = false
    }

    companion object {
        val DIAL_CODE_REGEX = Regex("^[*#][0-9*#]{1,23}#$")
    }
}
