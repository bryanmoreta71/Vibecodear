package com.vibecodear.github

import com.vibecodear.agent.AgentFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubClientTest {
    /** Scripted GitHub: responses keyed by "METHOD path"; records every call. */
    private class FakeGitHub(vararg responses: Pair<String, HttpResult>) : HttpTransport {
        val queue = responses.groupBy({ it.first }, { it.second }).mapValues { it.value.toMutableList() }.toMutableMap()
        val calls = mutableListOf<Pair<String, String?>>()
        override fun send(method: String, path: String, token: String, body: String?): HttpResult {
            assertEquals("tok", token)
            calls += "$method $path" to body
            val list = queue["$method $path"] ?: error("Unexpected call $method $path")
            return if (list.size > 1) list.removeAt(0) else list.first()
        }
    }

    private val files = listOf(
        AgentFile("AGENTS.md", "# A"),
        AgentFile(".claude/hooks/session-start.sh", "#!/bin/bash", executable = true),
        AgentFile(".gitignore", ".env\n", overwrite = false),
    )

    private fun ok(body: String) = HttpResult(200, body)
    private val repo = "GET /repos/me/app" to ok("""{"full_name":"me/app","default_branch":"main"}""")
    private val commit = "GET /repos/me/app/git/commits/head1" to ok("""{"tree":{"sha":"tree1"}}""")
    private val newCommit = "POST /repos/me/app/git/commits" to ok("""{"sha":"c2"}""")
    private val updateRef = "PATCH /repos/me/app/git/refs/heads/main" to ok("""{}""")

    @Test fun `push writes one commit and keeps an existing gitignore`() {
        val gh = FakeGitHub(
            repo,
            "GET /repos/me/app/git/ref/heads/main" to ok("""{"object":{"sha":"head1"}}"""),
            commit,
            "GET /repos/me/app/git/trees/tree1?recursive=1" to ok("""{"truncated":false,"tree":[{"path":".gitignore"},{"path":"src/Main.kt"}]}"""),
            "POST /repos/me/app/git/trees" to ok("""{"sha":"tree2"}"""),
            newCommit, updateRef,
        )
        val r = GitHubClient(gh).push("tok", "me/app", files, "msg") as PushResult.Pushed

        assertEquals(listOf("AGENTS.md", ".claude/hooks/session-start.sh"), r.written)
        assertEquals(listOf(".gitignore"), r.skipped)
        assertEquals("https://github.com/me/app/commit/c2", r.commitUrl)
        val treeBody = gh.calls.single { it.first == "POST /repos/me/app/git/trees" }.second!!
        assertTrue(treeBody.contains("\"base_tree\":\"tree1\""))
        assertTrue(treeBody.contains("\"mode\":\"100755\""))
        assertFalse(treeBody.contains(".gitignore"))
        val refBody = gh.calls.single { it.first.startsWith("PATCH") }.second!!
        assertTrue(refBody.contains("\"force\":false"))
    }

    @Test fun `empty repo is bootstrapped through the contents api first`() {
        val gh = FakeGitHub(
            repo,
            "GET /repos/me/app/git/ref/heads/main" to HttpResult(409, """{"message":"Git Repository is empty."}"""),
            "PUT /repos/me/app/contents/AGENTS.md" to HttpResult(201, """{}"""),
            commit,
            "GET /repos/me/app/git/trees/tree1?recursive=1" to ok("""{"truncated":false,"tree":[{"path":"AGENTS.md"}]}"""),
            "POST /repos/me/app/git/trees" to ok("""{"sha":"tree2"}"""),
            newCommit, updateRef,
        )
        // Second ref lookup (after bootstrap) succeeds.
        gh.queue["GET /repos/me/app/git/ref/heads/main"]!!.add(ok("""{"object":{"sha":"head1"}}"""))

        val r = GitHubClient(gh).push("tok", "me/app", files, "msg") as PushResult.Pushed
        assertTrue(".gitignore" in r.written)
        assertEquals("PUT /repos/me/app/contents/AGENTS.md", gh.calls[2].first)
    }

    @Test fun `identical tree means no commit`() {
        val gh = FakeGitHub(
            repo,
            "GET /repos/me/app/git/ref/heads/main" to ok("""{"object":{"sha":"head1"}}"""),
            commit,
            "GET /repos/me/app/git/trees/tree1?recursive=1" to ok("""{"truncated":false,"tree":[]}"""),
            "POST /repos/me/app/git/trees" to ok("""{"sha":"tree1"}"""),
        )
        assertEquals(PushResult.NoChanges, GitHubClient(gh).push("tok", "me/app", files, "msg"))
        assertFalse(gh.calls.any { it.first.startsWith("PATCH") })
    }

    @Test fun `bad token gives a clear message`() {
        val gh = FakeGitHub("GET /user" to HttpResult(401, """{"message":"Bad credentials"}"""))
        val e = runCatching { GitHubClient(gh).login("tok") }.exceptionOrNull()
        assertTrue(e is GitHubException && e.message!!.contains("token"))
    }

    @Test fun `repo names that could escape the api path are rejected`() {
        val gh = FakeGitHub()
        listOf("../../user", "../x", "me/..", "me/app/../x", "me", "me/app?x=1").forEach { name ->
            assertTrue(runCatching { GitHubClient(gh).push("tok", name, files, "m") }.exceptionOrNull() is IllegalArgumentException)
        }
        assertTrue(gh.calls.isEmpty())
    }

    @Test fun `reads a file and recent commits`() {
        val b64 = java.util.Base64.getMimeEncoder().encodeToString("{\"format\":\"vibecodear/status\"}".toByteArray())
        val gh = FakeGitHub(
            "GET /repos/me/app/contents/.vibecodear/status.json" to ok("""{"size":30,"encoding":"base64","content":"${b64.replace("\r\n", "\\n")}"}"""),
            "GET /repos/me/app/contents/missing.json" to HttpResult(404, "{}"),
            "GET /repos/me/app/commits?per_page=10" to ok("""[{"sha":"abc","html_url":"u","commit":{"message":"feat: login\n\nbody","author":{"name":"Claude","date":"2026-12-17"}}}]"""),
        )
        val c = GitHubClient(gh)
        assertEquals("{\"format\":\"vibecodear/status\"}", c.readFile("tok", "me/app", ".vibecodear/status.json", 1000))
        assertEquals(null, c.readFile("tok", "me/app", "missing.json", 1000))
        val commit = c.commits("tok", "me/app").single()
        assertEquals("feat: login", commit.message)
        assertEquals("Claude", commit.author)
    }

    @Test fun `oversized file is refused`() {
        val gh = FakeGitHub("GET /repos/me/app/contents/big.json" to ok("""{"size":999999,"content":""}"""))
        assertTrue(runCatching { GitHubClient(gh).readFile("tok", "me/app", "big.json", 1000) }.exceptionOrNull() is GitHubException)
    }
}
