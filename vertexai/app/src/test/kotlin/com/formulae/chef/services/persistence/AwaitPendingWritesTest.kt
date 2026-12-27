package com.formulae.chef.services.persistence

import com.google.android.gms.tasks.TaskCompletionSource
import com.google.android.gms.tasks.Tasks
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class AwaitPendingWritesTest {

    @Test
    fun `a task completed with null is a success`() = runTest {
        awaitPendingWrites(Tasks.forResult(null), timeoutMs = 1_000)
    }

    @Test(expected = IOException::class)
    fun `a task that never completes is a network failure`() = runTest {
        awaitPendingWrites(TaskCompletionSource<Void>().task, timeoutMs = 1_000)
    }

    @Test
    fun `a failed task propagates its error`() = runTest {
        val result = runCatching {
            awaitPendingWrites(Tasks.forException(IllegalStateException("denied")), timeoutMs = 1_000)
        }

        assertEquals("denied", result.exceptionOrNull()?.message)
    }
}
