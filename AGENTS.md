# rfilm

## Ground rules

- Any textures, or models that aren't simply inherited from another model that isn't AI generated (even if it's data generated), or other creative assets such as sounds and crafting recipes, that you make, must be added to `ai_generated_assets.md`. Any existing assets that are in the mod but not in this `ai_generated_assets.md` file are assumed to be human-made, and can therefore remain out of the file.
- When adding a feature, always make a test for it, be it a unit test, server gametest, or client gametest. Pick the test suite that best suits the testability of the feature, don't make any significant test harness if a client gametest would do.
- Tests are conceptually divided into trivial and non-trivial tests. A non-trivial test tests something that is likely to break in a future refactor or when updating the game, or a test for a non-trivial piece of code. A trivial test is a test you write while you're making a feature, to make sure your feature works. Non-trivial tests should be kept, trivial tests should be deleted once you're done implementing the feature and have run the test.
- To test your changes, use `./gradlew check runGametest runClientGametest`. As you're iterating, feel free to use a subset of these tasks.
- Don't add stuff to the `README.md` about what you did unless asked. The `README.md` should be a user-facing document explaining what the project is, not a developer-facing document explaining the project layout, aside from the license and the one section explaining how to build the project. Assume that the developer is capable of finding the full list of features and where things are without needing it written down somewhere.
- All json asset and data files should be data-generated, with the following exceptions:
  - Some human-made assets (not relevant to you).
  - The `en_us.json` language file should be split between data-generated and hand-written. Language entries should be data-generated if they benefit from static checking (e.g. the translation key of an item computed from the item ID with a reference to the item in Java, compile error if misspelled), or if they would benefit from being in code in some other way (e.g. can be written using a loop).

## Code style

In addition to the automated checks that will run with `./gradlew check`, there are some rules that can't be checked automatically:

- All spelling should be US English, including in comments.
- You may assume that the reader of the code is already an expert in Java and decently familiar with Minecraft modding.
- Comments, including doc comments, should describe the "why", not the "what". If a comment adds nothing to the question of why the code is the way it is, it's better to have no comment at all. A descriptive class, field, method, or variable name is better than an undescriptive name with a comment describing it (as long as the name isn't massively long). A rule of thumb is that if an experienced developer could work out what the comment says in around 15 seconds or less of skimming the code, then it's not worth a comment.
- Static imports should broadly not be used. The one exception is if they make writing in what is effectively a DSL cleaner, such as Brigadier and JUnit.
- Code that will be run on the client should go in the client source set only, aside from what is minimally needed to bridge to the client. Don't put code in the common source set for reasons such as making it easier to run a server-side gametest.
- Colors should use the constants in `CommonColors` if they exist in there, and should declare a constant in an appropriate place (in the same class if it's only used in there, in a common constants class otherwise) otherwise.
- Busy-waiting by using `Thread.sleep` in a loop should be avoided if possible. Instead, use threading primitives. If the busy-waiting is better than the alternative, then it's fine.
- Whenever you want to put boxed primitives in a map or collection, consider the fastutil alternative instead.
