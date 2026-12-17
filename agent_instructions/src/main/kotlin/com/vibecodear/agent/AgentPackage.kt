package com.vibecodear.agent

import com.vibecodear.blueprint.Blueprint
import com.vibecodear.blueprint.Layer
import com.vibecodear.blueprint.Task
import com.vibecodear.export.ProjectFormats
import com.vibecodear.projects.domain.Project
import com.vibecodear.projects.domain.ProjectType
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** One file of the package. [overwrite] = false means "only create it if the repo doesn't have it yet". */
data class AgentFile(val path: String, val content: String, val executable: Boolean = false, val overwrite: Boolean = true)

/**
 * Builds the "architect" package pushed into a project's repository, so a coding agent
 * (Claude Code, Codex…) starts with context, approved architecture, rules and a ready toolchain.
 * Pure function of the project: deterministic, never contains secrets (projects hold none).
 */
object AgentPackage {

    /** The package as a .zip, for copying into a repo by hand. The hook runs through `bash`, so no exec bit is needed. */
    fun zip(files: List<AgentFile>, out: OutputStream) {
        ZipOutputStream(out).use { zip ->
            files.forEach { f ->
                zip.putNextEntry(ZipEntry(f.path))
                zip.write(f.content.toByteArray())
                zip.closeEntry()
            }
        }
    }

    fun build(project: Project, blueprint: Blueprint? = null, env: List<EnvVar> = emptyList()): List<AgentFile> {
        val stack = Stack.of(project)
        val bp = blueprint ?: Blueprint()
        return buildList {
            add(AgentFile("AGENTS.md", agentsMd(project, stack, bp)))
            add(AgentFile("CLAUDE.md", CLAUDE_MD))
            add(AgentFile(".vibecodear/project.json", ProjectFormats.toJson(project)))
            add(AgentFile(".vibecodear/architecture.json", SpecFiles.architecture(bp)))
            add(AgentFile(".vibecodear/screens.json", SpecFiles.screens(bp)))
            add(AgentFile(".vibecodear/requirements.json", SpecFiles.requirements(bp)))
            add(AgentFile(".vibecodear/tasks.json", SpecFiles.tasks(bp)))
            add(AgentFile(".vibecodear/security.json", SpecFiles.security(bp)))
            add(AgentFile(".vibecodear/schemas/status.schema.json", SpecFiles.STATUS_SCHEMA))
            // The agent owns this file after the first push: never overwrite its reports.
            add(AgentFile(".vibecodear/status.json", SpecFiles.STATUS_TEMPLATE, overwrite = false))
            add(AgentFile("docs/ARCHITECTURE.md", architectureMd(project, bp)))
            if (env.isNotEmpty()) add(AgentFile(".env.example", SpecFiles.envExample(env)))
            add(AgentFile(".claude/settings.json", claudeSettings(stack)))
            add(AgentFile(".claude/hooks/session-start.sh", stack.setupScript, executable = true))
            add(AgentFile(".gitignore", stack.gitignore, overwrite = false))
        }
    }

    /** Ready-to-paste prompt for one task, for a new Claude Code / Codex session on the repo. */
    fun taskPrompt(project: Project, bp: Blueprint, task: Task): String = buildString {
        appendLine("Trabaja en la tarea ${task.code} «${task.title}» del proyecto ${project.name}.")
        appendLine("Antes de empezar, lee AGENTS.md y los archivos de .vibecodear/. No toques nada fuera de esta tarea.")
        appendLine()
        if (task.description.isNotBlank()) appendLine(task.description).appendLine()
        val comps = task.componentIds.mapNotNull { bp.component(it) }
        if (comps.isNotEmpty()) appendLine("Componentes: " + comps.joinToString { "${it.name} (${it.id})" })
        val screens = task.screenIds.mapNotNull { bp.screen(it) }
        if (screens.isNotEmpty()) appendLine("Pantallas: " + screens.joinToString { "${it.name} (${it.id})" } + " — ver .vibecodear/screens.json")
        val reqs = bp.requirements.filter { it.id in task.requirementIds }
        if (reqs.isNotEmpty()) {
            appendLine("Requisitos:")
            reqs.forEach { appendLine("- ${it.code} ${it.title}") }
        }
        appendLine(if (task.allowedPaths.isEmpty()) "Archivos permitidos: solo los necesarios para esta tarea." else "Archivos permitidos: " + task.allowedPaths.joinToString())
        if (task.acceptance.isNotEmpty()) {
            appendLine("Criterios de aceptación:")
            task.acceptance.forEach { appendLine("- $it") }
        }
        val controls = bp.security.filter { c -> c.componentIds.any { it in task.componentIds } }
        if (controls.isNotEmpty()) {
            appendLine("Controles de seguridad que aplican:")
            controls.forEach { appendLine("- ${it.id} ${it.title}: ${it.requirement}") }
        }
        appendLine()
        appendLine("Al terminar: ejecuta los tests, actualiza .vibecodear/status.json (tarea ${task.code}) según el protocolo de AGENTS.md,")
        appendLine("haz commit y resume archivos modificados, dependencias añadidas, tests ejecutados y problemas encontrados.")
    }

    /** Prompt for a security review of the repo against security.json. */
    fun securityAuditPrompt(project: Project): String = """
        Haz una auditoría de seguridad del proyecto ${project.name}.
        Lee AGENTS.md y .vibecodear/security.json. Para cada control, revisa el código y los tests reales.
        No modifiques el código de la app en esta tarea.
        Reporta en .vibecodear/status.json → security[] el estado de cada control (IMPLEMENTED solo con evidencia: test o archivo),
        y añade en issues[] cada fallo con su severidad y el componente afectado. Haz commit del informe.
    """.trimIndent() + "\n"

    private fun architectureMd(p: Project, bp: Blueprint): String = buildString {
        appendLine("# Arquitectura — ${p.name}")
        appendLine()
        appendLine("> Generado por Vibecodear a partir del plano del proyecto. Datos completos en `.vibecodear/architecture.json`.")
        appendLine()
        if (bp.components.isEmpty()) {
            appendLine("_Todavía no hay plano._")
            return@buildString
        }
        appendLine("## Componentes")
        appendLine()
        appendLine("```mermaid")
        append(Mermaid.architecture(bp))
        appendLine("```")
        appendLine()
        if (bp.screens.isNotEmpty()) {
            appendLine("## Flujo de pantallas")
            appendLine()
            appendLine("Línea continua: navegación. Línea discontinua: llamada al backend.")
            appendLine()
            appendLine("```mermaid")
            append(Mermaid.screenFlow(bp))
            appendLine("```")
            appendLine()
        }
        if (bp.entities.isNotEmpty()) {
            appendLine("## Datos")
            appendLine()
            appendLine("```mermaid")
            append(Mermaid.entities(bp))
            appendLine("```")
            appendLine()
        }
        if (bp.decisions.isNotEmpty()) {
            appendLine("## Decisiones de arquitectura")
            bp.decisions.forEach { d ->
                appendLine()
                appendLine("### ${d.code} — ${d.title}")
                if (d.context.isNotBlank()) appendLine().appendLine("**Contexto:** ${d.context}")
                if (d.decision.isNotBlank()) appendLine().appendLine("**Decisión:** ${d.decision}")
                if (d.consequences.isNotBlank()) appendLine().appendLine("**Consecuencias:** ${d.consequences}")
            }
        }
    }

    private const val CLAUDE_MD = """# Claude Code

Las instrucciones completas del proyecto están en AGENTS.md (generado por Vibecodear):

@AGENTS.md
"""

    private fun claudeSettings(stack: Stack): String {
        val allow = (stack.allowedCommands + listOf("git status", "git diff", "git log", "git add", "git commit", "git checkout", "git branch"))
            .joinToString(",\n      ") { "\"Bash($it:*)\"" }
        return """{
  "permissions": {
    "allow": [
      $allow
    ],
    "deny": [
      "Read(./.env)",
      "Read(./.env.*)",
      "Bash(git push --force:*)",
      "Bash(git push -f:*)"
    ]
  },
  "hooks": {
    "SessionStart": [
      {
        "hooks": [
          {
            "type": "command",
            "command": "bash \"${'$'}CLAUDE_PROJECT_DIR/.claude/hooks/session-start.sh\""
          }
        ]
      }
    ]
  }
}
"""
    }

    private fun agentsMd(p: Project, stack: Stack, bp: Blueprint): String = buildString {
        appendLine("# ${p.name}")
        appendLine()
        appendLine("> Generado por Vibecodear. Fuente de verdad: `.vibecodear/project.json`. No edites este archivo a mano:")
        appendLine("> los cambios se hacen en la app y se vuelven a subir.")
        appendLine()
        section("Contexto", p.description)
        section("Objetivos", p.objectives)
        section("Usuarios objetivo", p.targetUsers)
        section("Restricciones técnicas", p.constraints)
        appendLine("## Tipo y estado")
        appendLine()
        appendLine("- Tipo: ${p.type.label}")
        appendLine("- Estado: ${p.status.label}")
        appendLine()
        appendLine("## Stack tecnológico")
        appendLine()
        if (p.technologies.isNotEmpty()) {
            p.technologies.forEach { appendLine("- $it") }
            appendLine()
            appendLine("Stack de referencia para este tipo de proyecto (úsalo donde lo anterior no decida):")
            appendLine()
        }
        stack.technologies.forEach { appendLine("- $it") }
        appendLine()
        appendLine("## Arquitectura aprobada")
        appendLine()
        stack.architecture.forEach { appendLine("- $it") }
        appendLine()
        appendLine("Cualquier cambio a esta arquitectura requiere aprobación del dueño antes de implementarse.")
        appendLine()
        plan(bp)
        appendLine("## Entorno")
        appendLine()
        stack.environment.forEach { appendLine("- $it") }
        appendLine()
        appendLine("## Comandos")
        appendLine()
        appendLine("```bash")
        stack.commands.forEach { appendLine(it) }
        appendLine("```")
        appendLine()
        appendLine("## Reglas para el agente")
        appendLine()
        AGENT_RULES.forEach { appendLine("- $it") }
        appendLine()
        appendLine("## Seguridad (obligatorio)")
        appendLine()
        SECURITY_RULES.forEach { appendLine("- $it") }
        appendLine()
        appendLine("## Forma de trabajo")
        appendLine()
        WORKFLOW.forEachIndexed { i, s -> appendLine("${i + 1}. $s") }
        appendLine()
        appendLine("## Informe al terminar cada tarea")
        appendLine()
        REPORT.forEach { appendLine("- $it") }
        appendLine()
        appendLine("## Protocolo de informe para Vibecodear (obligatorio)")
        appendLine()
        appendLine("El dueño sigue el avance desde la app Vibecodear, que lee `.vibecodear/status.json` de este repositorio.")
        appendLine()
        REPORT_PROTOCOL.forEachIndexed { i, s -> appendLine("${i + 1}. $s") }
    }

    private fun StringBuilder.plan(bp: Blueprint) {
        appendLine("## Plano del proyecto")
        appendLine()
        if (bp.components.isEmpty()) {
            appendLine("_Todavía no hay plano. Pide al dueño que lo cree en Vibecodear antes de diseñar la arquitectura por tu cuenta._")
            appendLine()
            return
        }
        appendLine("Detalle completo en `.vibecodear/architecture.json`, `screens.json`, `requirements.json`, `tasks.json` y `security.json`.")
        appendLine("Diagramas en `docs/ARCHITECTURE.md`.")
        appendLine()
        appendLine("### Componentes")
        Layer.entries.forEach { layer ->
            val list = bp.components.filter { it.kind.layer == layer }
            if (list.isEmpty()) return@forEach
            appendLine()
            appendLine("**${layer.label}**")
            appendLine()
            list.forEach { c ->
                val tech = if (c.technology.isNotBlank()) " [${c.technology}]" else ""
                appendLine("- **${c.name}** (`${c.id}`) — ${c.kind.label}$tech. ${c.description.ifBlank { c.kind.help }}")
            }
        }
        if (bp.connections.isNotEmpty()) {
            appendLine()
            appendLine("### Conexiones")
            appendLine()
            bp.connections.forEach { c ->
                appendLine("- ${bp.component(c.from)?.name} → ${bp.component(c.to)?.name}" + if (c.label.isNotBlank()) ": ${c.label}" else "")
            }
        }
        if (bp.screens.isNotEmpty()) {
            appendLine()
            appendLine("### Pantallas")
            bp.screens.forEach { s ->
                appendLine()
                appendLine("**${s.name}** (`${s.id}`)" + if (s.description.isNotBlank()) " — ${s.description}" else "")
                s.elements.forEach { e ->
                    val parts = listOfNotNull(
                        e.action.takeIf { it.isNotBlank() },
                        bp.screen(e.navigateTo)?.let { "abre «${it.name}»" },
                        bp.component(e.calls)?.let { "llama a «${it.name}»" },
                        e.data.takeIf { it.isNotBlank() }?.let { "datos: $it" },
                    )
                    appendLine("- ${e.type.label} «${e.label}»" + if (parts.isEmpty()) "" else ": " + parts.joinToString(" · "))
                }
            }
        }
        if (bp.requirements.isNotEmpty()) {
            appendLine()
            appendLine("### Requisitos")
            appendLine()
            bp.requirements.forEach { r ->
                appendLine("- ${r.code} [${r.priority.label}] ${r.title}" + if (r.acceptance.isEmpty()) "" else " — acepta si: " + r.acceptance.joinToString("; "))
            }
        }
        if (bp.tasks.isNotEmpty()) {
            appendLine()
            appendLine("### Tareas (en este orden)")
            appendLine()
            bp.tasks.forEach { t -> appendLine("- ${t.code} ${t.title}" + if (t.approved) " ✔ aprobada por el dueño" else "") }
        }
        if (bp.security.isNotEmpty()) {
            appendLine()
            appendLine("### Controles de seguridad obligatorios")
            appendLine()
            bp.security.sortedBy { it.severity.ordinal }.forEach { c ->
                val where = c.componentIds.mapNotNull { bp.component(it)?.name }.takeIf { it.isNotEmpty() }?.joinToString()?.let { " ($it)" } ?: ""
                appendLine("- [${c.severity.label}] ${c.id} ${c.title}$where — estado del dueño: ${c.status.label}")
            }
        }
        appendLine()
    }

    private fun StringBuilder.section(title: String, body: String) {
        appendLine("## $title")
        appendLine()
        appendLine(body.ifBlank { "_Sin definir todavía. Pregunta al dueño antes de suponer._" })
        appendLine()
    }

    private val AGENT_RULES = listOf(
        "Lee este archivo y `.vibecodear/project.json` antes de modificar nada.",
        "Inspecciona el código existente antes de proponer cambios; no recrees funcionalidad que ya existe.",
        "No modifiques archivos fuera del alcance de la tarea asignada.",
        "No instales dependencias nuevas sin autorización; si hace falta una, explica por qué.",
        "No inventes funcionalidad terminada ni pantallas de relleno: si algo queda pendiente, dilo.",
        "No marques como superados tests que no ejecutaste.",
        "Pide aprobación antes de cambiar la arquitectura.",
    )

    private val SECURITY_RULES = listOf(
        "Nunca escribas secretos (API keys, tokens, contraseñas) en el código, en commits ni en logs. Usa variables de entorno.",
        "`.env` debe estar en `.gitignore`; solo se versiona `.env.example` sin valores reales.",
        "Valida toda entrada externa (usuarios, archivos, red) y codifica la salida.",
        "Aplica mínimo privilegio en permisos, tokens y accesos a datos.",
        "Referencias: OWASP ASVS, OWASP Top 10 y OWASP API Security Top 10.",
        "Un control de seguridad solo cuenta como cumplido con evidencia (test o verificación), no porque el agente lo afirme.",
        "Informa cualquier hallazgo de seguridad aunque no sea parte de la tarea.",
    )

    private val WORKFLOW = listOf(
        "Analiza la especificación e identifica ambigüedades.",
        "Trabaja tarea por tarea en el orden de `.vibecodear/tasks.json`.",
        "Presenta un plan breve antes de escribir código.",
        "Implementa por fases pequeñas y verificables; conserva lo que ya funciona.",
        "Ejecuta los tests relevantes después de cada fase.",
        "Documenta las decisiones de arquitectura.",
    )

    private val REPORT_PROTOCOL = listOf(
        "Al terminar cada tarea, o si te bloqueas, actualiza `.vibecodear/status.json` siguiendo `.vibecodear/schemas/status.schema.json` y haz commit junto con el código.",
        "`tasks[].id` es el código de `tasks.json` (por ejemplo T-001). Estados: TODO, IN_PROGRESS, DONE, BLOCKED, FAILED. Usa FAILED si sus tests fallan.",
        "`components[]` lleva el estado de cada componente por su id. Si creas una pieza que no está en el plano, añádela con un id nuevo, `name`, `kind` y el motivo en `notes`: el dueño decide si la aprueba.",
        "`security[]`: marca IMPLEMENTED solo con `evidence` (nombre del test o archivo que lo demuestra). Nunca marques un control como verificado: eso lo hace el dueño.",
        "`tests`: solo números de una ejecución real, con el comando usado. No inventes resultados.",
        "`issues[]`: cada fallo, riesgo o deuda técnica, con su severidad y el componente afectado.",
        "`env[]`: nombres de las variables de entorno que el código necesita, nunca sus valores.",
        "No edites AGENTS.md, CLAUDE.md ni los demás archivos de `.vibecodear/`: los genera la app y se sobrescriben en cada subida.",
    )

    private val REPORT = listOf(
        "Funcionalidad completada",
        "Archivos creados y modificados",
        "Dependencias añadidas",
        "Tests ejecutados, superados y fallidos",
        "Problemas conocidos y hallazgos de seguridad",
        "Tareas pendientes y siguiente paso recomendado",
    )
}

/** Reference stack, toolchain setup and commands per project type. */
internal class Stack(
    val technologies: List<String>,
    val architecture: List<String>,
    val environment: List<String>,
    val commands: List<String>,
    val allowedCommands: List<String>,
    val setupScript: String,
    val gitignore: String,
) {
    companion object {
        fun of(p: Project): Stack = when (p.type) {
            ProjectType.ANDROID -> ANDROID
            ProjectType.WEB, ProjectType.SAAS, ProjectType.FULL_STACK, ProjectType.BACKEND, ProjectType.API -> node(p.type)
            ProjectType.AUTOMATION -> PYTHON
            ProjectType.OTHER -> GENERIC
        }

        private const val SCRIPT_HEAD = """#!/bin/bash
# Generado por Vibecodear. Prepara las herramientas en las sesiones de Claude Code en la nube.
set -euo pipefail
if [ "${'$'}{CLAUDE_CODE_REMOTE:-}" != "true" ]; then
  exit 0
fi
cd "${'$'}{CLAUDE_PROJECT_DIR:-.}"
"""

        private const val GITIGNORE_BASE = """# Secretos: nunca se versionan
.env
.env.*
!.env.example
*.keystore
*.jks
*.pem
"""

        const val ANDROID_PLATFORM = "android-37.2"
        const val ANDROID_BUILD_TOOLS = "36.0.0"

        val ANDROID = Stack(
            technologies = listOf(
                "Kotlin 2.4, Jetpack Compose con Material 3",
                "Gradle multi-módulo con version catalog (gradle/libs.versions.toml), AGP 9",
                "Hilt (inyección de dependencias), Room (base de datos local), DataStore (preferencias)",
                "Coroutines y Flow, Kotlinx Serialization, Navigation Compose con rutas tipadas",
                "minSdk 29, compileSdk 37.2, targetSdk 37",
                "Tests: JUnit, Turbine, Robolectric (Room y Compose UI en la JVM)",
            ),
            architecture = listOf(
                "Clean Architecture + MVVM: capas UI → dominio → datos, sin dependencias circulares.",
                "Módulos: `app` (entrada y navegación), `core` (utilidades), `design_system` (tema y componentes), `database` (Room), y un módulo por funcionalidad.",
                "La lógica de negocio vive en ViewModels y repositorios, nunca dentro de los Composables.",
                "Estado inmutable expuesto con StateFlow; nada bloqueante en el hilo principal.",
                "Toda subida de versión de Room lleva una Migration explícita con su test.",
                "Secretos con Android Keystore; nada sensible en logs.",
            ),
            environment = listOf(
                "El hook `.claude/hooks/session-start.sh` instala el SDK de Android ($ANDROID_PLATFORM, build-tools $ANDROID_BUILD_TOOLS) y escribe `local.properties` al iniciar la sesión.",
                "La red del entorno de Claude Code debe permitir `dl.google.com` (SDK y Google Maven).",
            ),
            commands = listOf("./gradlew assembleDebug", "./gradlew testDebugUnitTest"),
            allowedCommands = listOf("./gradlew"),
            setupScript = SCRIPT_HEAD + """
SDK="${'$'}{ANDROID_HOME:-/opt/android-sdk}"
if [ ! -d "${'$'}SDK/platforms/$ANDROID_PLATFORM" ] || [ ! -d "${'$'}SDK/build-tools/$ANDROID_BUILD_TOOLS" ]; then
  if [ ! -x "${'$'}SDK/cmdline-tools/latest/bin/sdkmanager" ]; then
    tmp="${'$'}(mktemp -d)"
    curl -fsSL -o "${'$'}tmp/clt.zip" https://dl.google.com/android/repository/commandlinetools-linux-9862592_latest.zip
    unzip -q "${'$'}tmp/clt.zip" -d "${'$'}tmp"
    mkdir -p "${'$'}SDK/cmdline-tools"
    rm -rf "${'$'}SDK/cmdline-tools/latest"
    mv "${'$'}tmp/cmdline-tools" "${'$'}SDK/cmdline-tools/latest"
    rm -rf "${'$'}tmp"
  fi
  # `yes` ends with SIGPIPE once sdkmanager stops reading; that is not a failure.
  yes | "${'$'}SDK/cmdline-tools/latest/bin/sdkmanager" --licenses >/dev/null || true
  "${'$'}SDK/cmdline-tools/latest/bin/sdkmanager" "platform-tools" "platforms;$ANDROID_PLATFORM" "build-tools;$ANDROID_BUILD_TOOLS" >/dev/null
fi
echo "sdk.dir=${'$'}SDK" > local.properties
if [ -n "${'$'}{CLAUDE_ENV_FILE:-}" ]; then
  echo "export ANDROID_HOME=\"${'$'}SDK\"" >> "${'$'}CLAUDE_ENV_FILE"
fi
""",
            gitignore = GITIGNORE_BASE + """
.gradle/
build/
local.properties
.idea/
*.iml
captures/
.cxx/
""",
        )

        private fun node(type: ProjectType) = Stack(
            technologies = listOf("TypeScript en modo estricto", "Node.js 22 LTS con npm") + when (type) {
                ProjectType.WEB -> listOf("Frontend: React + Vite", "Tests: Vitest y Testing Library")
                ProjectType.BACKEND, ProjectType.API -> listOf("API REST con Fastify", "Validación de entrada con Zod", "Tests: Vitest")
                else -> listOf("Frontend: React + Vite", "Backend: API REST con Fastify y validación con Zod", "Tests: Vitest")
            },
            architecture = listOf(
                "Separación por capas: rutas/UI → servicios (lógica) → acceso a datos.",
                "Contratos de API tipados y validados en el borde (Zod).",
                "Configuración solo por variables de entorno, documentadas en `.env.example`.",
                "Autenticación y autorización explícitas en cada endpoint (prevención de IDOR/BOLA).",
            ),
            environment = listOf("El hook `.claude/hooks/session-start.sh` ejecuta `npm install` cuando cambian package.json o package-lock.json."),
            commands = listOf("npm install", "npm test", "npm run build"),
            allowedCommands = listOf("npm install", "npm test", "npm run", "npx tsc", "npx vitest"),
            setupScript = SCRIPT_HEAD + """
if [ -f package.json ]; then
  hashes=node_modules/.session-start.sha256
  if ! sha256sum --check --status "${'$'}hashes" 2>/dev/null; then
    rm -f "${'$'}hashes"
    npm install
    sha256sum .claude/hooks/session-start.sh package.json package-lock.json 2>/dev/null > "${'$'}hashes" || rm -f "${'$'}hashes"
  fi
fi
""",
            gitignore = GITIGNORE_BASE + """
node_modules/
dist/
coverage/
""",
        )

        val PYTHON = Stack(
            technologies = listOf("Python 3.12", "Dependencias en requirements.txt", "Tests: pytest"),
            architecture = listOf(
                "Módulos pequeños con una responsabilidad clara; la entrada (CLI o tarea programada) separada de la lógica.",
                "Configuración y credenciales solo por variables de entorno.",
                "Registro de cada ejecución sin datos sensibles.",
            ),
            environment = listOf("El hook `.claude/hooks/session-start.sh` instala requirements.txt cuando cambia."),
            commands = listOf("python3 -m pip install -r requirements.txt", "python3 -m pytest"),
            allowedCommands = listOf("python3 -m pytest", "python3 -m pip install"),
            setupScript = SCRIPT_HEAD + """
if [ -f requirements.txt ]; then
  hashes="${'$'}(python3 -I -c 'import sysconfig; print(sysconfig.get_path("purelib"))')/.session-start.sha256"
  if ! sha256sum --check --status "${'$'}hashes" 2>/dev/null; then
    rm -f "${'$'}hashes"
    python3 -m pip install -r requirements.txt
    sha256sum .claude/hooks/session-start.sh requirements.txt > "${'$'}hashes" || rm -f "${'$'}hashes"
  fi
fi
""",
            gitignore = GITIGNORE_BASE + """
__pycache__/
.venv/
.pytest_cache/
""",
        )

        val GENERIC = Stack(
            technologies = listOf("Definir con el dueño antes de empezar."),
            architecture = listOf("Proponer la arquitectura y esperar aprobación antes de implementarla."),
            environment = listOf("Sin preparación automática todavía."),
            commands = listOf("# Definir al elegir el stack"),
            allowedCommands = emptyList(),
            setupScript = SCRIPT_HEAD,
            gitignore = GITIGNORE_BASE,
        )
    }
}
