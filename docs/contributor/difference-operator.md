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
needed for matching; values would only specify field-level removal and
retain shells); partially-deleted ancestors and single fields carry keys
plus their valued singles; wholesale-dropped set fields carry a `null`
deletion marker instead of a copy (members are matched by keys, so a copy
would be unusable downstream). Neither form carries `set_` aux data. This
shape lets `delete()` consume the model directly with no annotation:
keys-only entities whole-remove and `null` markers detach.

`toSetRequest()` combines the three models into a validated set-request:
itself-created entities get `create`, and entities with update or created
content below get `update`, while delete-only subtrees get `delete` (their
valued singles are nulled into field-deletion markers and their null sets
detach whole fields). Wholesale-deleted entities are expanded into explicit
subtree deletes using full copies saved during `difference()`: every
descendant carries `delete`, keys are copied for matching, childless
entities stay keys-only, and valued singles are nulled so `set()` can empty
them. `annotateDeleteModel()` exposes the delete
side on its own: every entity in the delete model marked `delete` (valued
singles nulled; already-stripped and `null` shapes pass through unchanged),
keeping the executable shapes `delete()` consumes directly. `subtract()`
agrees except that it prunes emptied shells (its conformance properties
compare against the canonicalized tree instead of skipping ambiguous
pairs).

### UPDATE

The `updateModel` tree contains all fields that exist in both trees 
but have had at least one value changed.


# Traversal

When creating each tree, only parts of the tree with
relevant changes are included. This is done by traversing
the trees in a DFS manner, and only connecting relevant 
or necessary nodes to the tree while stepping out.