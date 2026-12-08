# Plyra UI + Casting Upgrade

## Goal
- Fix UI alignment and improve screen consistency.
- Improve the Plyra app icon and visual design.
- Replace manual DLNA/UPnP renderer URL entry with automatic local-network discovery where supported.
- Inspect Aasimabdul/Castora and reuse only verified compatible implementation.
- Preserve existing music playback, playlists, navigation, and app identity.

## Coordination rules
- `main` remains the stable release branch.
- Integrate reviewed work through `integration/plyra-ui-cast`.
- Each coding agent works on a separate branch and owns an explicitly assigned file group.
- No direct pushes to `main`.
- Do not edit another agent's owned files without coordinating first.
- Every PR must describe changed files, behavior, and actual build/test results.
- Never claim tests passed unless they were executed.
- Do not create a release until the integrated build and regression checks pass.

## Proposed task owners
- Perplexity: read-only audit of Plyra and Castora; report exact paths and dependencies.
- Claude: UI alignment, layout, and navigation presentation files.
- Gemini: app icon and separately assigned visual assets.
- Casting implementation agent: DLNA/UPnP discovery and connection files, after Castora audit.
- DeepSeek: regression test plan and isolated test files.
- ChatGPT / repository maintainer: task coordination, PR review, integration, and release verification.

## Status
- [x] Integration branch created from `main`.
- [ ] Perplexity audit complete.
- [ ] File ownership and task dependencies approved.
- [ ] UI PR reviewed.
- [ ] Icon/visual assets PR reviewed.
- [ ] Casting PR reviewed.
- [ ] Integrated build and tests pass.
- [ ] DLNA device test completed.
- [ ] Final PR merged to `main`.
- [ ] Release artifact and tag verified.

## Audit report
Paste the verified Perplexity audit findings here before implementation begins.
