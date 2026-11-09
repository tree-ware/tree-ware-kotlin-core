## Goal

Add a reusable generator that builds random, valid model trees for a given validated meta-model in the `tree-ware-kotlin-core` repo (this `core-property-based-testing` worktree), for use in property-based tests.

## Success Criteria

- Given any validated meta-model (piloted on the address-book meta-model), the generator produces mutable model trees that pass the repo's existing model validation with no errors.
- Generation is bounded (max depth, max set size) and reproducible via seed, so CI runs are deterministic and failures are replayable.
- The generator is usable from `commonTest` property tests alongside the existing `Arb` helpers (`elementName`, `packageName`) and `checkAll`/`forAll` style.
- At least one consumer property test exists: generated address-book trees validate clean, and survive an encode/decode round-trip unchanged.

## Approach

Build a meta-model-driven recursive-descent generator as shared test support in `test-fixtures` (the established home for `AddressBookMetaModel` and `NewAddressBook`), not in `commonMain` production code and not as a one-off in `commonTest`. Drive it entirely with the existing introspection API so no meta-model changes are needed: `getResolvedRootMeta` for the entry entity, `getFieldsMeta` / `getFieldTypeMeta` / `getMultiplicityMeta` plus the `is*FieldMeta` and key helpers (`getKeyFieldsMeta`, `hasOnlyPrimitiveKeyFields`) for field handling, `getMinSizeConstraint` / `getMaxSizeConstraint` / `getRegexConstraint` for bounds, and the `Resolved` aux (`compositionMeta`, `enumerationMeta`, `associationMeta`, `recursiveCompositionFieldsMeta`) for field targets and cycle information. Compose per-field-type value generators with Kotest's `arbitrary` builder and `.bind()`; that syntax does not auto-compose shrinkers, so rely on seed replay for failure reproduction first and treat a custom `Shrinker` as follow-up work.

Key decisions:

- **Location: `test-fixtures`, not `commonMain`:** random trees are test support, and `test-fixtures` is the existing shared-test-support module. Rejected `commonMain` production API (unneeded public surface) and `commonTest`-only helpers (not reusable by downstream suites the way fixtures are).
- **Recursion with an explicit depth budget:** composition fields recurse into the target entity meta; recursive compositions (tracked by the meta-model itself in `recursiveCompositionFieldsMeta`) terminate via a `maxDepth` budget that falls back to omitting optional subtrees. Rejected unbounded recursion (non-termination on recursive meta-models).
- **Keys synthesized deterministically, values randomized:** set elements get indexed key values (e.g. `name_0`, `name_1`, using only characters the field's regex constraint allows) to guarantee intra-set key uniqueness without retry loops; only non-key fields draw from random arbs. Rejected rejection-sampling for keys (flake risk under shrinking/replay).
- **Associations opt-in, phase 2:** required/optional association fields are omitted unless `includeAssociations` is set, in which case targets resolve against entities already generated in the same tree. Rationale: valid association targets need in-tree instances with matching keys, which requires the two-pass design; shipping primitives/compositions/enumerations first proves the harness.
- **Validity over realism:** passwords, blobs, UUIDs, and timestamps use opaque random bytes/values; only constrained fields (regex, min/max size, enumerations from `getEnumerationValuesMeta`) get faithful values.

## Steps

1. **Per-type value arbs:** map all 22 `FieldType` values to generators — booleans, bounded ints/uints, floats/doubles, strings honoring `min_size`/`max_size`/`regex`, timestamps, UUIDs, opaque blobs/passwords, and enumeration values drawn from the values meta. Reuse `elementName`/`packageName` where names are needed.
2. **Entity builder:** for each field meta, emit required and unconditionally-required fields always; optional fields on a coin flip; sets with size inside `[min_size, max_size]` (sane defaults when unconstrained); key fields via deterministic indexed synthesis. Build with the existing `MutableModel` setters (`getOrNewMutableSingleEntity`, `setStringSingleField`, …) from the meta-model's `rootEntityFactory`.
3. **Depth-bounded recursion:** thread a `ModelTreeConfig(maxDepth, maxSetSize, includeAssociations)` through composition descent; stop recursing at the budget.
4. **Associations pass:** when enabled, resolve association targets against the generated tree's keyed entities; omit optional associations with no resolvable target.
5. **Pilot consumer tests:** generated address-book trees validate with no errors and round-trip through encode/decode; fixed-seed replay test proving determinism.
6. **Extract generic walk + visitor:** once the concrete generator is proven, split traversal policy (which fields to populate, set sizes, depth budget) from value production behind a visitor interface in the style of the existing `forEach`+visitor combinations, with the random generator as the first implementation. Do not design this abstraction up front — extract it from the proven concrete code so the seams match real use.

## Validation Plan

- New focused suites: per-type value generators produce in-constraint values; generated trees validate clean; round-trip property holds; same-seed runs produce identical trees.
- `./gradlew jvmTest` (default and `-DintegrationTests=exclude`) — no regressions; highest-risk check is key-uniqueness and depth termination on the address-book meta-model, which has compositions, sets, keys, and enumerations.
- Determinism proof: re-run a failing seed and observe the identical tree before fixing.

## Risks / Open Questions

- **Key collisions in sets with user-visible key formats** (e.g. address-book persons keyed by name): mitigated by indexed synthesis, but exotic key compositions may need per-entity overrides — carried as generator config, not special cases.
- **Recursive meta-models beyond the pilot:** `maxDepth` guarantees termination; fidelity of deep-vs-wide coverage is tuned per suite via config, not in the generator.
- **No custom shrinker initially:** failures reproduce via seed, not minimal cases; acceptable per Kotest's documented `arbitrary`-builder behavior, revisited if debugging pain justifies it.
- **Open question:** None blocking — assuming `test-fixtures` placement, address-book pilot, and associations opt-in. Say otherwise if the generator must live in `commonMain` as a supported API or cover associations in phase 1.

## Sources

- https://kotest.io/docs/quickstart/
- https://kotest.io/docs/proptest/property-based-testing.html
- https://kotest.io/docs/proptest/property-test-functions.html
- https://kotest.io/docs/proptest/custom-generators.html
