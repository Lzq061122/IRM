# Room schema fixtures

`com.irm.irm.data.local.db.IrmDatabase/1.json` is the checked-in Room Schema v1 snapshot.
The KSP configuration exports later versions here automatically, and this directory is exposed as
the `androidTest` assets source for `IrmSchemaMigrationHarnessTest`.

When the database version changes, commit the new JSON snapshot, a real fixture generated from the
previous version, and an explicit `Migration`. Do not use `fallbackToDestructiveMigration`.
