# Reality Mirror Android wrapper

This Android WebView app opens the existing live Reality Mirror website:
https://singular-squirrel-300464.netlify.app/

## Build APK with GitHub Actions
Upload the **contents of this folder** to the root of a GitHub repository, keeping the `.github` folder. Push to `main`, or open Actions and run **Build Reality Mirror APK** manually. The debug APK is uploaded as an Actions artifact named `reality-mirror-debug-apk`.

This project is a basic online WebView wrapper. It is not a signed Play Store release and does not create an AAB. Internet access is required. The app displays the features currently available on the live website; it does not independently add secure admin authentication, cloud user accounts, likes/favorites syncing, media upload, or AdMob. The current site's demo admin is client-side and is not secure for public production use.
