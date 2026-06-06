/*
 * Copyright (C) 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.tunable.verification

import android.content.ContentResolver
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor.AutoCloseInputStream
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import android.provider.Settings
import android.util.Base64
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.systemui.shared.Flags.FLAG_TUNABLE
import com.android.tunable.TunableRegistry
import com.android.tunable.createTunableRegistry
import com.android.tunable.impl.TunableDefinitionImpl
import com.google.common.truth.Truth.assertThat
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class TunableVerificationTest {

    @get:Rule val setFlagsRule = SetFlagsRule()

    interface TunableTestScope : CoroutineScope {
        val context: Context
        val valueSettingName: String

        fun putSettingsString(key: String, value: String)

        fun getSettingsString(key: String): String?

        fun createRepository(): TunableRegistry

        fun clearSettings()

        fun runCurrent()
    }

    fun runTunableTest(testCode: TunableTestScope.() -> Unit) {
        val testScope = TestScope()
        with(TunableTestScopeImpl(testScope)) {
            clearSettings()
            try {
                testCode()
            } finally {
                clearSettings()
            }
        }
    }

    @Test
    @EnableFlags(FLAG_TUNABLE)
    fun getTunable_initializesWithGeneratedDefaultValue() = runTunableTest {
        val repository = createRepository()
        // VerificationConfigTunable is the generated class from our tool chain
        val state = repository.getTunable(VerificationConfigTunable.definition)

        // Verify it loaded the default value defined in verification_config.defaults.txtpb (42.0)
        assertThat(state.value.testValue).isEqualTo(42f)
        repository.dispose()
    }

    @Test
    @EnableFlags(FLAG_TUNABLE)
    fun getTunable_writesSchemaAndValueToSettings() = runTunableTest {
        val repository = createRepository()
        val definition = VerificationConfigTunable.definition
        repository.getTunable(definition)
        runCurrent()

        val storedValue = getSettingsString(valueSettingName)

        assertThat(storedValue).isNotNull()

        // Verify schema file was written
        val directBootContext = context.createDeviceProtectedStorageContext()
        val schemaFile =
            File(File(directBootContext.filesDir, "tunables"), "${definition.id}.schema.binarypb")
        assertThat(schemaFile.exists()).isTrue()

        val expectedSchemaBytes = (definition as TunableDefinitionImpl<*>).schemaBytes
        assertThat(schemaFile.readBytes()).isEqualTo(expectedSchemaBytes)

        val decodedValue =
            VerificationConfig.parseFrom(
                Base64.decode(storedValue, Base64.URL_SAFE or Base64.NO_WRAP)
            )
        assertThat(decodedValue.testValue).isEqualTo(42f)
        repository.dispose()
    }

    @Test
    @EnableFlags(FLAG_TUNABLE)
    fun externalUpdate_updatesStateFlow() = runTunableTest {
        val repository = createRepository()
        val state = repository.getTunable(VerificationConfigTunable.definition)
        runCurrent()

        val id = VerificationConfigTunable.definition.id

        val newValue = VerificationConfig.newBuilder().setTestValue(88f).build()
        val encodedNewValue =
            Base64.encodeToString(newValue.toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP)

        putSettingsString(valueSettingName, encodedNewValue)

        // Wait for ContentObserver to trigger on main loop
        var attempts = 0
        while (state.value.testValue != 88f && attempts < 10) {
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            runCurrent()
            Thread.sleep(100)
            attempts++
        }

        assertThat(state.value.testValue).isEqualTo(88f)
        repository.dispose()
    }

    @Test
    @EnableFlags(FLAG_TUNABLE)
    fun getTunable_readsExistingValueFromSettings() = runTunableTest {
        val existingValue = VerificationConfig.newBuilder().setTestValue(99f).build()
        val encodedExisting =
            Base64.encodeToString(existingValue.toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP)
        putSettingsString(valueSettingName, encodedExisting)

        val repository = createRepository()
        val state = repository.getTunable(VerificationConfigTunable.definition)

        assertThat(state.value.testValue).isEqualTo(99f)
        repository.dispose()
    }

    @Test
    @EnableFlags(FLAG_TUNABLE)
    fun getTunable_fallsBackToDefaultOnCorruptedData() = runTunableTest {
        putSettingsString(valueSettingName, "invalid_base64_corrupted_proto")

        val repository = createRepository()
        val state = repository.getTunable(VerificationConfigTunable.definition)

        assertThat(state.value.testValue).isEqualTo(42f)
        repository.dispose()
    }

    @Test
    @DisableFlags(FLAG_TUNABLE)
    fun getTunable_flagDisabled_returnsStaticDefaultAndIgnoresUpdates() = runTunableTest {
        val existingValue = VerificationConfig.newBuilder().setTestValue(99f).build()
        val encodedExisting =
            Base64.encodeToString(existingValue.toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP)
        putSettingsString(valueSettingName, encodedExisting)

        val repository = createRepository()
        val state = repository.getTunable(VerificationConfigTunable.definition)
        assertThat(state.value.testValue).isEqualTo(42f)

        val newValue = VerificationConfig.newBuilder().setTestValue(88f).build()
        val encodedNew =
            Base64.encodeToString(newValue.toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP)
        putSettingsString(valueSettingName, encodedNew)

        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        Thread.sleep(200)

        assertThat(state.value.testValue).isEqualTo(42f)
        repository.dispose()
    }

    @Test
    @EnableFlags(FLAG_TUNABLE)
    fun getTunable_upgradePath_overwritesInvalidValueWhenSchemaChanges() = runTunableTest {
        val upgradedDefinition =
            TunableDefinitionImpl<VerificationConfig>(
                id = VerificationConfigTunable.definition.id,
                default = VerificationConfig.newBuilder().setTestValue(123f).build(),
                schemaBytes = "upgraded_schema_v2".toByteArray(),
            )

        // Pre-populate settings with invalid proto data
        putSettingsString(valueSettingName, "invalid_base64_corrupted_proto")

        // Pre-populate schema file with an old schema string
        val directBootContext = context.createDeviceProtectedStorageContext()
        val schemaFile =
            File(
                File(directBootContext.filesDir, "tunables"),
                "${upgradedDefinition.id}.schema.binarypb",
            )
        schemaFile.parentFile?.mkdirs()
        schemaFile.writeBytes("old_schema_v1".toByteArray())

        // Instantiate a new repository to simulate application startup with the upgraded definition
        val newRepo = createRepository()
        val state = newRepo.getTunable(upgradedDefinition)

        // Initial state should be the default (123f)
        assertThat(state.value.testValue).isEqualTo(123f)

        // Wait for background IO coroutine to complete the overwrite
        runCurrent()

        // Verify that the invalid value string was overwritten with the encoded default in
        // Settings.Global
        val storedValue = getSettingsString(valueSettingName)
        assertThat(storedValue).isNotNull()

        val decodedStored =
            VerificationConfig.parseFrom(
                Base64.decode(storedValue, Base64.URL_SAFE or Base64.NO_WRAP)
            )
        assertThat(decodedStored.testValue).isEqualTo(123f)

        // Verify schema file was upgraded
        val expectedSchemaBytes = upgradedDefinition.schemaBytes
        assertThat(schemaFile.readBytes()).isEqualTo(expectedSchemaBytes)

        // Clean up registered observer
        newRepo.dispose()
    }

    @Test
    @EnableFlags(FLAG_TUNABLE)
    fun dispose_stopsReceivingExternalUpdates() = runTunableTest {
        val repository = createRepository()
        val state = repository.getTunable(VerificationConfigTunable.definition)
        runCurrent()

        // Dispose the tunable
        state.dispose()

        // Update settings externally
        val newValue = VerificationConfig.newBuilder().setTestValue(77f).build()
        val encodedNewValue =
            Base64.encodeToString(newValue.toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP)
        putSettingsString(valueSettingName, encodedNewValue)

        // Allow observer to trigger
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        Thread.sleep(200)
        runCurrent()

        // Verify the state did NOT update to the new value, remains at default (42f)
        assertThat(state.value.testValue).isEqualTo(42f)

        repository.dispose()
    }

    @Test
    @EnableFlags(FLAG_TUNABLE)
    fun codeGenerator_usesExplicitOptionName() = runTunableTest {
        val repository = createRepository()
        // Verify that the generated property on TunableRegistry correctly extracted
        // the custom multiline option name 'customAwesomeName' instead of falling back to class
        // name
        val state = repository.customAwesomeName

        assertThat(state.someFactor).isEqualTo(10f)
        assertThat(CustomNamedConfigTunable.definition.id)
            .isEqualTo("com.android.tunable.verification.CustomNamedConfig")
        repository.dispose()
    }

    private class TunableTestScopeImpl(val testScope: TestScope) :
        TunableTestScope, CoroutineScope by testScope {
        override val valueSettingName = "tunable_${VerificationConfigTunable.definition.id}"

        override fun putSettingsString(key: String, value: String) {
            Settings.Global.putString(contentResolver, key, value)
        }

        override fun getSettingsString(key: String): String? {
            return Settings.Global.getString(contentResolver, key)
        }

        override val context: Context
            get() = InstrumentationRegistry.getInstrumentation().targetContext

        val contentResolver: ContentResolver
            get() = context.contentResolver

        override fun createRepository(): TunableRegistry {
            return createTunableRegistry(context, this, Handler(Looper.getMainLooper()))
        }

        override fun clearSettings() {
            executeShellCommandSync("settings delete global $valueSettingName")
            val directBootContext = context.createDeviceProtectedStorageContext()
            val tunablesDir = File(directBootContext.filesDir, "tunables")
            tunablesDir.deleteRecursively()
        }

        private fun executeShellCommandSync(command: String) {
            val uiAutomation = InstrumentationRegistry.getInstrumentation().uiAutomation
            AutoCloseInputStream(uiAutomation.executeShellCommand(command)).use { it.readBytes() }
        }

        override fun runCurrent() {
            testScope.runCurrent()
        }
    }
}
