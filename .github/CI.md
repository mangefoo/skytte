# CI: Release APK → Firebase App Distribution

The [`Release APK`](workflows/release-apk.yml) workflow has two jobs:

- **`build`** — runs on **every branch push** (and manual dispatch). Builds a **signed release
  APK** with JDK 17 + Android SDK 36 (`./gradlew assembleRelease`) and attaches it to the run
  as the `release-apk` workflow artifact. This is the CI signal that a branch builds.
- **`distribute`** — publishes that APK to **Firebase App Distribution** and posts to Slack
  (only if `SLACK_WEBHOOK_URL` is set). How it runs depends on the ref:
  - **`main`** publishes **automatically** (the job targets the unprotected `Firebase`
    environment).
  - **Any other branch** is **manually gated**: the job targets the `Firebase-branch`
    environment, whose *required reviewers* rule pauses the run as **Waiting** until you
    approve it on the run's page (**Review deployments → Firebase-branch → Approve and
    deploy**). Rejecting (or just leaving it) means nothing is published — the built APK is
    still available as the artifact.

Testers get an email and install through the Firebase *App Tester* app after a distribution.

The workflow does nothing useful until the secrets/variables below exist.

---

## Required secrets and variables

A Variable is read with `vars.*`, a Secret with `secrets.*` — they are *not* interchangeable.

> The build job only sees the `Release` values because it declares `environment: Release`. If
> the name doesn't match, the references resolve to empty strings at runtime — which surfaces
> as a corrupt keystore (`Tag number over 30 is not supported`) or an empty alias (`No key
> with alias '' found`). Also make sure each value is in the right section: something added as
> a **Variable** is invisible to `secrets.*`, and vice versa.

### `Release` environment (used by `build`)

Created under **Settings → Environments**. Must have **no required reviewers and no
deployment-branch restriction** — branch builds run against it on every push, and a gate here
would block them. The manual gate belongs on `Firebase-branch` below.

Secrets:

| Secret | What it is |
| --- | --- |
| `RELEASE_KEYSTORE_BASE64` | Your release keystore, base64-encoded (see below) |
| `RELEASE_KEYSTORE_PASSWORD` | The keystore (store) password |
| `RELEASE_KEY_PASSWORD` | The key password (often the same as the store password) |
| `GOOGLE_SERVICES_JSON` | The app's `google-services.json` contents, pasted as-is (required to build) |

Variables:

| Variable | What it is |
| --- | --- |
| `RELEASE_KEY_ALIAS` | The key alias inside the keystore (e.g. `skytte`) |

### Repository-level (used by `distribute`)

These live under **Settings → Secrets and variables → Actions** (the *Repository* tab, not an
environment), so the distribute job can read them regardless of which gate environment it
targets:

Secrets:

| Secret | What it is |
| --- | --- |
| `FIREBASE_SERVICE_ACCOUNT` | The Firebase service-account JSON key, pasted as-is |
| `SLACK_WEBHOOK_URL` | *(optional)* Slack Incoming Webhook URL for release notifications |

Variables:

| Variable | What it is |
| --- | --- |
| `FIREBASE_APP_ID` | The Firebase Android **App ID** (`1:NNN:android:XXX`) |
| `FIREBASE_GROUPS` | The tester group alias to distribute to (e.g. `testers`) |

### Gate environments (no values, just protection rules)

The distribute job picks its environment from the ref, so the environments carry no secrets —
they exist purely for their protection rules:

- **`Firebase`** — targeted by `main` builds. **No protection rules** → publishes
  automatically.
- **`Firebase-branch`** — targeted by all other branches. Enable **Required reviewers** and
  add yourself — that checkbox *is* the manual publish gate.

---

## 1. Create the signing keystore

Generate a keystore (keep this file safe and **never commit it** — `.gitignore` already
excludes `*.keystore`/`*.jks`). Use the same value for the store and key passwords if you
want to keep it simple.

```bash
keytool -genkeypair -v \
  -keystore release.keystore \
  -alias skytte \
  -keyalg RSA -keysize 2048 -validity 10000
```

Then base64-encode it **to a single line** and put the result in `RELEASE_KEYSTORE_BASE64`.
Encode into a file and copy from the file — do **not** select wrapped base64 out of the
terminal, as dropped/added characters corrupt the keystore (`Tag number over 30 is not
supported` at build time):

```bash
# Encode to one line (works on macOS and Linux):
openssl base64 -A -in release.keystore -out keystore.b64

# Verify it round-trips to a readable keystore BEFORE pasting:
base64 -d keystore.b64 > /tmp/check.keystore
keytool -list -keystore /tmp/check.keystore      # should list your 'skytte' alias

# Copy the file contents into the RELEASE_KEYSTORE_BASE64 secret:
#   macOS:  pbcopy < keystore.b64
#   Linux:  xclip -selection clipboard < keystore.b64   (or open keystore.b64 and copy all)
```

Set the other three secrets to match what you entered above:
`RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS` (e.g. `skytte`), `RELEASE_KEY_PASSWORD`.

> Keep `release.keystore` and its passwords backed up somewhere safe. If you lose them you
> cannot ship an update that the same users can install over the existing app.

---

## 2. Set up the Firebase app

1. At [console.firebase.google.com](https://console.firebase.google.com/) create (or choose) a
   Firebase project.
2. Add an **Android app** with package name `se.mindphaser.skytte`, then **download
   `google-services.json`**. The app now uses Firestore + Auth, so this file is required at build
   time (the google-services Gradle plugin fails without it). Keep it at `app/google-services.json`
   locally (git-ignored); paste its contents into the `GOOGLE_SERVICES_JSON` secret for CI (the
   *Write google-services.json* workflow step writes it back out before `assembleRelease`).
3. Copy the **App ID** from **Project settings → Your apps** (format `1:NNNNNN:android:XXXX`) and
   put it in the `FIREBASE_APP_ID` variable.
4. **Enable Firestore** (Build → Firestore Database → Native mode) and **enable Google** as a
   sign-in provider (Build → Authentication → Sign-in method → Google). Enabling Google creates the
   OAuth web client that the plugin exposes as `default_web_client_id` (used by `AuthManager`).
   Deploy the security rules in `firestore.rules` with `firebase deploy --only firestore:rules`.

## 3. Enable App Distribution and a tester group

1. **Release & Monitor → App Distribution → Get started.**
2. Create a **tester group** (e.g. `testers`) and add your own email as a tester.
3. Put the group's **alias** in the `FIREBASE_GROUPS` variable (e.g. `testers`).

## 4. Create the Firebase service account

The service account lives in the Google Cloud Console
([console.cloud.google.com](https://console.cloud.google.com/), same project as Firebase) →
**IAM & Admin → Service Accounts**.

1. Create a service account (or pick an existing one).
2. Grant it the **Firebase App Distribution Admin** role.
3. Open it in console.cloud.google.com Service Accounts → **Keys → Add key → Create new key 
   → JSON**, then copy the downloaded file's entire
   contents (the whole `{ … }` object — e.g. `pbcopy < key.json`) into the
   `FIREBASE_SERVICE_ACCOUNT` secret. The workflow points the Firebase CLI at it via
   `GOOGLE_APPLICATION_CREDENTIALS`. Treat the file as a credential and delete it afterwards.

## 5. Slack notifications (optional)

To get a ✅/❌ message in Slack for each release build:

1. In Slack, create (or pick) an app at [api.slack.com/apps](https://api.slack.com/apps) →
   **Incoming Webhooks** → enable → **Add New Webhook to Workspace** → choose the channel.
2. Copy the webhook URL into the `SLACK_WEBHOOK_URL` **repository** secret.

The message includes the build id (`<run>-<sha>`), a link to the workflow run, and the commit
message. If the secret isn't set, the workflow simply skips the notification.

---

## Running it

- **Push to `main`:** `build` runs, then `distribute` publishes to App Distribution
  automatically.
- **Any other branch push:** `build` runs, then the run pauses as **Waiting** on the
  `Firebase-branch` environment. Approve it (**Review deployments**) to publish the branch
  build to testers, or leave it/reject to skip publishing — the signed APK is still attached
  as the `release-apk` artifact either way.
- **Manual:** Actions → **Release APK** → **Run workflow** (pick any branch). Same rules:
  `main` publishes directly, other branches wait for approval.

After a green `distribute` job the build appears in the Firebase console under **App
Distribution** and your testers get an email/notification (install via the Firebase *App
Tester* app).

## Local release build (optional)

You can reproduce the signed build locally by pointing the same env vars at a keystore file:

```bash
RELEASE_KEYSTORE_PATH=/path/to/release.keystore \
RELEASE_KEYSTORE_PASSWORD=… \
RELEASE_KEY_ALIAS=skytte \
RELEASE_KEY_PASSWORD=… \
./gradlew assembleRelease
# output: app/build/outputs/apk/release/app-release.apk
```

Without these env vars the release build is left unsigned; debug builds are unaffected.
