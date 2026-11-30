package me.rerere.workspace

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProcessIdentityTest {

    /** Minimal /proc/<pid>/stat line: ppid is field 4, starttime field 22. */
    private fun stat(pid: Int, ppid: Int, start: Long, comm: String = "sh") =
        "$pid ($comm) S $ppid " + (5..21).joinToString(" ") { "0" } + " $start 0 0"

    private class FakeProc(val procs: MutableMap<Int, Pair<Int, Long>>) : ProcFs {
        override fun stat(pid: Int): String? = procs[pid]?.let { (ppid, start) ->
            "$pid (x) S $ppid " + (5..21).joinToString(" ") { "0" } + " $start 0 0"
        }
        override fun pids(): List<Int> = procs.keys.toList()
    }

    @Test
    fun `parse handles a comm containing spaces and parentheses`() {
        val parsed = ProcStats.parse(stat(42, 7, 123456, comm = "weird (name) x"))!!
        assertEquals(42, parsed.pid)
        assertEquals(7, parsed.ppid)
        assertEquals(123456L, parsed.startTicks)
        assertNull(ProcStats.parse("garbage"))
    }

    @Test
    fun `descendants walks the whole tree deepest first`() {
        val fs = FakeProc(mutableMapOf(100 to (1 to 10L), 101 to (100 to 11L), 102 to (101 to 12L), 200 to (1 to 20L)))
        val pids = ProcStats.descendants(100, fs).map { it.pid }
        assertEquals(listOf(102, 101), pids)
    }

    @Test
    fun `reaper terms the tree then kills survivors and never itself`() {
        val procs = mutableMapOf(100 to (1 to 10L), 101 to (100 to 11L), 102 to (101 to 12L), 7 to (100 to 13L))
        val fs = FakeProc(procs)
        val sent = mutableListOf<Pair<Int, Int>>()
        val reaper = ProcessReaper(
            procFs = fs,
            signal = { pid, sig ->
                sent += pid to sig
                // 102 ignores TERM; everything dies on KILL.
                if (sig == ProcessReaper.SIGKILL || pid != 102) procs.remove(pid)
            },
            sleep = {},
            selfPid = 7,
        )
        val result = reaper.killTree(ProcessIdentity(100, 10L), graceMs = 300)
        assertFalse(result.stale)
        assertEquals(1, result.killed)
        assertTrue(sent.none { it.first == 7 })
        assertTrue((102 to ProcessReaper.SIGKILL) in sent)
        assertFalse(100 in procs || 101 in procs || 102 in procs)
    }

    @Test
    fun `a recycled pid is not signalled`() {
        val fs = FakeProc(mutableMapOf(100 to (1 to 999L)))
        val sent = mutableListOf<Int>()
        val reaper = ProcessReaper(fs, signal = { pid, _ -> sent += pid }, sleep = {}, selfPid = -1)
        assertTrue(reaper.killTree(ProcessIdentity(100, 10L)).stale)
        assertTrue(sent.isEmpty())
    }

    @Test
    fun `ledger reaps earlier sessions and keeps this one`() {
        val file = File(Files.createTempDirectory("ledger").toFile(), "exec.tsv")
        val procs = mutableMapOf(100 to (1 to 10L), 200 to (1 to 20L))
        val reaper = ProcessReaper(FakeProc(procs), signal = { pid, _ -> procs.remove(pid) }, sleep = {}, selfPid = -1)
        ExecutionLedger(file, session = "old").add("bg_1", ProcessIdentity(100, 10L), "sleep 999")
        val current = ExecutionLedger(file, session = "new")
        current.add("bg_1", ProcessIdentity(200, 20L), "tail -f log")

        assertEquals(1, current.reapOrphans(reaper))
        assertFalse(100 in procs)
        assertTrue(200 in procs)
        assertEquals(listOf("new"), current.readAll().map { it.session })

        current.remove("bg_1")
        assertTrue(current.readAll().isEmpty())
    }
}
