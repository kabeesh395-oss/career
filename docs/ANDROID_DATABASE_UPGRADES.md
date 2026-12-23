# Android database updates

The Android build with version code 3 upgrades Career Hub's Room database from version 7 to version 8. The migration preserves existing records, scopes audit rule keys by workspace, and adds nullable reply fields to past interview answers. Upgrades from versions 5 and 6 use the registered migration chain. A missing migration now stops database opening instead of wiping records.

Do not install or distribute a version-7 build over a database already upgraded to version 8. Android normally prevents installing a build with a lower version code, but an older APK can still be forced onto a development device. Previously distributed builds cannot be changed and may wipe data because they use destructive fallback. If a rollback is needed, ship a new build with a higher version code that still supports database version 8. Test migrations with disposable data rather than trying a downgrade on a real account.
