package com.webjected.agentmesh

import com.webjected.agentmesh.data.model.ErrorActionType
import com.webjected.agentmesh.data.model.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Enforces architectural invariants established in AGENTS.md:
 * 1. Strict dependency direction: `data` and `di` must never reference `ui`.
 * 2. Exported Room schemas cover every version in the migration chain (1..6).
 * 3. Shared domain enums remain accessible from `data.model` with stable persisted names.
 */
class Phase4ArchitectureGuardTest {

    private fun resolveAppDir(): File {
        val candidates = listOf(File("app"), File("."))
        return candidates.first { File(it, "src/main/java/com/webjected/agentmesh").isDirectory }
    }

    @Test
    fun dataAndDiPackages_neverReferenceUiPackage() {
        val appDir = resolveAppDir()
        val roots = listOf(
            File(appDir, "src/main/java/com/webjected/agentmesh/data"),
            File(appDir, "src/main/java/com/webjected/agentmesh/di"),
        )
        val forbidden = Regex("""\bcom\.webjected\.agentmesh\.ui\.""")
        val violations = mutableListOf<String>()

        roots.forEach { root ->
            assertTrue("Expected directory to exist: ${root.path}", root.isDirectory)
            root.walkTopDown()
                .filter { it.isFile && it.extension == "kt" }
                .forEach { file ->
                    file.readLines().forEachIndexed { idx, line ->
                        if (forbidden.containsMatchIn(line)) {
                            violations += "${file.name}:${idx + 1}: ${line.trim()}"
                        }
                    }
                }
        }

        assertEquals(
            "data/ and di/ must never import or reference com.webjected.agentmesh.ui.*",
            emptyList<String>(),
            violations,
        )
    }

    @Test
    fun exportedRoomSchemas_existForEveryVersion1To6() {
        val schemaDir = File(
            resolveAppDir(),
            "schemas/com.webjected.agentmesh.data.local.db.AgentMeshDatabase",
        )
        assertTrue("Schema directory missing: ${schemaDir.path}", schemaDir.isDirectory)
        for (version in 1..6) {
            val file = File(schemaDir, "$version.json")
            assertTrue("Missing exported Room schema $version.json", file.isFile && file.length() > 0L)
        }
    }

    @Test
    fun persistedDomainEnums_keepStableNames() {
        assertEquals(listOf("SYSTEM", "LIGHT", "DARK"), ThemeMode.entries.map { it.name })
        assertEquals(
            listOf(
                "OPEN_BYOK_PROVIDERS",
                "OPEN_MODEL_SELECTOR",
                "OPEN_LOCAL_MODELS",
                "OPEN_MCP_SERVERS",
            ),
            ErrorActionType.entries.map { it.name },
        )
    }
}
