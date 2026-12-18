## Summary
<!-- Describe what this PR changes and why it improves BGAV: Background Video Recorder. -->

## Related Issue
Closes #

## Verification Checklist
- [ ] `.\gradlew :app:printVersionInfo testFossDebugUnitTest testPlaystoreDebugUnitTest assembleFossDebug assemblePlaystoreDebug` passes locally.
- [ ] Zero network permissions (`INTERNET` / `ACCESS_NETWORK_STATE`) added; `playstore` flavor has zero `MANAGE_EXTERNAL_STORAGE`.
- [ ] UI changes work cleanly in System, Light, Dark, and Material You dynamic themes.
- [ ] Original Creator attribution (`Jinsu / @jinsu-2005`) in `LICENSE`, `NOTICE`, `AUTHORS.md`, SPDX headers, and the in-app About legal screen remains intact.

## Contributor License Agreement (CLA) & DCO
- [ ] **I confirm that this contribution is my original work and I agree to the Individual Contributor License Agreement (CLA) in [CONTRIBUTING.md](CONTRIBUTING.md)**, retaining copyright to my changes while granting Jinsu (`@jinsu-2005`) perpetual rights to distribute and maintain this contribution in official BGAV releases under `GPL-3.0-or-later`.
