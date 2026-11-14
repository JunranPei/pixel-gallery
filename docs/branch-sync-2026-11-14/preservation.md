# Branch 2: synchronize current shared functionality

Target: `feature/multi-entry-alias`. Source: `feature-3` at `7833d38f6d91bc1b2fb187b9733232bdaef7c55c`.
Original target: `4a414615e873092e440ffcb9d50fc440716ad919`. Common ancestor: `7e6bec97bd9c6ebc5a4351e7115d3cb2a6ba5542`.

The synchronization applies shared path changes and reviews overlapping changes
individually. It preserves branch-local implementations and deletions. It does
not replace the complete target tree with the source branch.

## Preserved branch behavior

- Production package `com.pixel.gallery.shortcuts`; launcher policy: standard; explicit shortcut documents.
- Four release ABIs/universal output support and uncompressed native packaging.
- Original diagnostic package IDs and persistent cold-read test preferences.
- Addressable JPEG v8/PNG indexes, fit-preview loaders, generation invalidation,
  upgrade/rebuild controls, stored sample selection and source-miss coordination.
- Isolated JPEG 3.2 indexed core and JPEG 3.1.3 fit-preview core.
- Index relocation on vault restore, final transfer reconciliation and search
  focus behavior.
- Original local deletions and `docs_archive` gitlink.

## Shared updates

- Collection ordering/pinning, group operations, illustrations and custom covers.
- Retained page/window state, stable saved-state keys and viewer recovery.
- Low-memory JPEG exact-fit decoding and on-demand album duplicate collection.
- Viewer opening effects and immediate handoff from the cover to drawn detail.
- Current video PiP, return handling, background audio and mute controls.
- Full-height scrollbar, shared interaction/motion changes and opt-in diagnostics.
- Version 4.3.6.9 with this branch's existing suffix; base code 2086.

## Audit

`original-inventory.json` records all 150 local paths against the
real common ancestor. `decisions.json` records changed local files, exact
reviewed blobs and behavior preservation. Unchanged blobs and local deletions
are checked separately. See `verification.md` for commands, evidence and the
actual runtime scope.

Branch 2 keeps the custom_shortcuts JSON key, shortcut IDs, labels, icon directory,
pin/remove APIs, launch extras and unique document URIs. The shortcut-manager
route also gets a stable saved-state key in the new retained page implementation.
