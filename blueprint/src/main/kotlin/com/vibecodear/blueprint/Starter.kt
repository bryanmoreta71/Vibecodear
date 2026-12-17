package com.vibecodear.blueprint

import com.vibecodear.projects.domain.ProjectType

/** Questions of the "¿Qué necesita tu app?" step. Each one adds components, screens and requirements. */
enum class Feature(val label: String, val help: String) {
    LOGIN("Cuentas de usuario", "Registro e inicio de sesión"),
    BACKEND("Servidor propio", "Datos compartidos entre usuarios o dispositivos"),
    OFFLINE("Funciona sin internet", "Guarda datos en el dispositivo"),
    FILES("Fotos o archivos", "Los usuarios suben imágenes o documentos"),
    PAYMENTS("Pagos", "Cobros o suscripciones"),
    NOTIFICATIONS("Notificaciones", "Avisos push o correos"),
    AI("Usa inteligencia artificial", "Pide textos, análisis o imágenes a un modelo de IA"),
    ADMIN("Panel de administración", "Gestionar usuarios y contenido"),
}

/**
 * Lays components out top to bottom by layer (frontend → backend → data → external), two per row,
 * so the diagram fits a phone held upright.
 */
object AutoLayout {
    const val COLUMN = 230f
    const val ROW = 120f
    private const val PER_ROW = 2
    private const val LAYER_GAP = 30f

    fun layout(components: List<Component>): List<Component> {
        var top = 0f
        val placed = mutableMapOf<String, Component>()
        Layer.entries.forEach { layer ->
            val inLayer = components.filter { it.kind.layer == layer }
            inLayer.forEachIndexed { i, c -> placed[c.id] = c.copy(x = (i % PER_ROW) * COLUMN, y = top + (i / PER_ROW) * ROW) }
            if (inLayer.isNotEmpty()) top += ((inLayer.size + PER_ROW - 1) / PER_ROW) * ROW + LAYER_GAP
        }
        return components.map { placed.getValue(it.id) }
    }

    /** Adds [c] below everything else, without moving the owner's layout ("Ordenar" tidies it up). */
    fun append(components: List<Component>, c: Component): List<Component> =
        components + c.copy(x = 0f, y = components.maxOfOrNull { it.y + ROW } ?: 0f)
}

object Starter {
    /** Features pre-selected for a project type, so the wizard starts with sensible answers. */
    fun defaults(type: ProjectType): Set<Feature> = when (type) {
        ProjectType.ANDROID -> setOf(Feature.OFFLINE)
        ProjectType.SAAS -> setOf(Feature.LOGIN, Feature.BACKEND, Feature.PAYMENTS)
        ProjectType.WEB, ProjectType.FULL_STACK -> setOf(Feature.LOGIN, Feature.BACKEND)
        ProjectType.BACKEND, ProjectType.API -> setOf(Feature.BACKEND)
        ProjectType.AUTOMATION, ProjectType.OTHER -> emptySet()
    }

    fun build(type: ProjectType, features: Set<Feature>): Blueprint {
        val comps = mutableListOf<Component>()
        val conns = mutableListOf<Connection>()
        val entities = mutableListOf<DataEntity>()
        val reqs = mutableListOf<Requirement>()
        fun add(kind: ComponentKind, name: String, desc: String, tech: String = "") =
            Component(newId("cmp"), name, kind, desc, tech).also { comps += it }
        fun link(a: Component?, b: Component?, label: String) {
            if (a != null && b != null) conns += Connection(newId("con"), a.id, b.id, label)
        }
        fun req(cat: RequirementCategory, title: String, components: List<Component?>, vararg acceptance: String, priority: Priority = Priority.MUST) {
            val code = "${cat.prefix}-${(reqs.count { it.category == cat } + 1).toString().padStart(3, '0')}"
            reqs += Requirement(newId("req"), code, title, category = cat, priority = priority, componentIds = components.mapNotNull { it?.id }, acceptance = acceptance.toList())
        }

        val serverOnly = type == ProjectType.BACKEND || type == ProjectType.API || type == ProjectType.AUTOMATION
        val client = if (serverOnly) null else when (type) {
            ProjectType.ANDROID -> add(ComponentKind.CLIENT_APP, "App Android", "Interfaz de la app hecha con Jetpack Compose.", "Kotlin + Compose")
            else -> add(ComponentKind.CLIENT_APP, "Web", "Interfaz web que usa el usuario en el navegador.", "React + TypeScript")
        }
        // Web projects with accounts, payments, files, AI or admin need a server; an Android app only if asked.
        val needsServer = listOf(Feature.LOGIN, Feature.PAYMENTS, Feature.FILES, Feature.AI, Feature.ADMIN).any { it in features }
        val backendWanted = serverOnly || Feature.BACKEND in features || (type != ProjectType.ANDROID && needsServer)
        val api = if (backendWanted) add(ComponentKind.API, "API", "Recibe las peticiones de la app y responde.", if (type == ProjectType.ANDROID) "" else "Fastify + TypeScript") else null
        val service = if (backendWanted) add(ComponentKind.SERVICE, "Lógica de negocio", "Reglas y procesos principales del sistema.") else null
        val db = if (backendWanted) add(ComponentKind.DATABASE, "Base de datos", "Datos permanentes del servidor.", "PostgreSQL") else null
        val local = if (Feature.OFFLINE in features && client != null)
            add(ComponentKind.LOCAL_DB, "Datos locales", "Guarda datos en el dispositivo para usar la app sin internet.", if (type == ProjectType.ANDROID) "Room" else "IndexedDB") else null

        link(client, api, "peticiones HTTPS")
        link(api, service, "casos de uso")
        link(service, db, "lee y guarda")
        link(client, local, "lee y guarda")

        val auth = if (Feature.LOGIN in features) {
            val a = add(ComponentKind.AUTH, "Autenticación", "Registro, inicio de sesión y permisos.")
            if (api != null) link(api, a, "verifica sesión") else link(client, a, "inicia sesión")
            link(a, db ?: local, "usuarios")
            entities += DataEntity(newId("ent"), "Usuario", "Cuenta de una persona.", (db ?: local)?.id, listOf(
                EntityField("id", "id"), EntityField("email", "texto", sensitive = true),
                EntityField("password_hash", "texto", sensitive = true), EntityField("creado", "fecha"),
            ))
            req(RequirementCategory.FUNCTIONAL, "Registro e inicio de sesión", listOf(client, a),
                "Un usuario nuevo puede registrarse con correo y contraseña",
                "Un usuario registrado puede iniciar y cerrar sesión",
                "Las credenciales incorrectas muestran un error sin decir cuál dato falló")
            a
        } else null

        if (Feature.FILES in features) {
            val files = add(ComponentKind.FILE_STORAGE, "Archivos", "Fotos y documentos de los usuarios.", "Almacenamiento de objetos")
            link(service ?: client, files, "sube y descarga")
            req(RequirementCategory.FUNCTIONAL, "Subir fotos o archivos", listOf(client, files),
                "El usuario puede subir una imagen de hasta 10 MB", "Los archivos de un usuario no son visibles para otros")
        }
        if (Feature.PAYMENTS in features) {
            val pay = add(ComponentKind.PAYMENTS, "Pagos", "Proveedor de cobros.", if (type == ProjectType.ANDROID) "Google Play Billing" else "Stripe")
            link(service ?: client, pay, "cobros")
            if (service != null) link(pay, api, "webhooks de pago")
            req(RequirementCategory.FUNCTIONAL, "Pagar o suscribirse", listOf(client, pay),
                "El usuario puede completar un pago con el proveedor", "Un pago confirmado activa el acceso en el servidor")
        }
        if (Feature.NOTIFICATIONS in features) {
            val n = add(ComponentKind.NOTIFICATIONS, "Notificaciones", "Avisos al usuario.", "Firebase Cloud Messaging")
            link(service ?: client, n, "envía avisos")
            link(n, client, "notificación push")
        }
        if (Feature.AI in features) {
            val ai = add(ComponentKind.AI_SERVICE, "Servicio de IA", "Modelo de IA externo.")
            link(service ?: client, ai, "prompts")
            req(RequirementCategory.FUNCTIONAL, "Funciones con IA", listOf(client, ai),
                "Las respuestas de la IA se muestran como sugerencias revisables", "Si la IA falla, la app sigue funcionando")
        }
        if (Feature.ADMIN in features) {
            val admin = add(ComponentKind.UI_MODULE, "Panel de administración", "Gestión de usuarios y contenido.")
            link(admin, api, "gestión")
            req(RequirementCategory.FUNCTIONAL, "Administrar usuarios y contenido", listOf(admin, api),
                "Solo los administradores pueden entrar al panel")
        }
        if (Feature.OFFLINE in features) {
            req(RequirementCategory.NON_FUNCTIONAL, "Uso sin conexión", listOf(client, local),
                "Las funciones principales funcionan en modo avión", "Los datos no se pierden al cerrar la app")
        }
        req(RequirementCategory.NON_FUNCTIONAL, "Rendimiento y fluidez", listOf(client),
            "Las pantallas principales cargan en menos de 2 segundos", "Ninguna operación larga bloquea la interfaz", priority = Priority.SHOULD)

        val screens = if (client == null) emptyList() else starterScreens(features, auth, api ?: local)
        val bp = Blueprint(
            components = AutoLayout.layout(comps),
            connections = conns,
            entities = entities,
            screens = screens,
            requirements = reqs,
            decisions = listOf(
                Decision(newId("adr"), "ADR-001", "Arquitectura inicial",
                    context = "Punto de partida generado por Vibecodear a partir de las necesidades elegidas.",
                    decision = comps.joinToString(", ") { it.name },
                    consequences = "Cualquier cambio de arquitectura se registra como una nueva decisión."),
            ),
        ).normalized()
        return bp.copy(security = SecurityAdvisor.sync(type, bp))
    }

    private fun starterScreens(features: Set<Feature>, auth: Component?, backend: Component?): List<Screen> {
        val home = Screen(newId("scr"), "Inicio", "Pantalla principal.", listOf(
            UiElement(newId("el"), ElementType.TITLE, "Inicio"),
            UiElement(newId("el"), ElementType.LIST, "Elementos principales", action = "Muestra el contenido principal", calls = backend?.id),
        ))
        if (Feature.LOGIN !in features) return listOf(home)
        val register = Screen(newId("scr"), "Registro", "Crear una cuenta.")
        val login = Screen(newId("scr"), "Iniciar sesión", "Entrada a la app.", listOf(
            UiElement(newId("el"), ElementType.TITLE, "Bienvenido"),
            UiElement(newId("el"), ElementType.INPUT, "Correo", data = "email"),
            UiElement(newId("el"), ElementType.PASSWORD, "Contraseña", data = "contraseña"),
            UiElement(newId("el"), ElementType.BUTTON, "Entrar", action = "Valida los datos e inicia sesión", navigateTo = home.id, calls = auth?.id, data = "email y contraseña"),
            UiElement(newId("el"), ElementType.LINK, "Crear cuenta", action = "Abre el registro", navigateTo = register.id),
        ))
        val registerFull = register.copy(elements = listOf(
            UiElement(newId("el"), ElementType.TITLE, "Crea tu cuenta"),
            UiElement(newId("el"), ElementType.INPUT, "Correo", data = "email"),
            UiElement(newId("el"), ElementType.PASSWORD, "Contraseña", data = "contraseña (mínimo 8 caracteres)"),
            UiElement(newId("el"), ElementType.BUTTON, "Registrarme", action = "Crea la cuenta y entra", navigateTo = home.id, calls = auth?.id, data = "email y contraseña"),
        ))
        return listOf(login, registerFull, home)
    }
}
