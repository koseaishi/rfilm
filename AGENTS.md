# rfilm

## Ground rules

- Any textures, or models that aren't simply inherited from another model that isn't AI generated (even if it's data generated), or other assets such as sounds, that you make, must be added to `ai_generated_models.md`.
- When adding a feature, always make a test for it, be it a unit test, server gametest, or client gametest. Pick the test suite that best suits the testability of the feature, don't make any significant test harness if a client gametest would do.
- To test your changes, use `./gradlew check runGametest runClientGametest`. As you're iterating, feel free to use a subset of these tasks.
