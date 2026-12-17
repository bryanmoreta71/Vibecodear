package com.vibecodear.blueprint

import kotlinx.serialization.Serializable
import java.util.UUID

/**
 * The project's blueprint ("plano"): one structured model from which the diagrams, the JSON files for the
 * coding agent, the security suggestions and the tasks are all derived, so they never contradict each other.
 * References between parts are by id; [normalized] removes dangling ones.
 */
@Serializable
data class Blueprint(
    val formatVersion: Int = FORMAT_VERSION,
    val components: List<Component> = emptyList(),
    val connections: List<Connection> = emptyList(),
    val entities: List<DataEntity> = emptyList(),
    val screens: List<Screen> = emptyList(),
    val requirements: List<Requirement> = emptyList(),
    val tasks: List<Task> = emptyList(),
    val security: List<SecurityControl> = emptyList(),
    val decisions: List<Decision> = emptyList(),
) {
    fun component(id: String?) = components.firstOrNull { it.id == id }
    fun screen(id: String?) = screens.firstOrNull { it.id == id }

    /** Drops references to things that no longer exist (deleted component, screen, requirement…). */
    fun normalized(): Blueprint {
        val cIds = components.map { it.id }.toSet()
        val sIds = screens.map { it.id }.toSet()
        val eIds = entities.map { it.id }.toSet()
        val rIds = requirements.map { it.id }.toSet()
        return copy(
            connections = connections.filter { it.from in cIds && it.to in cIds && it.from != it.to }
                .distinctBy { Triple(it.from, it.to, it.label) },
            entities = entities.map { e ->
                e.copy(
                    componentId = e.componentId?.takeIf { it in cIds },
                    fields = e.fields.map { f -> f.copy(references = f.references?.takeIf { it in eIds }) },
                )
            },
            screens = screens.map { s ->
                s.copy(elements = s.elements.map { el ->
                    el.copy(navigateTo = el.navigateTo?.takeIf { it in sIds }, calls = el.calls?.takeIf { it in cIds })
                })
            },
            requirements = requirements.map { r -> r.copy(componentIds = r.componentIds.filter { it in cIds }) },
            tasks = tasks.map { t ->
                t.copy(
                    componentIds = t.componentIds.filter { it in cIds },
                    requirementIds = t.requirementIds.filter { it in rIds },
                    screenIds = t.screenIds.filter { it in sIds },
                )
            },
            security = security.map { c -> c.copy(componentIds = c.componentIds.filter { it in cIds }) },
        )
    }

    fun nextCode(prefix: String, existing: List<String>): String {
        val n = existing.mapNotNull { it.removePrefix("$prefix-").toIntOrNull() }.maxOrNull() ?: 0
        return "$prefix-${(n + 1).toString().padStart(3, '0')}"
    }

    companion object {
        const val FORMAT_VERSION = 1
    }
}

fun newId(prefix: String) = "$prefix-" + UUID.randomUUID().toString().take(8)

@Serializable
enum class Layer(val label: String) { FRONTEND("Frontend"), BACKEND("Backend"), DATA("Datos"), EXTERNAL("Servicios externos") }

@Serializable
enum class ComponentKind(val label: String, val layer: Layer, val help: String) {
    CLIENT_APP("App / Frontend", Layer.FRONTEND, "Lo que el usuario ve y toca: la app Android o la web. Contiene las pantallas."),
    UI_MODULE("Sección de la app", Layer.FRONTEND, "Una parte de la app con varias pantallas, por ejemplo «Perfil» o «Tienda»."),
    API("API", Layer.BACKEND, "La puerta de entrada del servidor: recibe las peticiones de la app y responde."),
    SERVICE("Servicio", Layer.BACKEND, "La lógica de negocio: reglas, cálculos y procesos del servidor."),
    AUTH("Autenticación", Layer.BACKEND, "Registro, inicio de sesión y qué puede hacer cada usuario."),
    JOB("Tarea programada", Layer.BACKEND, "Procesos que corren solos: recordatorios, limpiezas, reportes."),
    DATABASE("Base de datos", Layer.DATA, "Donde el servidor guarda los datos de forma permanente."),
    LOCAL_DB("Datos en el dispositivo", Layer.DATA, "Datos guardados en el propio teléfono o navegador; permiten usar la app sin internet."),
    FILE_STORAGE("Almacén de archivos", Layer.DATA, "Fotos, documentos y archivos que suben los usuarios."),
    CACHE("Caché", Layer.DATA, "Copia rápida de datos para responder más rápido."),
    EXTERNAL_API("API externa", Layer.EXTERNAL, "Un servicio de terceros: mapas, correo, clima…"),
    AI_SERVICE("Servicio de IA", Layer.EXTERNAL, "Un modelo de IA al que la app le pide textos, análisis o imágenes."),
    PAYMENTS("Pagos", Layer.EXTERNAL, "Cobros y suscripciones (Stripe, Google Play Billing…)."),
    NOTIFICATIONS("Notificaciones", Layer.EXTERNAL, "Avisos push o correos al usuario."),
    ANALYTICS("Analítica", Layer.EXTERNAL, "Medir el uso de la app y detectar errores."),
}

@Serializable
data class Component(
    val id: String,
    val name: String,
    val kind: ComponentKind,
    val description: String = "",
    val technology: String = "",
    val x: Float = 0f,
    val y: Float = 0f,
)

/** "from" talks to "to"; [label] says what travels (e.g. "pedidos", "inicia sesión"). */
@Serializable
data class Connection(val id: String, val from: String, val to: String, val label: String = "")

@Serializable
data class DataEntity(
    val id: String,
    val name: String,
    val description: String = "",
    val componentId: String? = null,
    val fields: List<EntityField> = emptyList(),
)

/** [references] = id of another entity (a relation). [sensitive] marks personal or secret data. */
@Serializable
data class EntityField(
    val name: String,
    val type: String = "texto",
    val required: Boolean = true,
    val sensitive: Boolean = false,
    val references: String? = null,
)

@Serializable
data class Screen(val id: String, val name: String, val description: String = "", val elements: List<UiElement> = emptyList())

@Serializable
enum class ElementType(val label: String) {
    TITLE("Título"), TEXT("Texto"), INPUT("Campo de texto"), PASSWORD("Contraseña"), BUTTON("Botón"),
    LINK("Enlace"), IMAGE("Imagen"), LIST("Lista"), TOGGLE("Interruptor"),
}

/**
 * One element of a screen. [action] is what it does in plain words; [navigateTo] is the screen it opens;
 * [calls] is the backend component it talks to; [data] is what it sends or shows.
 */
@Serializable
data class UiElement(
    val id: String,
    val type: ElementType,
    val label: String,
    val action: String = "",
    val navigateTo: String? = null,
    val calls: String? = null,
    val data: String = "",
)

@Serializable
enum class RequirementCategory(val label: String, val prefix: String) {
    FUNCTIONAL("Funcional", "RF"), NON_FUNCTIONAL("No funcional", "RNF"),
    BUSINESS_RULE("Regla de negocio", "RN"), CONSTRAINT("Restricción", "RT"),
}

@Serializable
enum class Priority(val label: String) { MUST("Imprescindible"), SHOULD("Importante"), COULD("Deseable") }

@Serializable
data class Requirement(
    val id: String,
    val code: String,
    val title: String,
    val description: String = "",
    val category: RequirementCategory = RequirementCategory.FUNCTIONAL,
    val priority: Priority = Priority.MUST,
    val componentIds: List<String> = emptyList(),
    val acceptance: List<String> = emptyList(),
)

/** An implementation task for the coding agent. Its progress comes from the agent's report; [approved] is the owner's check. */
@Serializable
data class Task(
    val id: String,
    val code: String,
    val title: String,
    val description: String = "",
    val componentIds: List<String> = emptyList(),
    val requirementIds: List<String> = emptyList(),
    val screenIds: List<String> = emptyList(),
    val allowedPaths: List<String> = emptyList(),
    val acceptance: List<String> = emptyList(),
    val approved: Boolean = false,
)

@Serializable
enum class Severity(val label: String) { CRITICAL("Crítica"), HIGH("Alta"), MEDIUM("Media"), LOW("Baja") }

/** Spec status values. PASSED and ACCEPTED_WITH_RISK can only be set by the owner, with evidence. */
@Serializable
enum class SecurityStatus(val label: String) {
    NOT_STARTED("Sin empezar"), PENDING("Pendiente"), NOT_VERIFIED("Sin verificar"),
    PASSED("Verificado"), FAILED("Falla"), ACCEPTED_WITH_RISK("Riesgo aceptado"),
}

@Serializable
data class SecurityControl(
    val id: String,
    val category: String,
    val title: String,
    val requirement: String,
    val rationale: String,
    val verification: String,
    val severity: Severity,
    val references: List<String> = emptyList(),
    val componentIds: List<String> = emptyList(),
    val status: SecurityStatus = SecurityStatus.NOT_STARTED,
    val evidence: String = "",
    val custom: Boolean = false,
)

/** States only the owner can set, and only with written evidence. */
val EVIDENCE_REQUIRED = setOf(SecurityStatus.PASSED, SecurityStatus.ACCEPTED_WITH_RISK)

/** Owner's review of a control. An agent's claim alone never verifies it: verified states need evidence. */
fun SecurityControl.reviewed(status: SecurityStatus, evidence: String): SecurityControl {
    val e = evidence.trim().take(2_000)
    require(status !in EVIDENCE_REQUIRED || e.isNotEmpty()) {
        "Para marcar «${status.label}» escribe la evidencia: el test, archivo o revisión que lo demuestra."
    }
    return copy(status = status, evidence = e)
}

/** Architecture decision record. */
@Serializable
data class Decision(
    val id: String,
    val code: String,
    val title: String,
    val context: String = "",
    val decision: String = "",
    val consequences: String = "",
)
