# UX bar

Abhinav's product direction, 2026-11-07: **the UX has to be the best in its class.**

> Be thorough in your analysis and bold in your recommendations.

Treat that as a design target, not a comparative marketing claim. A feature count, a passing build, or an attractive screenshot alone does not demonstrate good UX.

## What a change must get right

- **Useful at a glance.** Name the person or activity. Keep the group context. Do not pair an incoming sender's avatar with an outgoing reply's text.
- **Easy to discover.** A user should find new controls in the relevant card or shortcuts. A configurable gesture is an additional route, not the only route.
- **Predictable.** Preserve swipe-to-switch and the user's gesture assignments. Keep Android's own chips and controls authoritative where they already work well.
- **Accessible.** Give new controls clear TalkBack labels and at least 48 dp touch targets at supported layouts. Check narrow screens and large text; do not squeeze extra controls into a crowded row.
- **Honest feedback.** Locked or unavailable actions explain what happened. Never leave a button that silently fails.
- **Private through transitions.** Check screen off, keyguard, unlock and screen sharing. Redact the sender, message, group and avatar together.
- **Calm.** No idle animations for decoration, unnecessary permission prompts, duplicate status information or surprise system-wide key interception.
- **Recoverable.** Missing OEM activities and malformed notifications fall back safely. The user keeps their settings and can return to what they were doing.

## Evidence

For changes to a card or its parsing, run the required checks and emulator smoke suite. Inspect the actual interaction and accessibility tree. State the devices and cases checked, the gaps left, and which claims are source inspection rather than device evidence. Preserve external research and council objections in dated review reports.
