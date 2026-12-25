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

A `delete`-annotated entity with only keys (or no fields at all) names the entity itself for whole removal, but
a subtree is only deleted when the request explicitly empties it: every composition descendant must be listed for
deletion (or the stored entity must already be empty of composition content). A sparse keys-only delete of a
non-empty subtree fails instead of cascading. Any other `delete` entity first removes what it marks: `null`-valued
fields are detached and `delete`-marked composition children are removed. It then removes the entity whole when
nothing remains, retains the shell when only unmentioned singles remain, and fails when composition content remains
that the request did not list. If entities in the subtree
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
entity with only keys (or no fields at all) names the entity itself for
whole removal, but fails when stored composition content remains that the
request does not list. Any other `delete` entity detaches its `null`-marked
fields and removes its `delete`-marked composition children, then removes
the entity whole when nothing remains, retains the shell when only
unmentioned singles remain, and fails when listed deletions leave
composition content the request did not cover. A `delete` with only
`null` markers (no `delete`-marked composition children) always retains the
shell. The `delete` entity must still be
repeated on every entity in a deleted subtree. Members of sets with
`sub_tree` granularity are the exception: a delete request must specify only
the root of such a member (keys only); sub-paths are rejected.

Note: this contract is enforced by `validateSet` and the in-memory delegate
in this repository. `SetDelegate` implementations in other repositories
(MySQL, server) enforce the same explicit-emptiness rule: the MySQL
delegate relies on foreign keys to reject parent-row deletes with leftover
child rows, and treats an empty root `delete` as a whole-tree wipe just
like the in-memory delegate.

# Roadmap

* Moving recursive entities or entities under them from one parent to another