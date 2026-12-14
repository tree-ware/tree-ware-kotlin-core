---
title: "Fields"
layout: "titled"
nav_order: "d"
parent: "Contributor Docs"
---

{% include toc.md %}

# Introduction

The `difference()` operator takes two trees as inputs , 
and returns a class containing three sparse trees containing what would 
need to be created, deleted, and updated to turn the first 
tree into the second.

### CREATE

The `createModel` tree contains all elements contained in the
second tree but not the first, and thus must be created. This ignores
values in lists that exist in both the first and second trees, 
which are instead handled in `updateModel`.

### DELETE

The `deleteModel` tree contains all elements contained in the
first tree but not the second, and thus must be deleted. This ignores
values in lists that exist in both the first and second trees, 
which are instead handled in `updateModel`.

Wholesale-deleted entities are stripped to keys-only at the source (keys are
needed for matching; the values would only specify field-level removal and
retain shells); partially-deleted ancestors carry keys plus valued deleted
singles; wholesale-dropped set fields carry a `null` deletion marker instead
of a copy (members are matched by keys, so a copy would be unusable
downstream). Neither form carries `set_` aux data. This shape lets
`delete()` consume the model directly with no annotation: keys-only entities
whole-remove and `null` markers detach.

`toSetRequest()` combines the three models into a validated set-request:
itself-created entities get `create`, itself-deleted entities get `delete`
stripped to keys-only (whole removal needs no more), entities with update or
created content below get `update`, and delete-only subtrees get `delete`,
with deleted singles nulled into field-deletion markers in both cases. Since
neither `set()` nor `delete()` prunes, delete-only `delete` ancestors retain
their shells, so the round-trip holds even for retained-empty pairs.
`annotateDeleteModel()` exposes the delete side on its own: every entity in
the delete model marked `delete`, valued non-key singles nulled, wholesale
entities stripped to keys-only. Applying either result with `set()` removes
exactly what `delete()` removes on the same inputs (property-tested with no
ambiguity filter); `subtract()` agrees except that it prunes emptied shells
(its conformance properties compare against the canonicalized tree instead
of skipping ambiguous pairs).

### UPDATE

The `updateModel` tree contains all fields that exist in both trees 
but have had at least one value changed.


# Traversal

When creating each tree, only parts of the tree with
relevant changes are included. This is done by traversing
the trees in a DFS manner, and only connecting relevant 
or necessary nodes to the tree while stepping out.