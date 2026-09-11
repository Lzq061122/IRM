package com.irm.irm.data.local.db

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Version-one fixture smoke test. Future migrations must extend this class with a
 * checked-in old database fixture and explicit Migration objects; the helper will
 * validate the destination against app/schemas rather than merely opening SQLite.
 */
@RunWith(AndroidJUnit4::class)
class IrmSchemaMigrationHarnessTest {
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        IrmDatabase::class.java.name,
        FrameworkSQLiteOpenHelperFactory(),
    )

    @Test
    fun versionOneSchemaFixtureCreatesAndValidates() {
        helper.createDatabase(TEST_DB, IrmDatabase.VERSION).close()
        helper.runMigrationsAndValidate(TEST_DB, IrmDatabase.VERSION, true).close()
    }

    private companion object {
        const val TEST_DB = "irm-schema-v1-fixture"
    }
}
