/*
 * Copyright (C) 2025 The Android Open Source Project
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

package com.android.launcher3.icons.cache

import android.content.ComponentName
import android.content.Context
import android.content.pm.ApplicationInfo
import android.database.Cursor
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.UserHandle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.icons.BaseIconFactory
import com.android.launcher3.icons.BitmapInfo
import com.android.launcher3.icons.IconProvider
import com.android.launcher3.icons.PersistedItemState
import com.android.launcher3.icons.cache.CacheLookupFlag.Companion.DEFAULT_LOOKUP_FLAG
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BaseIconCacheTest {

    private lateinit var context: Context
    private lateinit var iconCache: TestIconCache
    private lateinit var handlerThread: HandlerThread
    private lateinit var handler: Handler

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        handlerThread = HandlerThread("TestThread")
        handlerThread.start()
        handler = Handler(handlerThread.looper)

        val latch = CountDownLatch(1)
        handler.post {
            iconCache = TestIconCache(context, handlerThread.looper)
            latch.countDown()
        }
        assertTrue(latch.await(5, TimeUnit.SECONDS))
    }

    @After
    fun tearDown() {
        runOnBgThread { iconCache.close() }
        handlerThread.quit()
    }

    @Test
    fun cacheLocked_uninstalledApp_highResRequested_returnsDefaultIcon() {
        val cn = ComponentName("com.example.uninstalled", "MainActivity")
        val user = UserHandle.getUserHandleForUid(0)

        val entry = runOnBgThread { iconCache.cacheLockedWrapper(cn, user, DEFAULT_LOOKUP_FLAG) }

        assertFalse("Icon should not be low-res even if app is uninstalled", entry.bitmap.isLowRes)
        assertTrue("Should return default icon", iconCache.isDefaultIcon(entry.bitmap, user))
    }

    @Test
    fun cacheLocked_uninstalledApp_lowResRequested_returnsLowRes() {
        val cn = ComponentName("com.example.uninstalled.lowres", "MainActivity")
        val user = UserHandle.getUserHandleForUid(0)

        val entry = runOnBgThread {
            iconCache.cacheLockedWrapper(cn, user, DEFAULT_LOOKUP_FLAG.withUseLowRes())
        }

        assertTrue("Icon should be low-res when specifically requested", entry.bitmap.isLowRes)
    }

    @Test
    fun cacheLocked_upgradesLowResToDefaultIcon() {
        val cn = ComponentName("com.example.upgrade", "MainActivity")
        val user = UserHandle.getUserHandleForUid(0)

        val entry1 = runOnBgThread {
            iconCache.cacheLockedWrapper(cn, user, DEFAULT_LOOKUP_FLAG.withUseLowRes())
        }
        assertTrue("Initial icon should be low-res", entry1.bitmap.isLowRes)

        val entry2 = runOnBgThread { iconCache.cacheLockedWrapper(cn, user, DEFAULT_LOOKUP_FLAG) }

        assertFalse("Icon should have been upgraded to high-res", entry2.bitmap.isLowRes)
        assertTrue("Should be the default icon", iconCache.isDefaultIcon(entry2.bitmap, user))
    }

    private fun <T> runOnBgThread(action: () -> T): T {
        var result: T? = null
        val latch = CountDownLatch(1)
        handler.post {
            result = action()
            latch.countDown()
        }
        assertTrue(latch.await(5, TimeUnit.SECONDS))
        return result!!
    }

    private class TestIconCache(context: Context, looper: Looper) :
        BaseIconCache(
            context,
            null,
            looper,
            context.resources.displayMetrics.densityDpi,
            64,
            true,
        ) {
        override fun getSerialNumberForUser(user: UserHandle) = 0L

        override fun isInstantApp(info: ApplicationInfo) = false

        override val iconFactory: BaseIconFactory
            get() = BaseIconFactory(context, context.resources.displayMetrics.densityDpi, 64)

        fun close() {
            iconDb.close()
        }

        // Wrapper to call the protected final method
        fun cacheLockedWrapper(
            componentName: ComponentName,
            user: UserHandle,
            lookupFlags: CacheLookupFlag,
            cursor: Cursor? = null,
        ): CacheEntry {
            val testCachingLogic = TestCachingLogic(componentName, user)
            return cacheLocked(componentName, user, { null }, testCachingLogic, lookupFlags, cursor)
        }
    }

    private class TestCachingLogic(private val cn: ComponentName, private val user: UserHandle) :
        CachingLogic<Any> {
        override fun getComponent(item: Any) = cn

        override fun getUser(item: Any) = user

        override fun getLabel(item: Any) = "Test"

        override fun getApplicationInfo(item: Any) = null

        override fun loadIcon(request: IconLoadRequest<Any>) = BitmapInfo.LOW_RES_INFO

        override fun getFreshnessIdentifier(
            item: Any,
            iconProvider: IconProvider,
        ): PersistedItemState? = null
    }
}
