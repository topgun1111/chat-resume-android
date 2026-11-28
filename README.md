# Chat Resume for Android

Chat Resume reopens saved ChatGPT conversations using your Android browser. Conversation links and names stay on the phone. Your browser handles sign-in with your usual ChatGPT account.

## Use on your phone

1. Open ChatGPT from Chat Resume and sign in with your usual account.
2. Open a conversation. Use the browser's **Share** option and choose **Save to Chat Resume**. You can also copy the conversation address from the browser and paste it into the app.
3. Tap **Resume conversation** in the app or long-press the launcher icon and choose **Resume last chat**, if your launcher supports shortcuts.

Each new conversation must be saved explicitly. Use the browser's share menu so the saved address opens the signed-in thread. The ChatGPT website's separate share feature creates a snapshot link. Chat Resume stores up to 30 conversations and lets you rename or remove them. It restores the conversation address after a force stop, fold or process restart. The website controls whether a draft or pending response survives.

## Install and update

Download `Chat-Resume.apk` from [GitHub Releases](https://github.com/topgun1111/chat-resume-android/releases). Chat Resume offers a partial update on Wi-Fi or mobile data when GitHub Releases has a smaller patch for the exact APK currently installed. It verifies the source hash, download hash, reconstructed APK, version, package name and signing certificate. Android shows its usual confirmation screen. If a patch is unavailable or fails, the app offers the full APK. The first release has no earlier APK to patch.

Android 9 or newer is required. The Preview build installs separately and has automatic updates disabled.

## Build and publish

Use JDK 17, Gradle 8.9 and Android SDK 35. GitHub Actions runs compilation, lint and the link/patch smoke test.

```sh
gradle assembleDebug lintDebug
tools/test.sh
```

To publish, create a dedicated signing key once. Supply the base64-encoded PKCS12 keystore as the repository Actions secret `ANDROID_SIGNING_KEY_BASE64` and its password as `ANDROID_SIGNING_PASSWORD`. The store and alias password should be identical, and the key alias must be `chat-resume`. Keep an offline copy of the original signing key for future updates.

```sh
keytool -genkeypair -storetype PKCS12 -keystore chat-resume-signing.p12 \
  -alias chat-resume -keyalg RSA -keysize 3072 -validity 10000 \
  -dname "CN=Chat Resume Android"
```

With an authorized GitHub CLI on your phone or computer, upload the key without printing its contents and enter the password when prompted.

```sh
base64 < chat-resume-signing.p12 | gh secret set ANDROID_SIGNING_KEY_BASE64 -R topgun1111/chat-resume-android
gh secret set ANDROID_SIGNING_PASSWORD -R topgun1111/chat-resume-android
```

Open **Actions → Android → Run workflow** on `main` and enable **Publish a signed APK to GitHub Releases**. Before subsequent releases, increase both the semantic version and the integer Android version code in `version.properties`. The build adds the first eight characters of the commit SHA to the installed version name. The workflow creates patch candidates for up to five previous releases and publishes the APK, manifest and worthwhile patches as release assets.

Chat Resume is an independent companion for the ChatGPT website.
