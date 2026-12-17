package com.vibecodear.github

import com.vibecodear.agent.AgentFile
import com.vibecodear.blueprint.CommitInfo
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerialName
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Base64

data class HttpResult(val code: Int, val body: String)

/** One HTTPS call to api.github.com. Injected so the push logic is testable without network. */
fun interface HttpTransport {
    fun send(method: String, path: String, token: String, body: String?): HttpResult
}

object UrlConnectionTransport : HttpTransport {
    override fun send(method: String, path: String, token: String, body: String?): HttpResult {
        val c = URL("https://api.github.com$path").openConnection() as HttpURLConnection
        try {
            c.requestMethod = method // Android's HttpURLConnection accepts PATCH (the desktop JDK one does not).
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            c.setRequestProperty("Accept", "application/vnd.github+json")
            c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            c.setRequestProperty("User-Agent", "Vibecodear")
            c.setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            return HttpResult(code, stream?.bufferedReader()?.use { it.readText() }.orEmpty())
        } finally {
            c.disconnect()
        }
    }
}

@Serializable
data class GitHubRepo(
    @SerialName("full_name") val fullName: String,
    val private: Boolean = false,
    val description: String? = null,
    @SerialName("default_branch") val defaultBranch: String = "main",
    @SerialName("html_url") val htmlUrl: String = "",
)

sealed interface PushResult {
    data class Pushed(val commitUrl: String, val branch: String, val written: List<String>, val skipped: List<String>) : PushResult
    data object NoChanges : PushResult
}

class GitHubException(message: String) : Exception(message)

/** Minimal GitHub REST client: identity, repo list and a single-commit push of files. Never logs the token. */
class GitHubClient(private val http: HttpTransport) {
    private val json = Json { ignoreUnknownKeys = true }

    fun login(token: String): String =
        call("GET", "/user", token).jsonObject["login"]!!.jsonPrimitive.content

    // shortcut: first 100 repos by recent activity, add pagination if someone has more and misses one.
    fun repos(token: String): List<GitHubRepo> =
        json.decodeFromString(callRaw("GET", "/user/repos?per_page=100&sort=updated", token))

    /** Reads a text file from the default branch. Returns null if it doesn't exist. */
    fun readFile(token: String, fullName: String, path: String, maxBytes: Int): String? {
        require(REPO_NAME.matches(fullName)) { "Nombre de repositorio inválido" }
        val r = http.send("GET", "/repos/$fullName/contents/${path.split('/').joinToString("/") { enc(it) }}", token, null)
        if (r.code == 404) return null
        val obj = parse(r).jsonObject
        val size = obj["size"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0
        if (size > maxBytes) throw GitHubException("$path es demasiado grande ($size bytes)")
        val content = obj["content"]?.jsonPrimitive?.content ?: throw GitHubException("$path no es un archivo")
        return String(Base64.getMimeDecoder().decode(content))
    }

    /** Latest commits of the default branch: what the agent (or anyone) pushed. */
    fun commits(token: String, fullName: String, count: Int = 10): List<CommitInfo> {
        require(REPO_NAME.matches(fullName)) { "Nombre de repositorio inválido" }
        val r = http.send("GET", "/repos/$fullName/commits?per_page=$count", token, null)
        if (r.code == 409) return emptyList() // empty repository
        return (parse(r) as JsonArray).map { el ->
            val o = el.jsonObject
            val c = o["commit"]!!.jsonObject
            val author = c["author"]?.jsonObject
            CommitInfo(
                sha = o["sha"]!!.jsonPrimitive.content,
                message = c["message"]?.jsonPrimitive?.content.orEmpty().lineSequence().first().take(200),
                author = author?.get("name")?.jsonPrimitive?.content.orEmpty().take(80),
                date = author?.get("date")?.jsonPrimitive?.content.orEmpty(),
                url = o["html_url"]?.jsonPrimitive?.content.orEmpty(),
            )
        }
    }

    /**
     * Writes [files] to the default branch of [fullName] in one commit, keeping every other file.
     * Files with overwrite = false are only created when missing. Works on empty repos too.
     */
    fun push(token: String, fullName: String, files: List<AgentFile>, message: String): PushResult {
        require(REPO_NAME.matches(fullName)) { "Nombre de repositorio inválido" }
        require(files.isNotEmpty())
        val repoPath = "/repos/$fullName"
        val branch = json.decodeFromString<GitHubRepo>(callRaw("GET", repoPath, token)).defaultBranch
        val refPath = "$repoPath/git/ref/heads/${branch.split('/').joinToString("/") { enc(it) }}"

        var ref = http.send("GET", refPath, token, null)
        if (ref.code == 409 || ref.code == 404) {
            // Empty repo: the Git Data API needs a first commit, which only the Contents API can create.
            val first = files.first()
            call("PUT", "$repoPath/contents/${first.path.split('/').joinToString("/") { enc(it) }}", token, buildJsonObject {
                put("message", message)
                put("content", Base64.getEncoder().encodeToString(first.content.toByteArray()))
            }.toString())
            ref = http.send("GET", refPath, token, null)
        }
        val headSha = parse(ref).jsonObject["object"]!!.jsonObject["sha"]!!.jsonPrimitive.content
        val baseTree = call("GET", "$repoPath/git/commits/$headSha", token).jsonObject["tree"]!!.jsonObject["sha"]!!.jsonPrimitive.content

        val treeListing = call("GET", "$repoPath/git/trees/$baseTree?recursive=1", token).jsonObject
        val truncated = treeListing["truncated"]?.jsonPrimitive?.content == "true"
        val existing = (treeListing["tree"] as? JsonArray ?: JsonArray(emptyList()))
            .map { it.jsonObject["path"]!!.jsonPrimitive.content }.toSet()
        // If the listing is truncated we can't prove a create-only file is absent, so we leave it alone.
        val (write, skip) = files.partition { it.overwrite || (!truncated && it.path !in existing) }

        val newTree = call("POST", "$repoPath/git/trees", token, buildJsonObject {
            put("base_tree", baseTree)
            putJsonArray("tree") {
                write.forEach { f ->
                    addJsonObject {
                        put("path", f.path)
                        put("mode", if (f.executable) "100755" else "100644")
                        put("type", "blob")
                        put("content", f.content)
                    }
                }
            }
        }.toString()).jsonObject["sha"]!!.jsonPrimitive.content
        if (newTree == baseTree) return PushResult.NoChanges

        val commit = call("POST", "$repoPath/git/commits", token, buildJsonObject {
            put("message", message)
            put("tree", newTree)
            putJsonArray("parents") { add(headSha) }
        }.toString()).jsonObject
        val commitSha = commit["sha"]!!.jsonPrimitive.content
        call("PATCH", "$repoPath/git/refs/heads/${branch.split('/').joinToString("/") { enc(it) }}", token, buildJsonObject {
            put("sha", commitSha)
            put("force", false)
        }.toString())
        return PushResult.Pushed("https://github.com/$fullName/commit/$commitSha", branch, write.map { it.path }, skip.map { it.path })
    }

    private fun call(method: String, path: String, token: String, body: String? = null) = json.parseToJsonElement(callRaw(method, path, token, body))

    private fun callRaw(method: String, path: String, token: String, body: String? = null): String {
        val r = http.send(method, path, token, body)
        parse(r)
        return r.body
    }

    private fun parse(r: HttpResult) = when (r.code) {
        in 200..299 -> json.parseToJsonElement(r.body)
        401 -> throw GitHubException("El token no es válido o caducó. Vuelve a conectar GitHub.")
        403, 404 -> throw GitHubException("Sin acceso. Revisa que el token incluya este repositorio con permiso Contents: lectura y escritura.")
        409, 422 -> throw GitHubException("El repositorio cambió mientras se subía. Vuelve a intentarlo.")
        else -> throw GitHubException("GitHub respondió ${r.code}.")
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    private companion object {
        // owner/repo; segments made only of dots are refused so the API path can't be walked up.
        val REPO_NAME = Regex("^(?!\\.+/)[A-Za-z0-9_.-]+/(?!\\.+$)[A-Za-z0-9_.-]+$")
    }
}
