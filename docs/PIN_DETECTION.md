# PIN & Unread-Prompt Detection (`FlowEngine`)

Real USSD PIN prompts on MTN Ghana (verified on SM-A175F) arrive as plain `EditText` fields with `isPassword = false` and `hintText = null`. Field flags alone are therefore insufficient.

## 1. PIN Phrase List (Word-Boundary, Case-Insensitive)

Evaluated on `UssdScreen.messageText` and all `UssdScreen.options` labels **before** timeout, cap, unread-prompt, or step rules:

- `\bpin\b` (catches `PIN or 2 to cancel.`, `Enter your MoMo PIN`, `Enter PIN to confirm`)
- `\bpin code\b`
- `\bmm pin\b`
- `\bpassword\b`
- `\bpasscode\b`
- `\bsecret\b` / `\bsecret code\b` (**ratified F2 ruling:** bare `\bsecret\b` is kept intentionally)
- `\benter mm\b` (load-bearing on MTN Ghana's transfer summary: page 1 truncates at `Enter MM`, while page 2 reveals `PIN or 2 to cancel.`)

### Over-Detection Bias
Detection is intentionally biased toward false positives: an unnecessary `Halted(PinGate)` costs the user one second to type their digits manually, whereas a false negative risks typing into a live PIN field. Word boundaries (`\b`) prevent unrelated substrings such as `spinning` from tripping the gate.

## 2. Unread-Prompt Halt (`Halted(NoRule)`) & Paging Invariant (R4, R7, R8)

- When a screen has a reply `inputField`, **no real options** (only empty or paging-control markers), and an incomplete/paginated indicator (`# for next`, `#. More`, `…` / `...`, or a trailing dangling label `Transaction ID` / `Reference ID` / `Ref`), `FlowEngine` halts with `Halted(NoRule)` instead of typing or paging.
- **Heuristic warning:** the dangling-label patterns are *heuristic and lossy by design* — absence of a match is not proof that a message is complete.
- **Classify before acting (R8):** never send a keystroke to a screen not classified as a `Menu` with a matching option (or explicit `More` option using its own label/key, never hardcoded `#`). On paginated PIN prompts, halt and guide the user: *"MTN is asking for your PIN. Type it and press Send — or press `#` to see the full request first."*
