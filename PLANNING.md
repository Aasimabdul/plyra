# Plyra UI + Casting Upgrade

## Confirmed implementation direction
- Improve Plyra's existing DLNA/UPnP discovery and retain its working playback/casting architecture.
- Do not replace the casting stack or transplant Castora wholesale. Use Castora only as a reference for discovery behavior after checking compatibility.
- Fix UI alignment and consistency, and improve the app icon based on the recorded source baseline.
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
- Perplexity: read-only audit of Plyra and Castora; audit findings recorded below.
- Claude: UI alignment, layout, and navigation presentation files only.
- Gemini: app launcher icon assets only; do not modify layouts or casting code.
- Casting implementation agent: targeted changes to existing Plyra discovery/UI connection flow only; do not replace the controller or media server.
- DeepSeek: regression test plan and isolated test files; no edits to production files owned by other agents.
- ChatGPT / repository maintainer: coordination, review, integration, and release verification.

## Status
- [x] Integration branch created from `main`.
- [x] Read-only source audit complete: manual URL prompt caller, UI/layout and launcher source baseline, and Castora build/licensing details verified.
- [ ] File ownership and task dependencies approved.
- [ ] UI PR reviewed.
- [ ] Icon/visual assets PR reviewed.
- [ ] Discovery improvement PR reviewed.
- [ ] Integrated build and tests pass.
- [ ] DLNA device test completed.
- [ ] Final PR merged to `main`.
- [ ] Release artifact and tag verified.

## Audit findings
### Plyra: existing architecture and manual URL prompt
- Casting UI/action is in `app/src/main/java/com/simbuild/plyra/MainActivity.kt`: `castMenu()` starts existing discovery and presents the device sheet; it already runs both libVLC renderer discovery and Plyra's own `Dlna.discover(...)`.
- The manual prompt is `MainActivity.addDlnaByAddress()`, called by the `SheetItem("Add DLNA device by address…")` entry inside `castMenu()`. It prompts for a device-description URL, validates it through `Dlna.describe(address)`, then calls the existing `startDlna(renderer)`.
- Existing discovery/controller/server are in `app/src/main/java/com/simbuild/plyra/Dlna.kt`: `Dlna.discover` sends SSDP M-SEARCH for MediaRenderer:1, `describe` reads AVTransport control URLs, `DlnaController` handles AVTransport SOAP actions, and `LocalMediaServer` serves local media to the renderer. Improve discovery in place; don't replace this stack.
- `NetworkActivity.kt` is the network-share browser, not the manual DLNA prompt caller.
- UI source baseline: `app/src/main/res/layout/activity_home.xml` is the library/home screen and bottom tab bar; `app/src/main/res/layout/activity_main.xml` is the playback screen and cast control/banner. Relevant behavior is in `HomeActivity.kt` and `MainActivity.kt`.
- Launcher baseline: manifest uses `@mipmap/ic_launcher`; adaptive icon `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml` uses a navy background and `@drawable/ic_launcher_foreground`; legacy fallback `app/src/main/res/mipmap-anydpi/ic_launcher.xml` is a navy oval with the same foreground. Foreground `app/src/main/res/drawable/ic_launcher_foreground.xml` is a cyan play triangle plus blue vertical bar. Colors are in `app/src/main/res/values/colors.xml`. Source baseline verified; no visual screenshot baseline was available from the repository audit.
- Android build config: `app/build.gradle.kts`, application ID `com.simbuild.plyra`, min SDK 23, target SDK 35, Java 17, libVLC `org.videolan.android:libvlc-all:3.6.5`. This is source inspection, not a claim that a build was run.

### Castora reference: use selectively
- Discovery: `app/src/main/java/com/simbuild/castora/DlnaDiscovery.kt` sends SSDP M-SEARCH for multiple targets on usable network interfaces, holds a Wi-Fi multicast lock, parses renderer descriptions, and filters for AVTransport devices.
- Controller: `app/src/main/java/com/simbuild/castora/DlnaController.kt` uses the discovered service type for SOAP actions. Compare behavior, but retain Plyra's existing controller/media server unless a specific compatibility issue is demonstrated.
- Build config: root `build.gradle.kts` specifies Android Gradle Plugin 8.9.2 and Kotlin 2.2.20; `app/build.gradle.kts` uses compile/target SDK 35, min SDK 24, Java 17, Compose, Google Cast SDK 22.3.0, and NanoHTTPD 2.3.1. `.github/workflows/android.yml` sets up Gradle 8.11.1 and runs `gradle assembleDebug assembleRelease`. A Gradle wrapper was not present in the inspected repository tree; CI installs Gradle directly.
- License: Castora's `LICENSE` is MIT. Preserve copyright/license notices for any reused code and check dependency terms for any library reuse. Plyra's own source is MIT, while its distributed libVLC/VLC components have separate LGPL/GPL obligations documented in `THIRD_PARTY_NOTICES.md`.
- No code has been copied from Castora and no builds or real-device tests are claimed by this source audit.

## Audit review risks and acceptance criteria
- Preserve `Dlna.discover()`, `Dlna.describe()`, `DlnaController`, `LocalMediaServer`, and `addDlnaByAddress()` unless a PR demonstrates a specific, reproducible defect and includes a targeted fix.
- Preserve the manual-address fallback and keep it reachable from the Cast sheet.
- Carry the discovered AVTransport service type through the renderer model and use it consistently in SOAP actions; do not assume every discovered renderer uses `AVTransport:1`.
- Verify multicast-lock acquisition and release, scan cancellation, repeated scans, activity recreation, and sheet dismissal. Prevent duplicate renderer entries and stale callbacks.
- Distinguish a failed or cancelled scan from a successful scan that found no devices; do not present an empty result as proof that the network has no renderers.
- Test audio and video casting separately. Cover local-file playback, queue continuation, pause/resume, seek, stop, disconnect, and reconnect.
- Define renderer-disconnect behavior: distinguish user-initiated stop, renderer power-off, network interruption, and completed playback.
- Keep `LocalMediaServer` scoped to active casting. Retain its random URL token and document that local-network peers may be able to access the currently published media while casting.
- Do not enable global cleartext traffic or replace the socket-based DLNA HTTP path without a dedicated compatibility review and real-renderer validation.
- Use Castora selectively. Do not copy its HTTP transport or description parser wholesale; preserve Plyra's `URLBase` handling and cleartext compatibility approach.
- Define a non-overlapping ownership boundary for `MainActivity.kt`, which contains both player UI and casting logic. Use an agreed method/region handoff or sequential changes to avoid conflicts.
- Require concrete regression gates: documented Android build command, emulator/API level, existing smoke script, mock-renderer assertions, and at least one physical DLNA renderer test before release.
- Require before/after screenshots for every changed layout and launcher-icon resource, using the same device, orientation, theme, and font scale.
- Preserve Castora MIT attribution and license notices for any copied code; review the exact diff before reuse.

## Next implementation gates
1. Assign non-overlapping ownership before coding: Claude owns layout/UI files; Gemini owns launcher resources; casting owner owns `MainActivity.kt` discovery integration and only the specifically agreed `Dlna.kt` changes; DeepSeek owns tests/test plan.
2. Improve discovery coverage in the existing Plyra implementation (for example, additional SSDP targets and robust interface selection) while preserving the current manual-address fallback.
3. Validate no regressions in local playback, playlists/navigation, device selection, casting state, and stop/resume behavior.
4. Run the actual Android build and automated tests, then test discovery and playback against a real DLNA renderer before release.

## Audit report
The source audit is complete for the requested verification gates. Visual screenshots, a local build, and real-device discovery/playback remain separate validation tasks and are not represented as completed.
