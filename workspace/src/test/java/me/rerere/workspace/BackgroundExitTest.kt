package me.rerere.workspace

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundExitTest {
    /** A process that "exits" with code 0 when [finish] is called or when destroyed. */
    private class FakeProcess : Process() {
        private val done = CountDownLatch(1)
        @Volatile private var code: Int? = null
        fun finish(exit: Int) { code = exit; done.countDown() }
        override fun getOutputStream(): OutputStream = ByteArrayOutputStream()
        override fun getInputStream(): InputStream = ByteArrayInputStream("hello\n".toByteArray())
        override fun getErrorStream(): InputStream = ByteArrayInputStream(ByteArray(0))
        override fun waitFor(): Int { done.await(); return code!! }
        override fun exitValue(): Int = code ?: throw IllegalThreadStateException()
        override fun destroy() = finish(137)
    }

    @Test
    fun `a command that exits on its own is reported once`() {
        val registry = WorkspaceBackgroundProcesses()
        val process = FakeProcess()
        val reported = CountDownLatch(1)
        val calls = AtomicInteger()
        var exitCode: Int? = null
        registry.start("root", process, "echo hello", "", onExit = {
            exitCode = it.exitCode
            calls.incrementAndGet()
            reported.countDown()
        })
        process.finish(0)
        assertTrue(reported.await(5, TimeUnit.SECONDS))
        Thread.sleep(100)
        assertEquals(1, calls.get())
        assertEquals(0, exitCode)
    }

    @Test
    fun `a killed command is not reported as finished`() {
        val registry = WorkspaceBackgroundProcesses()
        val process = FakeProcess()
        val calls = AtomicInteger()
        val status = registry.start("root", process, "sleep 999", "", onExit = { calls.incrementAndGet() })
        assertTrue(registry.kill("root", status.id))
        Thread.sleep(300)
        assertEquals(0, calls.get())
    }
}
