package com.vibecodear.github

import android.content.Context
import com.vibecodear.agent.AgentPackage
import com.vibecodear.agent.EnvVar
import com.vibecodear.blueprint.AgentReport
import com.vibecodear.blueprint.BlueprintRepository
import com.vibecodear.blueprint.StoredReport
import com.vibecodear.blueprint.WorkStatus
import com.vibecodear.credentials.CredentialRepository
import com.vibecodear.projects.domain.ProjectRepository
import com.vibecodear.core.IoDispatcher
import com.vibecodear.credentials.SecretStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** App-facing GitHub integration: token kept in the encrypted vault, one linked repo remembered per project. */
@Singleton
class GitHubSync @Inject constructor(
    @ApplicationContext context: Context,
    private val vault: SecretStore,
    private val projects: ProjectRepository,
    private val blueprints: BlueprintRepository,
    private val credentials: CredentialRepository,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    private val client = GitHubClient(UrlConnectionTransport)
    private val links = context.getSharedPreferences("github_links", Context.MODE_PRIVATE)

    suspend fun isConnected() = vault.get(TOKEN) != null

    /** Validates the token against GitHub before storing it. Returns the account login. */
    suspend fun connect(token: String): String = withContext(io) {
        val clean = token.trim()
        require(clean.isNotEmpty()) { "Pega el token" }
        client.login(clean).also { vault.put(TOKEN, clean) }
    }

    suspend fun disconnect() = vault.remove(TOKEN)

    suspend fun login(): String = withContext(io) { client.login(token()) }

    suspend fun repos(): List<GitHubRepo> = withContext(io) { client.repos(token()) }

    /** Pushes the project's full package (project, blueprint, env names) and records a version on success. */
    suspend fun push(projectId: String, repo: String): PushResult = withContext(io) {
        val project = projects.getProject(projectId) ?: throw GitHubException("El proyecto ya no existe")
        val env = credentials.names(projectId).map { EnvVar(it.name, it.provider, it.environment.label) }
        val files = AgentPackage.build(project, blueprints.get(projectId), env)
        val result = client.push(token(), repo, files, "Vibecodear: actualizar especificación de ${project.name}")
        link(projectId, repo)
        when (result) {
            is PushResult.Pushed -> {
                val sha = result.commitUrl.substringAfterLast('/').take(7)
                blueprints.snapshot(projectId, "Subida a $repo ($sha)")
                blueprints.log(projectId, "PUSH", "Subido a $repo@${result.branch} ($sha): ${result.written.size} archivos")
            }
            PushResult.NoChanges -> blueprints.log(projectId, "PUSH", "$repo ya estaba al día")
        }
        result
    }

    /** Downloads the agent's `.vibecodear/status.json` and recent commits, validates and stores them. */
    suspend fun pull(projectId: String): StoredReport = withContext(io) {
        val repo = linkedRepo(projectId) ?: throw GitHubException("Primero sube el proyecto a un repositorio.")
        val t = token()
        val text = client.readFile(t, repo, ".vibecodear/status.json", AgentReport.MAX_BYTES)
            ?: throw GitHubException("El repositorio todavía no tiene .vibecodear/status.json. Sube el proyecto primero.")
        val report = try {
            AgentReport.parse(text)
        } catch (e: Exception) {
            throw GitHubException("El informe de la IA (status.json) no es válido: ${e.message?.take(120)}")
        }
        val commits = client.commits(t, repo)
        blueprints.saveReport(projectId, repo, text, commits)
        blueprints.log(projectId, "PULL", "Avances leídos de $repo: ${report.tasks.count { it.status == WorkStatus.DONE }} tareas hechas, ${report.issues.size} problemas")
        StoredReport(repo, report, commits, 0)
    }

    fun linkedRepo(projectId: String): String? = links.getString(projectId, null)

    fun link(projectId: String, repo: String) = links.edit().putString(projectId, repo).apply()

    private suspend fun token() = vault.get(TOKEN) ?: throw GitHubException("Conecta tu cuenta de GitHub primero.")

    private companion object {
        const val TOKEN = "github_token"
    }
}
