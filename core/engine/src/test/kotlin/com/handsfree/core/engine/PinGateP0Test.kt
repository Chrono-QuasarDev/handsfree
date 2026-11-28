package com.handsfree.core.engine

import com.handsfree.core.model.EngineResult
import com.handsfree.core.model.HaltReason
import com.handsfree.core.model.InputField
import com.handsfree.core.model.Option
import com.handsfree.core.model.UssdScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class PinGateP0Test {

    private fun flow(vararg steps: Step) = FlowEngine(FlowDefinition(steps.toList()))

    @Test
    fun pinPhraseInBody_haltsEvenWhenOptionsPresent() {
        val engine = flow(Step(expectOption = "Accept"))
        val screen = UssdScreen(
            sourcePackage = "com.android.phone",
            messageText = "PIN or 2 to cancel.",
            options = listOf(Option(1, "1 Accept"), Option(2, "2 Cancel")),
        )
        assertEquals(EngineResult.Halted(HaltReason.PinGate), engine.onScreen(screen))
    }

    @Test
    fun pinPhraseInBody_haltsEvenWhenOptionsOfferCredit() {
        val engine = flow(Step(expectOption = "Accept"))
        val screen = UssdScreen(
            sourcePackage = "com.android.phone",
            messageText = "You'll be offered an advance. Enter PIN to confirm.",
            options = listOf(Option(1, "1. Accept"), Option(2, "2. Cancel")),
        )
        assertEquals(EngineResult.Halted(HaltReason.PinGate), engine.onScreen(screen))
    }

    @Test
    fun pinPhraseInBody_haltsBeforeTypingPath() {
        val engine = flow(Step(typeValue = "100"))
        val screen = UssdScreen(
            sourcePackage = "com.android.phone",
            messageText = "Total Amount is GHS 0.50. Enter MM",
            inputField = InputField(isPassword = false, hint = null),
        )
        val result = engine.onScreen(screen)
        assertEquals(EngineResult.Halted(HaltReason.PinGate), result)
        assertFalse(result is EngineResult.Action.TypeText)
    }

    @Test
    fun passwordFieldAlone_stillHalts() {
        val engine = flow(Step(expectText = "welcome", tapLabel = "Next"))
        val screen = UssdScreen(
            sourcePackage = "com.android.phone",
            messageText = "Welcome",
            inputField = InputField(isPassword = true, hint = null),
        )
        assertEquals(EngineResult.Halted(HaltReason.PinGate), engine.onScreen(screen))
    }

    @Test
    fun hintContainingPin_stillHalts() {
        val engine = flow(Step(typeValue = "50"))
        val screen = UssdScreen(
            sourcePackage = "com.android.phone",
            messageText = "Confirm",
            inputField = InputField(isPassword = false, hint = "Enter PIN"),
        )
        assertEquals(EngineResult.Halted(HaltReason.PinGate), engine.onScreen(screen))
    }

    @Test
    fun phraseMatchedOnlyOnWordBoundary() {
        val nonPinEngine = flow(Step(expectText = "spinning", tapLabel = "Next"))
        val nonPinScreen = UssdScreen(sourcePackage = "com.android.phone", messageText = "Wheel is spinning")
        assertEquals(EngineResult.Action.TapOption("Next"), nonPinEngine.onScreen(nonPinScreen))

        val pinEngine = flow(Step(expectText = "pin", tapLabel = "Next"))
        val pinScreen = UssdScreen(sourcePackage = "com.android.phone", messageText = "Enter PIN now")
        assertEquals(EngineResult.Halted(HaltReason.PinGate), pinEngine.onScreen(pinScreen))
    }

    @Test
    fun pinPhraseIsCaseInsensitive() {
        for (phrase in listOf("pin or 2 to cancel", "PIN OR 2 TO CANCEL", "Pin Or 2")) {
            val engine = flow(Step(expectText = "cancel", tapLabel = "Next"))
            val screen = UssdScreen(sourcePackage = "com.android.phone", messageText = phrase)
            assertEquals(EngineResult.Halted(HaltReason.PinGate), engine.onScreen(screen))
        }
    }

    @Test
    fun mmAbbreviationHalts() {
        val engine = flow(Step(typeValue = "1234"))
        val screen = UssdScreen(
            sourcePackage = "com.android.phone",
            messageText = "Fee GHS 0.00. Total Amount is GHS 1.00. Enter MM",
            inputField = InputField(isPassword = false, hint = null),
        )
        assertEquals(EngineResult.Halted(HaltReason.PinGate), engine.onScreen(screen))
    }

    @Test
    fun pagingMarkerPlusNoOptions_haltsInsteadOfTyping() {
        val engine = flow(Step(typeValue = "100"))
        val screen = UssdScreen(
            sourcePackage = "com.android.phone",
            messageText = "Transaction ID\n# for next",
            options = emptyList(),
            inputField = InputField(isPassword = false, hint = null),
        )
        val result = engine.onScreen(screen)
        assertEquals(EngineResult.Halted(HaltReason.NoRule), result)
        assertFalse(result is EngineResult.Action.TypeText)
        assertFalse(result is EngineResult.Action.TapOption)
    }

    @Test
    fun pagingMarkerWithRealOptions_isAMenu() {
        val engine = flow(Step(expectOption = "Social"))
        val screen = UssdScreen(
            sourcePackage = "com.android.phone",
            messageText = "Choose bundle",
            options = listOf(Option(4, "4 Social"), Option(5, "5 Video"), Option(null, "#. More")),
            inputField = InputField(isPassword = false, hint = null),
        )
        assertEquals(EngineResult.Action.TapOption("4 Social"), engine.onScreen(screen))
    }

    @Test
    fun trailingDanglingLabelWithReplyField_halts() {
        val engine = flow(Step(typeValue = "100"))
        val screen = UssdScreen(
            sourcePackage = "com.android.phone",
            messageText = "Transfer to 0244000111\nTransaction ID",
            options = emptyList(),
            inputField = InputField(isPassword = false, hint = null),
        )
        assertEquals(EngineResult.Halted(HaltReason.NoRule), engine.onScreen(screen))
    }
}
