# iOS / App Store assessment

Not uploaded. Cannot be built or submitted from this Linux environment.

Needs:
- Mac with Xcode (App Store submission requires macOS tooling)
- Apple Developer Program membership (US$99/year)
- App Store Connect listing, privacy labels (Data Not Collected), screenshots

Options:
1. Native SwiftUI rewrite — app is tiny (one screen, one filter), est. half a day on a Mac. Best polish, matches reference app simplicity.
2. Cross-platform (Flutter / React Native / Kotlin Multiplatform) — one codebase for Android + iOS, but heavier than this app needs; still requires Mac + Xcode to build/sign/submit iOS.
3. Cloud Mac CI (e.g. Codemagic, GitHub Actions macOS runners) — build/sign iOS without owning a Mac, still needs Apple Developer account and certificates.

Recommendation: ship Android first, gauge interest, then SwiftUI port via cloud Mac CI if warranted.
