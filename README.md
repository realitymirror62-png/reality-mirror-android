# Reality Mirror Ultimate Edition

A native Android starter app for Reality Mirror.

## Included in this project
- User-provided Reality Mirror launcher icon
- Bengali-first interface with English language toggle
- Dashboard with caption/category/favorite counts
- Caption library with search
- Sample Bengali captions with emojis
- Favorite/save, copy, and Android share actions
- Local caption admin demo: add and delete captions on this device
- Dark/light theme toggle
- WhatsApp contact: https://wa.me/8801885870363
- Link to the current Reality Mirror website
- GitHub Actions workflow to build a debug APK

## Build APK
1. Extract this ZIP.
2. Upload the contents of this folder to the root of your GitHub repository, replacing files with the same names. Remove obsolete root-level files from the earlier WebView project (such as `MainActivity.kt`, `AndroidManifest.xml`, and `android-build.yml`) after confirming the new `app/` and `.github/workflows/` folders are present.
3. Commit to the `main` branch.
4. Open the Actions tab and run **Build Reality Mirror Ultimate APK** if it did not start automatically.
5. Download the artifact `reality-mirror-ultimate-debug-apk` after the workflow succeeds.

## Important scope and security notes
This project includes a local on-device admin demo. It is not a secure online admin panel and does not sync content/favorites between devices. Secure admin accounts, shared cloud caption management, remote notifications, analytics, and synchronized favorites require a backend service and credentials. The app has not been built or device-tested in this environment; GitHub Actions will perform the first build. The generated APK is a debug APK for testing, not a Play Store-signed release.

## Supabase connection (December 2026 update)

This build now attempts to load active captions from the configured Supabase project and includes Supabase Auth admin sign-in plus online caption publishing. The app uses only the public publishable key; never add a `service_role` key to Android or website code.

- Public caption reads use the existing RLS policy.
- Admin sign-in checks `is_reality_mirror_admin()` before showing the admin editor.
- Publishing requires an existing category name in `public.categories`.
- If the network is unavailable, the app falls back to the bundled demo captions.
- Admin sessions currently store the access token locally; Supabase access tokens expire, so an expired session may require signing in again. Refresh-token renewal is not implemented in this initial integration.

Before release, test the GitHub Actions build and verify the app against the Supabase project. This package is source code, not a verified APK.
