# NotiFilter

Personal fork of [DoNotNotify](https://github.com/anujja/DoNotNotify) (MIT) that brings back
the notification Inbox of Spren. Package `com.nico.notifilter`, so it installs next to the
official app.

## What it adds

| | Feature |
| --- | --- |
| Rules | **"Masquer" (Hide) rules**, made in the Rules tab with a 4-step wizard: as many apps as you like in one rule (or every app, narrowed by words), everything or group conversations only, optional words, a name. Each rule has its own switch; the tab's master switch pauses all hiding. From History: long-press a notification to add its app to a rule. |
| Inbox | **Inbox tab** (first tab): hidden notifications grouped by app, search. Swipe an entry, or an app's header for its whole group, to **archive** (with Undo); "Archive all" per app or for everything. Tapping an entry opens its app and archives it (Settings → "Show details before opening" brings back the details dialog first). Archived entries move to History (kept 14 days from archiving, marked "Archived", can be put back). Entries left 30 days are archived by themselves. Nothing is ever deleted from the Inbox directly. |
| Notification | **Permanent Inbox notification**: silent, its status-bar icon shows lines in the tray while the Inbox holds something, count per app, 5 latest entries, only "Inbox (N)" on the lock screen, "Pause 1 h" / "Resume" button. Quick-settings tile to pause or resume. The first-start setup requires allowing NotiFilter's notifications; if they are turned off later, the Inbox tab says so, with a button to fix it. |
| Exceptions | One-time codes and priority keywords are always shown, even against a rule. Calls, alarms, media, navigation and running services are never hidden. |
| Advanced | DoNotNotify's content rules (allowlist, stack, throttle) and its prebuilt rules, under Rules → Advanced. Prebuilt rules are never added automatically. Denylist rules are shown as "Hide" rules: what they match also goes to the Inbox. |
| Backup | Hide rules and Inbox settings are part of the export file; V1 files (hidden apps) still import. |

French texts address the user as « vous » throughout (7.4-nf.4), like DoNotNotify and One UI.

Vocabulary: a notification is **shown** (it reaches the notification shade) or **hidden** (it
waits in the Inbox); leaving the Inbox is **archiving**. On first start, V2 turns V1's hidden
apps into rules: "Applis masquées" (everything) and "Groupes masqués" (groups only).

The app still has no INTERNET permission; CI fails the build if one appears.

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
