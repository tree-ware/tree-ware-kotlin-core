---
title: "Patch Operator"
layout: "titled"
nav_order: "e"
parent: "Contributor Docs"
---

{% include toc.md %}

# Introduction

The `patch()` operator applies a `Difference` onto a model in-place, turning
the old tree the difference was computed from into the new tree.

# patch() operator

`patch(model, difference)` updates `model` in-place. Both trees must use the
same meta-model. The result is the same as applying
`difference.toSetRequest()` to (a copy of) `model` with `set()` (property-tested
in `PatchProperties`), but it is achieved without a set-request: the create
and update models are merged onto `model` with `union()` (last-writer-wins,
so updates overwrite old values) and the delete model is then removed with
`delete()` (keys-only wholesale entities remove whole members, `null` markers
detach dropped fields, valued singles detach on match, shells retained).
