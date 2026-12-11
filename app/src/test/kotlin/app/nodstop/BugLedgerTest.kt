package app.nodstop

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * CLAUDE.md "Bugs become checks" (owner, 2026-12-11): every bug we fix keeps the test that would have caught it.
 * Each row of `docs/BUGS.md` names its checks as `TestClass` or `TestClass.test name`, and this fails if one is
 * renamed or deleted, so a fixed bug can't come back unnoticed.
 */
class BugLedgerTest {
    private val repo = File("..")
    private val ledger = File(repo, "docs/BUGS.md")
    private val testDirs = listOf("engine/src/test", "brief/src/test", "app/src/test", "app/src/screenshotTest").map { File(repo, it) }
    private val tests by lazy {
        testDirs.flatMap { d -> d.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() }.associateBy { it.nameWithoutExtension }
    }

    /** The table's rows under its header, as their cells. */
    private fun rows(): List<List<String>> = ledger.readLines()
        .filter { it.startsWith("|") }
        .drop(2)
        .map { l -> l.trim().removePrefix("|").removeSuffix("|").split("|").map { it.trim() } }

    @Test
    fun `every fixed bug names a check that still exists`() {
        val rows = rows()
        assertTrue(rows.isNotEmpty(), "docs/BUGS.md has no rows. Each fixed bug gets one, with the test that catches it.")
        val problems = rows.flatMap { cells ->
            val bug = cells.getOrElse(1) { "?" }
            val checks = Regex("`([A-Z][A-Za-z0-9]*Test)(?:\\.([^`]+))?`").findAll(cells.last()).toList()
            if (checks.isEmpty()) return@flatMap listOf("\"$bug\" names no check: put `TestClass` or `TestClass.test name` in its last column")
            checks.mapNotNull { m ->
                val (cls, name) = m.destructured
                val file = tests[cls] ?: return@mapNotNull "\"$bug\": no test class $cls"
                if (name.isNotEmpty() && name !in file.readText()) "\"$bug\": $cls has no test \"$name\"" else null
            }
        }
        assertTrue(problems.isEmpty(), "docs/BUGS.md: $problems. A fixed bug keeps its check; never delete one to get green.")
    }
}
