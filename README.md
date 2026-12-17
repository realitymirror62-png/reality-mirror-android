# Reality Mirror Android — Updated package

This package is based on the project ZIP supplied in this conversation.

## Included changes
- Uses the existing `ic_launcher.png` artwork in the app header and network loading screen.
- Adds a network connection screen with a green progress indicator and a retry action on the home dashboard.
- Reads `image_url` from Supabase captions and displays attached remote images.
- Adds admin controls to create categories and publish captions with optional images.
- Uploads images to the public `reality-mirror-images` bucket (JPG/PNG/WebP, maximum 5 MB).
- Adds admin-only analytics display for active devices seen in the last five minutes and today's app sessions.
- Sends a heartbeat every two minutes while the app process remains alive.
- Adds a WhatsApp-style green chat/phone icon for the WhatsApp contact card.
- Adds a green circular APK download button on the home dashboard.
- Keeps existing local seed captions and app settings.

## Required Supabase setup
Run `reality_mirror_analytics_setup.sql` from the companion download in Supabase SQL Editor.
The project must also already have:
- `captions.image_url` text column
- public bucket `reality-mirror-images` (maximum 5 MB; image/jpeg, image/png, image/webp)
- storage INSERT policy for authenticated Reality Mirror admins
- category INSERT policy for authenticated Reality Mirror admins

## Build
Open the project in Android Studio and run the `assembleDebug` task, or push the files to the repository and use the existing GitHub Actions workflow.

## Important notes
- Analytics counts app sessions and device IDs, not verified unique human accounts.
- "Active users" means distinct app installations reporting within the previous five minutes.
- This package has not been built or tested against your live Supabase project in this environment. Please run the GitHub Actions build and test login, category creation, photo upload and analytics before distributing the APK.
- Only the Supabase publishable key is embedded. Never place a service-role key in the Android app.
