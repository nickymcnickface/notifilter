# NotiFilter

Personal fork of [DoNotNotify](https://github.com/anujja/DoNotNotify) (MIT) that brings back
the notification Inbox of Spren. Package `com.nico.notifilter`, so it installs next to the
official app.

## What it adds

| | Feature |
| --- | --- |
| F1 | **Hidden apps**: tick apps; their notifications skip the shade and go to the Inbox. Also from History (long-press a notification, or the app's group). |
| F2 | **Permanent Inbox notification**: silent, count per app, 5 latest entries, only "Inbox (N)" on the lock screen, "Pause 1 h" / "Resume" button. |
| F3 | **Inbox tab** (first tab, replaces Blocked): grouped by app, swipe to delete with Undo, "Clear inbox", search, 14-day retention (1–30). Rule-blocked notifications land here too. |
| F4 | **Groups only** per hidden app: group chats go to the Inbox, private messages still show. |
| F5 | **Exceptions**: one-time codes and priority keywords always reach the shade. Calls, alarms, media, navigation and running services are never hidden. |
| F6 | **Quick-settings tile** to pause or resume hiding; hidden apps and Inbox settings are included in the export file. |

Everything from DoNotNotify (rules, Stack, Throttle, History) still works. The app still has no
INTERNET permission; CI fails the build if one appears.

## Build and release

`.github/workflows/build-notifilter.yml` runs the unit tests and a release build on every push
and pull request, and checks the APK's permissions. On `main`, with the signing secrets set, it
publishes a signed APK and `SHA256SUMS.txt` as a GitHub Release `v<versionName>`.

Version: `versionName` = upstream version + `-nf.<n>`; `versionCode` = upstream code × 100 + n.
Bump both for each release so the APK installs over the previous one.

### Signing key (once)

Generate it yourself; it never goes into the repository. On Windows, `keytool` comes with any
JDK (`winget install --id EclipseAdoptium.Temurin.17.JDK -e`, then reopen PowerShell):

```powershell
keytool -genkeypair -keystore notifilter.jks -storetype PKCS12 -alias notifilter `
  -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=NotiFilter"
[Convert]::ToBase64String([IO.File]::ReadAllBytes("$PWD\notifilter.jks")) | Set-Clipboard
```

(`$PWD\` matters: .NET does not follow PowerShell's current folder.)

Then in GitHub → Settings → Secrets and variables → Actions, add:

| Secret | Value |
| --- | --- |
| `NF_KEYSTORE_B64` | the clipboard (base64 of `notifilter.jks`) |
| `NF_KEYSTORE_PASSWORD` | the password typed for keytool |
| `NF_KEY_ALIAS` | `notifilter` |
| `NF_KEY_PASSWORD` | the same password (PKCS12 uses one password) |

Keep `notifilter.jks` and its password offline: without them, an update can only be installed
after uninstalling NotiFilter.

## Syncing with DoNotNotify

NotiFilter code lives in its own files where possible (`HidingPolicy`, `InboxNotifier`,
`NotiFilterSettings`, `InboxScreen`, `strings_notifilter.xml`…); changes to upstream files are
marked `NotiFilter`. Merge a new upstream version through a dedicated pull request.
