---
title: "Set Models"
layout: "titled"
nav_order: "d"
parent: "User Docs"
---

{% include toc.md %}

# Introduction

Tree-ware allows multiple entities to be set together in a single request by submitting a model tree. The response is a
list of errors if there are any errors.

# Model Aux Data

When setting a tree-ware model, `SetAux` data attached to (single or set) composition fields and entities specify if
the (composed) entities are to be created, updated, or deleted. A single model can contain a mix of entities to be
created, updated, and deleted. This aux data is valid only when attached to (single or set) composition fields or
entities; if it is attached to other elements, it is silently ignored without errors. If there is no valid `SetAux`
data, an error is returned.

SetAux data is inherited by elements in the sub-tree. So not all elements need to specify SetAux data.

When an entity is marked for creation, it applies to all entities in its subtree; if entities in the subtree are marked
for a different set operation, errors are returned for those entities.

When an entity is marked for update, entities in its subtree can be marked for any other set operation.

A `delete`-annotated entity with only keys (or no fields at all) deletes the whole entity, including its entire
subtree. Any other `delete` entity removes only what it marks: `null`-valued fields are detached and
`delete`-marked composition children are removed, while everything else is left intact. If entities in the subtree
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
* single or set non-key fields with a `null` value: a `null` is the
  field-deletion marker and detaches the corresponding field,
* composition children that are themselves marked `delete`.

Any other valued non-key single field under `delete` is rejected. A `delete`
entity with only keys (or no fields at all) deletes the whole entity. Any
other `delete` entity removes only its `null`-marked fields and its
`delete`-marked composition children, retaining the shell — the same result
as `delete()` on the same fields. The `delete` entity must still be
repeated on every entity in a deleted subtree. Members of sets with
`sub_tree` granularity are the exception: a delete request must specify only
the root of such a member (keys only); sub-paths are rejected.

Note: this contract is enforced by `validateSet` and the in-memory delegate
in this repository. `SetDelegate` implementations in other repositories
(MySQL, server) have not yet been updated to the field-level semantics and
may still treat every `delete` as whole removal until their follow-up lands.

# Roadmap

* Moving recursive entities or entities under them from one parent to another