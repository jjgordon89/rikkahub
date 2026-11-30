package me.rerere.workspace

import java.io.File

/**
 * Plan R13 — a process is identified by PID **and** its `/proc/<pid>/stat` start time, so
 * a recycled PID is never mistaken for the process we started. Signals only go to PIDs
 * whose start time still matches.
 *
 * Process groups are deliberately NOT used: children started via `Runtime.exec` stay in
 * the app's own process group, so signalling the PGID would kill RikkaHub itself. Instead
 * the tree is found by walking parent PIDs in `/proc`.
 */
data class ProcessIdentity(val pid: Int, val startTicks: Long)

/** Parsed subset of `/proc/<pid>/stat`. */
data class ProcStat(val pid: Int, val ppid: Int, val startTicks: Long)

/** `/proc` access, injectable so the logic runs in plain JVM tests. */
interface ProcFs {
    fun stat(pid: Int): String?
    fun pids(): List<Int>

    companion object {
        val SYSTEM: ProcFs = object : ProcFs {
            override fun stat(pid: Int): String? =
                runCatching { File("/proc/$pid/stat").readText() }.getOrNull()

            override fun pids(): List<Int> =
                File("/proc").list()?.mapNotNull { it.toIntOrNull() }.orEmpty()
        }
    }
}

object ProcStats {
    /**
     * Fields after the `(comm)` are space separated. `comm` may itself contain spaces or
     * parentheses, so split after the LAST ')'. Field 3 is state, 4 is ppid, 22 starttime.
     */
    fun parse(line: String): ProcStat? {
        val open = line.indexOf('(')
        val close = line.lastIndexOf(')')
        if (open <= 0 || close < open) return null
        val pid = line.substring(0, open).trim().toIntOrNull() ?: return null
        val rest = line.substring(close + 1).trim().split(' ')
        val ppid = rest.getOrNull(1)?.toIntOrNull() ?: return null
        val start = rest.getOrNull(19)?.toLongOrNull() ?: return null
        return ProcStat(pid, ppid, start)
    }

    fun identityOf(pid: Int, procFs: ProcFs = ProcFs.SYSTEM): ProcessIdentity? =
        procFs.stat(pid)?.let(::parse)?.let { ProcessIdentity(it.pid, it.startTicks) }

    /** True only if [identity]'s PID is alive and was started at the recorded time. */
    fun isSame(identity: ProcessIdentity, procFs: ProcFs = ProcFs.SYSTEM): Boolean =
        identityOf(identity.pid, procFs)?.startTicks == identity.startTicks

    /** Every live descendant of [rootPid], deepest first (safe order for signalling). */
    fun descendants(rootPid: Int, procFs: ProcFs = ProcFs.SYSTEM): List<ProcessIdentity> {
        val stats = procFs.pids().mapNotNull { pid -> procFs.stat(pid)?.let(::parse) }
        val children = stats.groupBy { it.ppid }
        val ordered = ArrayList<ProcStat>()
        val queue = ArrayDeque(children[rootPid].orEmpty())
        val seen = HashSet<Int>()
        while (queue.isNotEmpty()) {
            val next = queue.removeFirst()
            if (!seen.add(next.pid)) continue
            ordered += next
            queue.addAll(children[next.pid].orEmpty())
        }
        return ordered.asReversed().map { ProcessIdentity(it.pid, it.startTicks) }
    }

    /** PID of a [Process] (`pid()` on newer runtimes, the `pid` field before that). */
    fun pidOf(process: Process): Int? {
        runCatching {
            val value = process.javaClass.getMethod("pid").invoke(process)
            return (value as Number).toInt()
        }
        var type: Class<*>? = process.javaClass
        while (type != null) {
            runCatching {
                val field = type.getDeclaredField("pid")
                field.isAccessible = true
                return field.getInt(process)
            }
            type = type.superclass
        }
        return null
    }
}

/**
 * Kills a process tree: SIGTERM to every verified member, a grace period, then SIGKILL to
 * whatever is still alive. Never signals [selfPid].
 */
class ProcessReaper(
    private val procFs: ProcFs = ProcFs.SYSTEM,
    private val signal: (pid: Int, signal: Int) -> Unit = ::androidSignal,
    private val sleep: (Long) -> Unit = Thread::sleep,
    private val selfPid: Int = currentPid(),
) {
    data class Result(val signalled: Int, val killed: Int, val stale: Boolean)

    fun killTree(identity: ProcessIdentity, graceMs: Long = 1_500): Result {
        if (!ProcStats.isSame(identity, procFs)) return Result(0, 0, stale = true)
        val members = (ProcStats.descendants(identity.pid, procFs) + identity)
            .filter { it.pid != selfPid && it.pid > 1 }
        members.forEach { runCatching { signal(it.pid, SIGTERM) } }
        var waited = 0L
        while (waited < graceMs && members.any { ProcStats.isSame(it, procFs) }) {
            sleep(POLL_MS)
            waited += POLL_MS
        }
        val survivors = members.filter { ProcStats.isSame(it, procFs) }
        survivors.forEach { runCatching { signal(it.pid, SIGKILL) } }
        return Result(members.size, survivors.size, stale = false)
    }

    companion object {
        const val SIGTERM = 15
        const val SIGKILL = 9
        private const val POLL_MS = 100L

        private fun androidSignal(pid: Int, signal: Int) = android.os.Process.sendSignal(pid, signal)

        private fun currentPid(): Int =
            runCatching { android.os.Process.myPid() }.getOrDefault(-1)
    }
}

/**
 * File-backed record of running background executions, so a process killed by the OS can
 * have its orphaned children reaped on the next start. One tab-separated line per entry.
 */
class ExecutionLedger(
    private val file: File,
    /** Unique per app launch. Records from this launch are never reaped as orphans. */
    val session: String = java.util.UUID.randomUUID().toString(),
) {
    data class Record(
        val id: String,
        val identity: ProcessIdentity,
        val command: String,
        val session: String = "",
    )

    @Synchronized
    fun add(id: String, identity: ProcessIdentity, command: String) {
        file.parentFile?.mkdirs()
        file.appendText(encode(Record(id, identity, command, session)))
    }

    @Synchronized
    fun remove(id: String) {
        write(readAll().filterNot { it.id == id && it.session == session })
    }

    @Synchronized
    fun readAll(): List<Record> {
        if (!file.exists()) return emptyList()
        return file.readLines().mapNotNull { line ->
            val parts = line.split('\t', limit = 5)
            val pid = parts.getOrNull(2)?.toIntOrNull() ?: return@mapNotNull null
            val start = parts.getOrNull(3)?.toLongOrNull() ?: return@mapNotNull null
            Record(parts[0], ProcessIdentity(pid, start), parts.getOrNull(4).orEmpty(), parts[1])
        }
    }

    /**
     * Kill every tree recorded by an EARLIER launch that is still the same process, and drop
     * those records. Records from this launch are left alone, so it is safe to run while new
     * background commands are starting. Returns the number of trees actually signalled.
     */
    @Synchronized
    fun reapOrphans(reaper: ProcessReaper): Int {
        val (mine, orphans) = readAll().partition { it.session == session }
        val reaped = orphans.count { !reaper.killTree(it.identity, graceMs = 500).stale }
        write(mine)
        return reaped
    }

    private fun encode(record: Record): String {
        val command = record.command.replace('\t', ' ').replace('\n', ' ').take(200)
        return "${record.id}\t${record.session}\t${record.identity.pid}\t${record.identity.startTicks}\t$command\n"
    }

    private fun write(records: List<Record>) {
        if (records.isEmpty()) {
            file.delete()
            return
        }
        file.writeText(records.joinToString("") { encode(it) })
    }
}
