---
title: "Set Models"
---
# Introduction

Tree-ware allows multiple entities to be set together in a single request by submitting a model tree. The response is a
list of errors if there are any errors.

# Model Aux Data

When setting a tree-ware model, `SetAux` data attached to (single or set) composition fields and entities specify if
the (composed) entities are to be created, updated, or deleted. A single model can contain a mix of entities to be
created, updated, and deleted. A field-level `delete` aux on any other field marks that field for deletion (its
value is irrelevant and may be omitted only if the field itself is present). Field-level aux other than `delete`
on non-composition fields has no effect. If there is no valid `SetAux`
data, an error is returned.

SetAux data is inherited by elements in the sub-tree. So not all elements need to specify SetAux data.

When an entity is marked for creation, it applies to all entities in its subtree; if entities in the subtree are marked
for a different set operation, errors are returned for those entities.

When an entity is marked for update, entities in its subtree can be marked for any other set operation.

A `delete`-annotated entity removes the entity itself and, for compositions, its subtree — but a subtree is only
deleted when the request explicitly lists it (see [Deletion content contract](#deletion-content-contract)).
To delete only some fields of an entity, leave the entity itself unmarked and mark just those fields: any
combination of entity-level and field-level `delete` aux is possible. Field values never matter for deletions;
only the aux does. If entities in the subtree
are marked for a different set operation, errors are returned for those entities.

# Operators without aux data

The `union`, `subtract`, and `delete` operators work without `set_` aux data:

* `union()` merges trees (last-writer-wins); it never deletes.
* `subtract(a, b)` removes what `b` specifies and prunes entities left with
  no non-key fields (and set fields left empty). Subtracting a tree from
  itself therefore yields an empty tree.
* `delete(a, b)` removes what `b` specifies but never prunes: entities emptied
  by field removal are retained as shells, so deleting a tree from itself
  yields a skeleton of keys and empty shells rather than an empty tree.

`delete()` takes the shapes `Difference` emits in its delete model directly
(no annotation needed; aux is ignored): keys-only entities remove the whole
entity, `null` fields of any type (single or set) detach unconditionally,
valued singles detach on match, and keys are never removed. Applying it to
the merged tree reproduces the new tree for all inputs — shells are retained,
so no ambiguity filter is needed. Dropped set fields are represented as
`null` (e.g. `"persons": null`): a missing field is left alone, an empty
array stays empty, and `null` detaches the whole field.

# Deletion content contract

An entity under an active `delete` may contain only the following:

* key fields (any value; keys are identity and are never removed),
* fields of any other type carrying a `delete` aux: the field is detached
  whatever value it carries (the field itself must be present in the request;
  only its value is irrelevant),
* composition children that are themselves marked `delete`.

Any other non-key single — valued or `null` — without `delete` aux is
rejected: without the marker its intent is ambiguous. A `delete` entity is removed whole
once its `delete`-marked composition children have been applied and its
marked fields detached; unmarked singles die with it. Stored composition
content the request did not list makes the delete fail. The `delete` entity
must still be repeated on every entity in a deleted subtree. Members of sets
with `sub_tree` granularity are the exception: a delete request must specify
only the root of such a member (keys only); sub-paths are rejected.

The root follows the same rule as any other subtree: an empty root `delete`
empties the tree only when the stored tree holds no composition content
(failing otherwise). Any other root `delete` detaches its `delete`-marked
fields and applies its `delete`-marked composition children, failing when
composition content remains that the request did not list. The root itself
is never removed.

Note: this contract is enforced by `validateSet` and the in-memory `set()`
delegate in this repository.

# Roadmap

* Moving recursive entities or entities under them from one parent to another