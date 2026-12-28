---
title: "Set Models"
---
# Introduction

The `set()` operator is for setting a model in a DB. The input is a model, the model is written to the DB as a side
effect, and the output is a list of errors if there are any errors.

# set() operator

The `set()` operator is passed a model to be written to the DB, and a DB-specific delegate which does the actual writing
to the DB. The operator returns a list of errors if any.

The `set()` operator first validates the model using `SetRequestValidationVisitor`. If there are errors, the operator
aborts and returns the errors. Else the operator writes the model to the DB using `SetDelegateVisitor` and the delegate.

# SetDelegateVisitor

The `SetDelegateVisitor` is initialized with the DB-specific delegate. When an entity is visited, it gathers the keys
and non-composition fields from the entity, sorts the keys by their field numbers, and passes them to the delegate. Any
errors returned by the delegate are accumulated in the visitor and returned by the `set()` operator at the end.

# SetDelegate

This is an interface that DB-specific tree-ware libraries need to implement. The `SetDelegateVisitor` has to be
initialized with an instance of an implementation. The implementation will be passed information necessary for saving an
entity as a table row in the DB. The delegate returns any errors that it runs into while writing to the DB.

# DELETE semantics

`SetRequestValidationVisitor` enforces the deletion content contract: under an active `delete`, entities may contain
only keys, `delete`-marked fields (values are irrelevant), and `delete`-marked composition children. Any other
non-key single — valued or `null` — without field-level `delete` aux is rejected as ambiguous. Keys carrying aux
are rejected; composition-key contents are exempt as identity.
Field-level aux counts as something to set, so entities without their own aux still reach the delegate when they
carry marked fields (merged as an update that detaches the marked fields).

`InMemorySetDelegate` buffers `delete` requests and applies them bottoms-up in `end()`: a keys-only (or empty)
`delete` request names the entity itself for whole removal but fails when stored composition content remains that
the request does not list; any other `delete` request detaches its `delete`-marked fields — single, set, or
association — (non-null composition children are handled by their own buffered deletes), then removes the entity
whole, failing when composition content remains that the request did not list. Unmarked singles die with the
removed entity. A keyless entity has no identity to match by, so it is removed whole unconditionally. The root
follows the same explicit-emptiness rule as any other subtree: an empty root `delete` names
the tree itself and empties it only when the stored tree holds no composition content (failing otherwise), while any
other root `delete` detaches its marked fields and applies its `delete`-marked composition children bottom-up,
failing when composition content remains that the request did not list and succeeding otherwise
(the root itself is never removed). `Difference#toSetRequest()` expands wholesale deletes into this explicit shape,
so the set-vs-delete round-trip holds (property-tested). `permitSet()` preserves field-level `delete`
markers through RBAC filtering.

# delete() operator

`delete(a, b)` removes the fields `b` specifies from `a` without aux data and without pruning: entities emptied by
field removal are retained as shells and emptied set fields are retained as well. Only keys-only (or empty) entities
in `b` remove whole entities; equals-covered entities recurse instead of removing whole (the deliberate difference
from `subtract()`). Deleting a tree from itself yields a skeleton of keys and empty shells. It takes the shapes
`Difference` emits in its delete model directly (keys-only wholesale entities, `null` markers for dropped fields,
valued singles elsewhere) with aux ignored, so `delete(union(old, create, update), deleteModel)` reproduces the new
tree with no ambiguity filter and no annotation step. `subtract()` is unchanged and keeps its prune semantics; its
conformance properties compare against the canonicalized tree (`canonicalizeForSubtract`, which prunes the way
`subtract()` would) instead of skipping ambiguous pairs.