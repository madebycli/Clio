---
paths:
  - "**/*.kt"
  - "**/*.kts"
---

# Kotlin conventions

Follow the style of the file you are in; most of the code base is upstream Futon and should stay easy to merge.

## Formatting

- Indent like the file you edit: most Kotlin files use tabs, although `.editorconfig` says 4 spaces.
- 120 columns, LF, final newline. Trailing commas in multi-line parameter lists and collections. Expression bodies
  for single-expression functions.
- Imports: Android and AndroidX, then third-party libraries, then `io.github.landwarderer.futon.*`, then
  `javax.inject`. Material and AppCompat resources are imported as `com.google.android.material.R as materialR` and
  `androidx.appcompat.R as appcompatR`.

## Errors and coroutines

- Use `runCatchingCancellable { }` instead of `runCatching { }`, so cancellation still propagates.
- A `catch (e: Throwable)` that can see a `CancellationException` rethrows it first.
- Log caught exceptions with `e.printStackTraceDebug()`; it prints only in debug builds.
- Name the dispatcher for work that blocks or computes (`Dispatchers.IO`, `Dispatchers.Default`).
- UI state is a `StateFlow` built with `stateIn(viewModelScope + Dispatchers.IO, ...)`; one-shot events are a
  `MutableEventFlow` called with `.call(value)`.
- ViewModels extend `BaseViewModel`: `launchJob`/`launchLoadingJob` for work, `withErrorHandling()` on flows, and
  errors reach the UI through its error event.

## Dependency injection

- Hilt. Constructor injection everywhere it is possible; field injection only in Android components
  (`@AndroidEntryPoint`). Workers use `@HiltWorker` with `@AssistedInject`.
- Qualifiers are annotation classes next to their module (for example `local/data/Qualifiers.kt`).

## Naming

- Suffixes say what a class is: `*Activity`, `*Fragment`, `*ViewModel`, `*Repository`, `*UseCase`, `*Dao`, `*Entity`,
  `*AD` (adapter delegate), `*Worker`.
- Booleans start with `is`, `has` or `should`. Event flows start with `on`.

## Settings

- A new preference gets its key in `AppSettings` (`KEY_*` constant plus a typed property) and a default that keeps the
  current behaviour. A renamed or reshaped preference needs a migration that keeps the user's value, with a unit test.

## Tests

- JVM tests in `app/src/test`, mirroring the package of the class under test. Anything that needs Room, a real view
  hierarchy or the main screen goes to `app/src/androidTest` and runs in the emulator workflows.
- A bug fix comes with a test that fails without the fix, where the bug can be reproduced in a test.
