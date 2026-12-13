## Goal

Make deletion semantics consistent across `subtract()`, `set()` DELETE, `validateSet()`, `difference()` delete-models, and `Difference#toSetRequest()`: `subtract()` deletes any element kind without aux data, `set()` supports the same shapes via `set_: DELETE`, `validateSet()` enforces exactly those shapes, and `difference()` outputs plug into both.

## Success Criteria

- `subtract(a, b)` provably deletes every element kind (single values including primitives, single entities including empty/key-only, set members including key-only, associations, key entities) — unit tests per kind.
- `set()` with a DELETE-annotated request achieves the same result as `subtract()` on the same `(a, b)` pairs (new equivalence property, modulo the existing ambiguity filter).
- `validateSet()` accepts exactly the new DELETE shapes and rejects the rest (unit tests for each shape).
- `toSetRequest()` output passes `validateSet()` (new property) and still round-trips `old → new` (existing property).
- Existing suite stays green via the manual harness; tests that encode the old contract are updated deliberately, not incidentally.

## Approach

Current facts (all verified in-tree this session). `validateSet()` does **not** currently enforce "DELETE entities cannot have non-key fields": the DELETE branch of `SetRequestValidationVisitor` is a no-op, and `ValidateSetDeleteFieldExistenceTests` accepts valued fields (`first_name`, `info`, `hero_name`, …) under DELETE. What *is* enforced is aux placement by `SetAuxStack`: every entity under an active DELETE must itself carry DELETE (except under `sub_tree` granularity and composition keys), and the `set()` traversal only consults aux on entities and composition fields — aux on primitives is ignored. `InMemorySetDelegate` DELETE is wholesale (`detachAllFields` / `removeValue` by keys / `detach`) and ignores request fields; null-detach exists only on the shared `copyField` path used by CREATE/UPDATE. `toSetRequest()` marks fully-deleted entities DELETE as full copies, deletion-only ancestors UPDATE with null markers, and already marks every entity in fully-deleted subtrees (via `collectEntities`), which anticipates the stack rule. `deleteModel` carries keys plus deleted fields in partial ancestors and full copies for wholesale deletes, with no aux. The visitor doc line claiming deleted entities contain no child entities is stale and will be corrected.

Key Decisions:
- **D1 — DELETE content contract (recommend: keys + null-valued singles + DELETE-marked composition children; valued non-key singles rejected).** Null is already the deletion marker on the UPDATE path, so this reuses machinery instead of inventing a form. Alternative (allow valued non-keys, ignored by delegates) rejected: it makes validation vacuous and contradicts the user's stated rule. Blast radius: the valued-under-DELETE cases in `ValidateSetDeleteFieldExistenceTests` must be updated.
- **D2 — delegate semantics for partial DELETE entities (recommend: mirror `subtract()`).** Keys-only or `equals`-covered member → whole removal; otherwise field-level removal with null-detach; single entities detach when covered, else recurse. Keeps one semantic shared by both operators.
- **D3 — `subtract()` completeness audit.** Current gaps to close: composition-key subtrees (currently unreachable via key-field abort — confirm that is sufficient) and keyless set members (follower cursor throws `MissingKeysException` — decide: document as a requirement, mirroring `set()`, or handle explicitly).
- **D4 — deleteModel annotation rule (recommend: DELETE on every entity in deleteModel).** The stack rule then holds by construction, and partial ancestors become exactly the legal "partial DELETE" shape from D1 — i.e. design D1 so deleteModel annotates directly. Backed by a new `validateSet(annotate(deleteModel))`-is-clean property.
- **D5 — `toSetRequest()` emission (recommend: deletion-only ancestors → DELETE with nulls instead of UPDATE with nulls; fully-deleted members stripped to keys plus DELETE children; mixed create+delete ancestors stay UPDATE).** Keeps the round-trip green while exercising the newly permitted DELETE positions.
- **D6 — scope: core repo only** (`Subtract.kt`, `set/` delegates and validation, `Difference.kt`, contributor/user set-model docs). MySQL/server `SetDelegate` implementations live in other repos — explicit follow-up, not this plan.

## Steps

1. Freeze D1–D6 (this plan); pin the exact accepted/rejected shape matrix in `ValidateSet*Tests` style before coding.
2. `subtract()`: close D3 gaps; add unit tests per element kind including primitives and key-only/empty entities. This locks the reference behavior first: it depends on no aux-contract decisions, and everything else conforms to it.
3. `validateSet()`: implement the D1 content rules in `SetRequestValidationVisitor` (plus `SetAuxStack` only if placement rules change), informed by the pinned `subtract()` behavior and the `deleteModel` shapes; fix the stale doc line; extend `ValidateSetDeleteFieldExistenceTests` / `ValidateSetAuxTests` for the new shapes.
4. `set()`: implement D2 in `InMemorySetDelegate` (field-level DELETE incl. null-detach via the shared `copyField` path), mirroring the pinned `subtract()` semantics; research `PermitSet.kt` interplay first (unread); leave RBAC behavior unchanged unless it blocks D2.
5. `difference()` / `toSetRequest()`: implement D4 annotation rule and D5 emission; keep the round-trip property green throughout.
6. Conformance properties: (a) `set(a, annotate(b)) == subtract(a, b)` on random pairs with the ambiguity filter; (b) `validateSet(toSetRequest(diff))` clean; (c) `validateSet(annotate(deleteModel))` clean.
7. Docs: update the set-model and difference-operator contributor/user docs to the unified contract.

## Commits

Work lands as one commit per surface, each independently green on the manual harness so the series stays bisectable; a unit that proves too large splits further along test-file boundaries:

1. `subtract` (D3): gap fixes in `Subtract.kt` + per-kind unit tests in `SubtractTests` — locks the reference behavior everything else conforms to. Gate: subtract suites + suite green.
2. `validateSet` (D1): content rules in `SetRequestValidationVisitor` (+ `SetAuxStack` only if placement changes), stale doc-line fix, `ValidateSet*Tests` accept/reject matrix, informed by the pinned `subtract()` behavior. Gate: validation unit tests + full suite green.
3. `set` (D2): field-level DELETE in `InMemorySetDelegate` (null-detach via the shared `copyField` path, covered-member whole removal, recurse otherwise) mirroring `subtract()` + delegate unit tests incl. primitive-via-DELETE+null; `PermitSet.kt` interplay researched first, RBAC unchanged unless blocking. Gate: delegate tests + suite green.
4. `difference` (D4/D5): annotation support and `toSetRequest()` emission in `Difference.kt`; round-trip property stays green. Gate: difference suites + suite green.
5. Conformance properties: set-vs-subtract equivalence, `validateSet(toSetRequest(diff))` clean, `validateSet(annotate(deleteModel))` clean (touches `DifferenceProperties`, `SubtractProperties`, `ValidateSet*Tests`). Gate: new properties green under the ambiguity filter.
6. Docs: set-model and difference-operator contributor/user docs updated to the unified contract. Gate: no code impact; suite green.

## Validation Plan

- Manual harness `/tmp/manual-core/build.sh` (Gradle cannot run in the sandbox; recipe in session notes): full operator suites after each step.
- New unit tests: DELETE shape accepts/rejects in `ValidateSet*Tests`; `InMemorySetDelegate` field-level DELETE incl. primitive-via-DELETE+null; `SubtractTests` per-kind deletions.
- New properties from step 6; existing suite green. Highest-risk validation: the set-vs-subtract equivalence property — it exercises every semantic joint at once.

## Risks

- Forbidding valued non-keys under DELETE churns existing `ValidateSetDeleteFieldExistenceTests` cases; allow-and-ignore fallback weakens validation — D1 recommends forbid, flagged explicitly.
- `PermitSet`/RBAC and `PopulateSubTreeGranularityDeleteRequest` (`sub_tree` must specify only the root) may constrain partial-DELETE shapes; step 3 researches before coding.
- Other-repo delegates diverge until their follow-up lands; note it in the docs update.

## Open Questions

None.
