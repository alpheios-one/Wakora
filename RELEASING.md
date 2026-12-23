# Releasing Wakora

Every merge to `main` that changes the app is released to Google Play automatically. Nobody
uploads a bundle by hand.

## The flow

1. **Pull request.** Change the app on a branch and open a pull request against `main`.
   - If the app changes (anything under `app/`, `gradle/` or the Gradle build files), add an entry
     for the new version at the top of the version history in all six languages, in
     [`distribution/changelog/`](distribution/changelog): `## <version> | <date>` and one `- ` line
     per change, written for users. The app shows this history under Settings, What's new, and
     once after an update. Then run `python3 tools/whatsnew.py`: it writes the release notes for
     Google Play, [`distribution/whatsnew/`](distribution/whatsnew), from the newest entry (at most
     500 characters each). Never edit those files by hand.
   - For a release that users notice, raise `versionName` in `app/build.gradle.kts`
     (for example `0.2.1` to `0.3.0`). The version code is set automatically.
   - Changes to documentation, the website in `docs/` or this file are not released.
2. **Checks.** The [CI workflow](.github/workflows/ci.yml) runs the unit tests and lint, and fails
   if the app changes but a release note file was not updated, or if the release notes do not
   match the newest history entry and `versionName`.
3. **Merge.** After the merge the [release workflow](.github/workflows/release.yml):
   - sets the version code to the number of commits on `main`, so it always grows;
   - runs the unit tests and lint again and builds the signed release bundle, including the
     R8 mapping file and the native debug symbols;
   - uploads it to the closed test track on Google Play with the release notes and sends it to
     Google for review;
   - creates a GitHub release `v<versionName>-<versionCode>` with the notes and the uploaded
     bundle attached, as the record of what was released.
4. **Review.** Google usually reviews a closed test release within minutes to hours. Testers then
   get the update from Google Play.

The workflow can also be started by hand under *Actions → Release to Google Play → Run workflow*,
for example to repeat a failed upload.

## What the workflow needs

The release job runs in the GitHub environment `google-play` and reads these secrets:

| Secret | Content |
| --- | --- |
| `UPLOAD_KEYSTORE_BASE64` | The upload key store (`.jks`), base64 encoded |
| `UPLOAD_STORE_PASSWORD` | Password of the key store |
| `UPLOAD_KEY_PASSWORD` | Password of the key `upload` |
| `PLAY_SERVICE_ACCOUNT_JSON` | JSON key of the Google Cloud service account |

The service account is invited in the Play Console under *Users and permissions* with access to
Wakora only, and with the permission to release to testing tracks. Secrets are not passed to
workflows that run for pull requests from forks.

## When something fails

- **Release notes check fails:** update the files in `distribution/whatsnew/` in the pull request.
- **Upload fails:** the run log of the release workflow shows the answer from Google Play. Fix the
  cause and run the workflow again by hand; it builds a new version code only if `main` has a new
  commit, so a repeated run of the same commit reuses the code that failed to upload.
- **Signing fails:** check the four secrets above. The upload key itself never changes; if it is
  lost, Google Play support can reset it.

## Changing what a backup holds

A backup (Settings, Back up) holds all alarms and settings as JSON, with the app version that wrote it.
Files made with any released version must stay readable, so every change to `Alarm`, `AppSettings`
or `Backup` that ends up in the file gets an entry in
[`BackupChanges`](app/src/main/kotlin/app/wakora/data/BackupChanges.kt): the version, the date and
what changed. Never edit or remove a released entry.

- **A field is added:** an entry is enough. Older files read it as its default.
- **A field is renamed, moved or changes its meaning:** the entry also gets a `migrate` step that
  rewrites older files, and `Backups.FORMAT` goes up by one, so older apps can tell that a file needs
  more than they know.

A `migrate` step must leave data that is already current unchanged (rename a field only where the
old name is still there): the same steps also upgrade the data stored on the phone, see below.

When a backup is restored, the app reads the version it was made with, applies the steps since then
in order and tells the user which version made the file. `BackupMigrationTest` keeps a real file of
the first backup version and checks that it still reads correctly.

After an update, the alarms and settings stored on the phone get the same steps before any store
opens ([`StoredDataUpgrade`](app/src/main/kotlin/app/wakora/data/StoredDataUpgrade.kt)): they are put
together in a backup's layout, the steps since the version noted in `datastore/data-version` are
applied, and the parts are written back. Stores without that note get every step.

## Store listing

The Play Store listing (title, short and full description) lives in `distribution/listing/<locale>/`
for all six languages. Every pull request checks it against the change and extends it where users
would search for something new (see CLAUDE.md); `python tools/listing.py --check`, also run in CI,
keeps the texts complete and within the limits of the Play Console (30, 80 and 4000 characters).
The texts are not uploaded by the pipeline: enter them in the Play Console (Grow, Store presence,
Main store listing, and each translation) when they changed.
