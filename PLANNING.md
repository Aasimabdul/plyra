# Plyra UI + Casting Upgrade

## Confirmed implementation direction
- Improve Plyra's existing DLNA/UPnP discovery and retain its working playback/casting architecture.
- Do not replace the casting stack or transplant Castora wholesale. Use Castora only as a reference for discovery behavior after checking compatibility.
- Fix UI alignment and consistency, and improve the app icon based on the existing UI/asset baseline.
- Preserve music playback, playlists, navigation, existing DLNA controller and local media server unless a verified bug requires a targeted change.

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
- Perplexity: read-only audit of Plyra and Castora; report exact paths, caller flow, dependencies, build and license evidence.
- Claude: UI alignment, layout, and navigation presentation files only, after the UI baseline is recorded.
- Gemini: app launcher icon assets only; do not modify layouts or casting code.
- Casting implementation agent: targeted changes to existing Plyra discovery/UI connection flow only, after caller and protocol path are verified.
- DeepSeek: regression test plan and isolated test files; no edits to production files owned by other agents.
- ChatGPT / repository maintainer: coordination, review, integration, and release verification.

## Status
- [x] Integration branch created from `main`.
- [ ] Perplexity audit complete — keep open until the manual URL prompt's exact caller/flow, UI and launcher asset baseline, and Castora build/licensing details are all recorded below.
- [ ] File ownership and task dependencies approved.
- [ ] UI PR reviewed.
- [ ] Icon/visual assets PR reviewed.
- [ ] Discovery improvement PR reviewed.
- [ ] Integrated build and tests pass.
- [ ] DLNA device test completed.
- [ ] Final PR merged to `main`.
- [ ] Release artifact and tag verified.

## Preliminary repository evidence (not a completed audit)
### Plyra
- Android entry point: `app/src/main/java/com/simbuild/plyra/HomeActivity.kt`; player: `MainActivity.kt`.
- Existing DLNA implementation: `app/src/main/java/com/simbuild/plyra/Dlna.kt` contains SSDP discovery (`Dlna.discover`), renderer description parsing, AVTransport controls, and the temporary local media server. Prefer extending this existing architecture.
- Network browser activity: `app/src/main/java/com/simbuild/plyra/NetworkActivity.kt`; this handles network-share browsing, and must not be assumed to be the DLNA URL prompt caller.
- Current launcher baseline: manifest uses `@mipmap/ic_launcher`; adaptive icon is `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml` with navy background and `@drawable/ic_launcher_foreground`; foreground is `app/src/main/res/drawable/ic_launcher_foreground.xml` (cyan play triangle plus blue vertical bar). Confirm legacy density assets and screenshot/layout baseline before visual changes.
- App build config: `app/build.gradle.kts`, application ID `com.simbuild.plyra`, min SDK 23, target SDK 35, JDK 17; dependency `org.videolan.android:libvlc-all:3.6.5`.
- Manual renderer URL prompt caller is still **unverified**. Trace the cast button/action from the actual screen to its dialog/URL handling and discovery entry point before assigning implementation files.

### Castora reference (inspect only; do not transplant wholesale)
- Discovery reference: `app/src/main/java/com/simbuild/castora/DlnaDiscovery.kt`; it sends SSDP M-SEARCH for multiple targets on usable interfaces, holds a Wi-Fi multicast lock, parses renderer descriptions, and returns AVTransport devices.
- Controller reference: `app/src/main/java/com/simbuild/castora/DlnaController.kt`; its service-type-aware SOAP commands are useful for comparison, but Plyra already has its own controller and media server.
- Build evidence: `app/build.gradle.kts` uses Android Gradle Plugin 8.9.2 (root `build.gradle.kts`), Kotlin 2.2.20, compile/target SDK 35, min SDK 24, Java 17, Compose, Google Cast SDK 22.3.0, and NanoHTTPD 2.3.1. `.github/workflows/android.yml` sets up Gradle 8.11.1 and runs `gradle assembleDebug assembleRelease`. A Gradle wrapper file was not found at the expected path; verify whether the repo intentionally relies on CI-installed Gradle.
- License evidence: Castora has an MIT `LICENSE`. Before copying code, retain attribution/license notices and check any dependencies relevant to the copied code. Plyra's own code is MIT, but its distributed libVLC/VLC components have separate LGPL/GPL obligations documented in `THIRD_PARTY_NOTICES.md`.

## Audit completion gate
Do not mark the audit complete until all are documented:
1. Exact UI action and caller that currently opens/requests a manual renderer URL, including source path and function.
2. UI baseline: relevant screen/layout files and launcher resources across adaptive and legacy density variants; capture current screenshots if available.
3. Castora build path verified (wrapper availability, CI Gradle version, plugin/Kotlin versions, required dependencies) and licensing checked for any code intended to be reused.
4. Recommended non-overlapping ownership boundaries and test plan.

## Audit report
Paste the remaining verified caller-flow and UI-baseline findings here. Keep implementation targeted to Plyra's existing architecture.
