package com.vibecodear.blueprint

import com.vibecodear.projects.domain.ProjectType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BlueprintLogicTest {

    private fun refsValid(bp: Blueprint) {
        assertEquals(bp, bp.normalized())
    }

    @Test fun `starter for every type and feature combination is consistent`() {
        ProjectType.entries.forEach { type ->
            listOf(emptySet(), Feature.entries.toSet(), Starter.defaults(type)).forEach { f ->
                val bp = Starter.build(type, f)
                refsValid(bp)
                assertTrue("$type $f", bp.security.any { it.id == "SEC-01" })
            }
        }
    }

    @Test fun `web saas with login gets server, auth screens and auth security`() {
        val bp = Starter.build(ProjectType.SAAS, setOf(Feature.LOGIN, Feature.PAYMENTS))
        val kinds = bp.components.map { it.kind }.toSet()
        assertTrue(kinds.containsAll(listOf(ComponentKind.CLIENT_APP, ComponentKind.API, ComponentKind.AUTH, ComponentKind.DATABASE, ComponentKind.PAYMENTS)))
        assertTrue(bp.screens.any { s -> s.elements.any { it.type == ElementType.PASSWORD } })
        val ids = bp.security.map { it.id }
        assertTrue(ids.containsAll(listOf("AUTH-01", "ACC-02", "PAY-01", "WEB-02", "DB-01")))
        assertFalse("android rules don't apply to web", ids.any { it.startsWith("MOB-") })
    }

    @Test fun `android offline app gets mobile storage rules and no server`() {
        val bp = Starter.build(ProjectType.ANDROID, setOf(Feature.OFFLINE))
        assertTrue(bp.components.none { it.kind.layer == Layer.BACKEND })
        assertTrue(bp.security.map { it.id }.containsAll(listOf("MOB-01", "MOB-02", "DB-01")))
        assertFalse(bp.security.any { it.id == "ACC-01" })
    }

    @Test fun `button linked to a backend component is kept, deleting it clears the link`() {
        val bp = Starter.build(ProjectType.WEB, setOf(Feature.LOGIN))
        val auth = bp.components.first { it.kind == ComponentKind.AUTH }
        val enter = bp.screens.flatMap { it.elements }.first { it.label == "Entrar" }
        assertEquals(auth.id, enter.calls)
        val without = bp.copy(components = bp.components - auth).normalized()
        assertNull(without.screens.flatMap { it.elements }.first { it.id == enter.id }.calls)
        assertTrue(without.connections.none { it.from == auth.id || it.to == auth.id })
    }

    @Test fun `security sync keeps owner status and evidence, and keeps controls with progress`() {
        val bp = Starter.build(ProjectType.WEB, setOf(Feature.LOGIN))
        val verified = bp.copy(security = bp.security.map {
            if (it.id == "AUTH-01") it.copy(status = SecurityStatus.PASSED, evidence = "test PasswordHashTest") else it
        })
        val synced = SecurityAdvisor.sync(ProjectType.WEB, verified)
        assertEquals(SecurityStatus.PASSED, synced.first { it.id == "AUTH-01" }.status)

        // Auth removed: AUTH-02 (no progress) disappears, AUTH-01 (verified) stays.
        val noAuth = verified.copy(
            components = verified.components.filter { it.kind != ComponentKind.AUTH },
            screens = emptyList(),
        ).normalized()
        val after = SecurityAdvisor.sync(ProjectType.WEB, noAuth).map { it.id }
        assertTrue("AUTH-01" in after)
        assertFalse("AUTH-02" in after)
    }

    @Test fun `client calling an external api directly is flagged`() {
        val app = Component("a", "App", ComponentKind.CLIENT_APP)
        val ai = Component("b", "IA", ComponentKind.AI_SERVICE)
        val bp = Blueprint(components = listOf(app, ai), connections = listOf(Connection("c", "a", "b")))
        val ext03 = SecurityAdvisor.sync(ProjectType.ANDROID, bp).first { it.id == "EXT-03" }
        assertEquals(listOf("b"), ext03.componentIds)
    }

    @Test fun `task planner covers every component and screen once`() {
        val bp = TaskPlanner.generate(Starter.build(ProjectType.WEB, setOf(Feature.LOGIN)))
        bp.components.forEach { c -> assertTrue(bp.tasks.any { c.id in it.componentIds }) }
        bp.screens.forEach { s -> assertEquals(1, bp.tasks.count { s.id in it.screenIds }) }
        assertEquals(bp, TaskPlanner.generate(bp))
        assertEquals("T-001", bp.tasks.first().code)
        assertEquals(bp.tasks.size, bp.tasks.map { it.code }.toSet().size)
    }

    @Test fun `report parse rejects foreign files and tolerates unknown values`() {
        val ok = AgentReport.parse("""{"format":"vibecodear/status","tasks":[{"id":"T-001","status":"WHATEVER"}],"env":[{"name":"API_KEY"},{"name":"bad name; rm -rf"}],"extra":1}""")
        assertEquals(WorkStatus.TODO, ok.tasks.single().status)
        assertEquals(listOf("API_KEY"), ok.env.map { it.name })
        assertTrue(runCatching { AgentReport.parse("""{"format":"other"}""") }.isFailure)
        assertTrue(runCatching { AgentReport.parse("x".repeat(AgentReport.MAX_BYTES + 1)) }.isFailure)
        val long = AgentReport.parse("""{"format":"vibecodear/status","summary":"${"a".repeat(5000)}"}""")
        assertEquals(2000, long.summary.length)
    }

    @Test fun `progress derives component status from tasks and finds unplanned components`() {
        val bp = TaskPlanner.generate(Starter.build(ProjectType.WEB, setOf(Feature.LOGIN)))
        val api = bp.components.first { it.kind == ComponentKind.API }
        val apiTasks = bp.tasks.filter { api.id in it.componentIds }
        val report = AgentReport(
            tasks = apiTasks.map { TaskReport(it.code, WorkStatus.DONE) },
            components = listOf(ComponentReport("cache-1", WorkStatus.DONE, name = "Redis", kind = "CACHE")),
        )
        val p = Progress(bp, report)
        assertEquals(WorkStatus.DONE, p.component(api.id))
        assertEquals(listOf("Redis"), p.unplannedComponents.map { it.name })
        assertNull(Progress(bp, null).component(api.id))
    }

    @Test fun `diff ignores moves and lists real changes`() {
        val a = Starter.build(ProjectType.WEB, setOf(Feature.LOGIN))
        val moved = a.copy(components = a.components.map { it.copy(x = it.x + 50) })
        assertTrue(BlueprintDiff.describe(a, moved).isEmpty())
        val b = a.copy(components = a.components + Component("new", "Caché", ComponentKind.CACHE))
        assertEquals(listOf("+ Componente: Caché"), BlueprintDiff.describe(a, b))
    }

    @Test fun `blueprint json round trip`() {
        val bp = TaskPlanner.generate(Starter.build(ProjectType.FULL_STACK, Feature.entries.toSet()))
        assertEquals(bp, BlueprintJson.decode(BlueprintJson.encode(bp)))
    }

    @Test fun `verified security status needs evidence`() {
        val c = SecurityControl("SEC-01", "Secretos", "t", "r", "why", "how", Severity.HIGH)
        assertEquals(SecurityStatus.FAILED, c.reviewed(SecurityStatus.FAILED, "").status)
        EVIDENCE_REQUIRED.forEach { st ->
            assertTrue(runCatching { c.reviewed(st, "   ") }.isFailure)
            assertEquals("test SecretsTest", c.reviewed(st, " test SecretsTest ").evidence)
        }
    }
}
