## Goal

Add property-based testing to the `tree-ware-kotlin-core` repo (this `core-property-based-testing` worktree) using Kotest property testing (`kotest-property`), while keeping the existing `kotlin.test` + JUnit Platform setup intact.

## Success Criteria

- `commonTest` (and `jvmTest` where JVM-only helpers are needed) can use `checkAll` / `forAll` with `Arb` generators alongside existing `@Test` tests.
- At least one pilot property test per high-value area passes: JSON tokenizing ([TokenizeJsonTests.kt](/Users/dnulu/Code/tree-ware/core-property-based-testing/src/commonTest/kotlin/org/treeWare/json/TokenizeJsonTests.kt)) and meta-model validation ([NumberValidationTests.kt](/Users/dnulu/Code/tree-ware/core-property-based-testing/src/commonTest/kotlin/org/treeWare/metaModel/validation/NumberValidationTests.kt) pattern via `newTestMetaModel`).
- `./gradlew jvmTest` / `./gradlew allTests` stays green; no existing test style is force-migrated.

## Approach

Use only the standalone Kotest property-test subproject, not the full Kotest test framework. Kotest documents the property framework as supported on all targets, and explicitly says you do not need to adopt Kotest as your test framework to use property support. This avoids migrating ~40+ existing `kotlin.test` files and keeps JUnit Platform execution (`useJUnitPlatform` in [build.gradle.kts](/Users/dnulu/Code/tree-ware/core-property-based-testing/build.gradle.kts:35)) unchanged.

Key decisions:

- **Property-only, not framework migration:** add `io.kotest:kotest-property` to `commonTest`, keep `kotlin.test` as runner. Rejected alternative — full Kotest test-framework migration — because it would force rewriting every existing test class and CI invocation for no property-testing benefit.
- **Common-first placement:** declare the dependency in `commonTest` since property testing is supported on all targets; add JVM-specific `Arb` extras only in `jvmTest` if needed later.
- **Version:** pick a Kotest 6.x release compatible with Kotlin 2.1.10 (repo currently pins Kotlin `2.1.10` in [build.gradle.kts](/Users/dnulu/Code/tree-ware/core-property-based-testing/build.gradle.kts:20)). Verify against the version badge / changelog at implementation time; assumption is latest 6.2.x works, fallback is newest 5.9.x if metadata conflicts arise.
- **Pilot-first rollout:** prove the harness on deterministic, shrink-friendly properties before touching stateful model operators (difference/union, set/get).

## Steps

1. **Add dependency:** in [build.gradle.kts](/Users/dnulu/Code/tree-ware/core-property-based-testing/build.gradle.kts:55), add `implementation("io.kotest:kotest-property:<version>")` to `commonTest.dependencies`. Confirm `test-fixtures` needs no change ([test-fixtures/build.gradle.kts](/Users/dnulu/Code/tree-ware/core-property-based-testing/test-fixtures/build.gradle.kts) only supplies fixtures).
2. **Smoke property test:** add one `commonTest` file (e.g. `PropertySmokeTests.kt`) with a `checkAll<String, String>` string-length property and a `forAll` boolean-returning variant, run inside a plain `@Test` function. Proves `kotest-property` resolves on common/JVM without the Kotest runner.
3. **Pilot 1 — JSON tokenizer:** property tests over `Arb.string()` / byte arrays: tokenize-then-compare invariants, ASCII round-trips, and malformed-input failure paths already covered by example in `TokenizeJsonTests`.
4. **Pilot 2 — validation:** `Arb`-generated enumeration names/numbers and numeric bounds for validators (`ValidateNumbers`, `ValidateNames`, `ValidateGranularity` under `src/commonMain/kotlin/org/treeWare/metaModel/validation/`); assert `newTestMetaModel` accepts/rejects per the same rules the example tests assert.
5. **Custom generators:** add `Arb` helpers for repo types (valid identifiers, packages, small meta-model fragments) in `commonTest` or `test-fixtures/src/commonMain`; use `Arb.bind` / `filter` / custom `Arb` per Kotest custom-generator docs rather than ad-hoc random helpers.
6. **Stabilize:** set explicit iteration counts/seeds for CI (`checkAll(iterations = …)` / seed replay), document shrinking output handling, and keep property tests tagged so `-DintegrationTests` filtering in [build.gradle.kts](/Users/dnulu/Code/tree-ware/core-property-based-testing/build.gradle.kts:37) is unaffected.

## Validation Plan

- `./gradlew jvmTest --tests "org.treeWare.*Property*"` — new property suites pass.
- `./gradlew jvmTest` (default and `-DintegrationTests=exclude`) — no regression in existing `kotlin.test` suites.
- `./gradlew metadata` / build metadata for common target — dependency resolves for multiplatform common code.
- Highest-risk check: first `commonTest` resolution of `kotest-property` under Kotlin 2.1.10; if resolution or compilation fails, pin version down before writing further tests.

## Risks / Open Questions

- **Kotlin version skew:** Kotest 6.x may require newer Kotlin metadata than 2.1.10. Mitigation: version pin + fallback to 5.9.x.
- **Shrinking/flakiness on stateful operators:** defer model difference/union and `set`/`get` operators until pilots are stable; keep iteration counts modest in CI.
- **Open question:** None blocking — assuming property-only adoption (no framework migration) and `commonTest` placement. Say otherwise if you want full Kotest framework/spec styles instead.

## Sources

- https://kotest.io/docs/quickstart/
- https://kotest.io/docs/proptest/property-based-testing.html
- https://kotest.io/docs/proptest/property-test-functions.html
