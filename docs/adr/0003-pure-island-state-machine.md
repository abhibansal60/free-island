# The island's rules are a pure state machine

`Island` takes Events and exposes an IslandState with no Android calls; `IslandService` turns system callbacks into Events and draws the state, and the view reports UserIntents. This keeps the priority, popup, lock-screen and swipe rules unit-testable on the JVM (`IslandTest`, `ClassifyTest`) instead of only on a phone. New behaviour goes into Events and the state machine, not into the service.
