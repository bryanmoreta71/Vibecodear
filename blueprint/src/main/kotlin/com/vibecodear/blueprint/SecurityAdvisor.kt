package com.vibecodear.blueprint

import com.vibecodear.projects.domain.ProjectType
import com.vibecodear.blueprint.ComponentKind as K

/**
 * Offline rules engine (no AI): looks at the blueprint and suggests the security controls it needs,
 * each tied to the components that triggered it. References are OWASP ASVS 4 chapters, OWASP Top 10 (2021),
 * OWASP API Security Top 10 (2023), OWASP MASVS and the OWASP Top 10 for LLM applications.
 */
object SecurityAdvisor {

    /** Re-derives suggestions, keeping the owner's status/evidence, custom controls and any control with progress. */
    fun sync(type: ProjectType, bp: Blueprint): List<SecurityControl> {
        val ctx = Ctx(type, bp)
        val suggested = RULES.mapNotNull { r -> r.applies(ctx)?.let { r.toControl(it.distinct()) } }
        val ids = suggested.map { it.id }.toSet()
        val existing = bp.security.associateBy { it.id }
        val merged = suggested.map { s -> existing[s.id]?.let { e -> s.copy(status = e.status, evidence = e.evidence) } ?: s }
        val kept = bp.security.filter { it.id !in ids && (it.custom || it.status != SecurityStatus.NOT_STARTED) }
        return merged + kept
    }

    internal class Ctx(val type: ProjectType, val bp: Blueprint) {
        val isAndroid = type == ProjectType.ANDROID
        val isWeb = type in setOf(ProjectType.WEB, ProjectType.SAAS, ProjectType.FULL_STACK)
        fun ids(vararg kinds: K) = bp.components.filter { it.kind in kinds }.map { it.id }
        val backend = bp.components.filter { it.kind.layer == Layer.BACKEND }.map { it.id }
        val hasAuth = ids(K.AUTH).isNotEmpty() || bp.screens.any { s -> s.elements.any { it.type == ElementType.PASSWORD } }
        val hasInputs = bp.screens.any { s -> s.elements.any { it.type == ElementType.INPUT || it.type == ElementType.PASSWORD } }
        val sensitiveEntities = bp.entities.filter { e -> e.fields.any { it.sensitive } }
        fun anyOrNull(list: List<String>) = list.takeIf { it.isNotEmpty() }
        /** External services the client app calls directly (keys would ship inside the app). */
        val clientToExternal: List<String> = bp.connections.mapNotNull { c ->
            val from = bp.component(c.from); val to = bp.component(c.to)
            if (from?.kind?.layer == Layer.FRONTEND && to?.kind?.layer == Layer.EXTERNAL) to.id else null
        }
    }

    internal class Rule(
        val id: String, val category: String, val title: String, val requirement: String,
        val rationale: String, val verification: String, val severity: Severity, val references: List<String>,
        val applies: (Ctx) -> List<String>?,
    ) {
        fun toControl(componentIds: List<String>) =
            SecurityControl(id, category, title, requirement, rationale, verification, severity, references, componentIds)
    }

    private val always: (Ctx) -> List<String>? = { emptyList() }

    internal val RULES = listOf(
        // ---- Siempre ----
        Rule("SEC-01", "Gestión de secretos", "Secretos fuera del código",
            "Las API keys, tokens y contraseñas se leen de variables de entorno o de un gestor de secretos. `.env` está en `.gitignore` y solo se versiona `.env.example` sin valores.",
            "Un secreto subido a Git queda en el historial para siempre y cualquiera con acceso al repo puede usarlo.",
            "Escaneo de secretos del repositorio (por ejemplo gitleaks) sin hallazgos y `.env` ignorado por Git.",
            Severity.CRITICAL, listOf("OWASP Top 10 A02", "OWASP ASVS V14"), always),
        Rule("SEC-02", "Dependencias", "Dependencias actualizadas y auditadas",
            "Usar versiones mantenidas, fijar versiones y revisar vulnerabilidades conocidas antes de cada entrega.",
            "Gran parte de los ataques entran por librerías con fallos ya publicados.",
            "Informe de auditoría de dependencias (npm audit, OWASP Dependency-Check o Gradle) sin vulnerabilidades altas o críticas.",
            Severity.HIGH, listOf("OWASP Top 10 A06"), always),
        Rule("SEC-03", "Validación de entrada", "Validar toda entrada externa",
            "Validar tipo, longitud, formato y rango de todo lo que llega del usuario, de archivos o de la red, en el servidor (o en la app si no hay servidor).",
            "La entrada sin validar es la puerta a inyecciones, fallos y datos corruptos.",
            "Tests con entradas inválidas y límites (vacías, muy largas, caracteres especiales) que se rechazan con un error claro.",
            Severity.HIGH, listOf("OWASP Top 10 A03", "OWASP ASVS V5"), { c -> if (c.hasInputs || c.backend.isNotEmpty()) c.ids(K.CLIENT_APP) + c.backend else null }),
        Rule("SEC-04", "Registro y monitoreo", "Errores y logs sin datos sensibles",
            "Los mensajes de error al usuario no muestran detalles internos y los logs nunca incluyen contraseñas, tokens ni datos personales.",
            "Los logs y las trazas de error filtran información útil para un atacante.",
            "Revisión de los puntos de log y test que fuerza un error y comprueba la respuesta.",
            Severity.MEDIUM, listOf("OWASP Top 10 A09", "OWASP ASVS V7"), always),
        Rule("SEC-05", "Comunicación", "Solo conexiones cifradas (HTTPS)",
            "Toda comunicación por red usa TLS. No se permite tráfico en texto plano.",
            "Sin cifrado, cualquiera en la misma red puede leer o modificar los datos.",
            "Configuración que bloquea HTTP plano (network security config en Android, HSTS en web) y prueba de conexión.",
            Severity.HIGH, listOf("OWASP ASVS V9", "MASVS-NETWORK"), { c -> c.anyOrNull(c.backend + c.ids(K.EXTERNAL_API, K.AI_SERVICE, K.PAYMENTS, K.NOTIFICATIONS, K.ANALYTICS)) }),

        // ---- Autenticación y sesiones ----
        Rule("AUTH-01", "Autenticación", "Contraseñas con hash fuerte",
            "Guardar las contraseñas solo como hash con Argon2id o bcrypt (nunca en texto plano ni con MD5/SHA1). Exigir longitud mínima de 8 caracteres.",
            "Si roban la base de datos, los hashes fuertes impiden recuperar las contraseñas.",
            "Test que comprueba que la columna de contraseña guarda un hash Argon2id/bcrypt y que una contraseña corta se rechaza.",
            Severity.CRITICAL, listOf("OWASP ASVS V2", "OWASP Top 10 A07"), { c -> if (c.hasAuth) c.ids(K.AUTH) else null }),
        Rule("AUTH-02", "Autenticación", "Límite de intentos de inicio de sesión",
            "Limitar los intentos fallidos por cuenta y por IP, con espera creciente o bloqueo temporal.",
            "Sin límite, un atacante puede probar millones de contraseñas.",
            "Test que hace N intentos fallidos y comprueba que el siguiente se bloquea.",
            Severity.HIGH, listOf("OWASP API2:2023", "OWASP Top 10 A07"), { c -> if (c.hasAuth) c.ids(K.AUTH) else null }),
        Rule("AUTH-03", "Gestión de sesiones", "Sesiones y tokens seguros",
            "Los tokens de sesión expiran, se invalidan al cerrar sesión y se guardan de forma segura (Keystore en Android, cookies HttpOnly en web).",
            "Un token robado que no expira da acceso indefinido a la cuenta.",
            "Test que comprueba que tras cerrar sesión el token deja de funcionar y que caduca.",
            Severity.HIGH, listOf("OWASP ASVS V3"), { c -> if (c.hasAuth) c.ids(K.AUTH, K.CLIENT_APP) else null }),
        Rule("AUTH-04", "Autenticación", "Recuperación de contraseña segura",
            "El enlace o código de recuperación es de un solo uso, caduca en minutos y no revela si un correo está registrado.",
            "La recuperación mal hecha es una forma habitual de robar cuentas.",
            "Test de que un código usado o caducado se rechaza y que la respuesta es igual exista o no el correo.",
            Severity.MEDIUM, listOf("OWASP ASVS V2"), { c -> if (c.hasAuth) c.ids(K.AUTH) else null }),

        // ---- Control de acceso / API ----
        Rule("ACC-01", "Autorización", "Permiso comprobado en cada endpoint",
            "Cada petición al servidor comprueba en el servidor quién es el usuario y si puede hacer esa acción. Todo está denegado por defecto.",
            "El fallo de control de acceso es el riesgo número uno de OWASP.",
            "Tests que llaman a cada endpoint sin sesión y con un usuario sin permiso, y reciben 401/403.",
            Severity.CRITICAL, listOf("OWASP Top 10 A01", "OWASP API5:2023", "OWASP ASVS V4"), { c -> c.anyOrNull(c.ids(K.API, K.SERVICE)) }),
        Rule("ACC-02", "Autorización", "Cada usuario solo ve sus propios datos (IDOR/BOLA)",
            "Al pedir un recurso por id, el servidor verifica que pertenece al usuario (o que tiene permiso). Nunca confiar en el id que manda la app.",
            "Cambiar un número en la URL no debe dar acceso a los datos de otra persona.",
            "Test donde el usuario A pide un recurso del usuario B y recibe 403/404.",
            Severity.CRITICAL, listOf("OWASP API1:2023", "OWASP Top 10 A01"), { c -> if (c.hasAuth) c.anyOrNull(c.ids(K.API, K.SERVICE, K.DATABASE)) else null }),
        Rule("ACC-03", "Seguridad de API", "No devolver ni aceptar campos de más",
            "Las respuestas solo incluyen los campos necesarios y las peticiones solo aceptan campos permitidos (lista blanca).",
            "Evita filtrar datos internos y que alguien se suba a administrador enviando un campo extra.",
            "Test que envía un campo no permitido (por ejemplo «role») y comprueba que se ignora o rechaza.",
            Severity.HIGH, listOf("OWASP API3:2023"), { c -> c.anyOrNull(c.ids(K.API)) }),
        Rule("API-01", "Seguridad de API", "Límite de peticiones y de tamaño",
            "Limitar peticiones por usuario/IP, el tamaño del cuerpo y la paginación máxima.",
            "Sin límites, un solo cliente puede tumbar el servidor o disparar costos.",
            "Test que supera el límite y recibe 429, y que un cuerpo demasiado grande se rechaza.",
            Severity.HIGH, listOf("OWASP API4:2023"), { c -> c.anyOrNull(c.ids(K.API)) }),
        Rule("API-02", "Configuración", "CORS restringido y cabeceras de seguridad",
            "CORS solo permite los orígenes propios y se envían cabeceras de seguridad (CSP, X-Content-Type-Options, HSTS).",
            "Una configuración abierta permite que otras webs usen la API en nombre del usuario.",
            "Petición desde un origen no permitido que falla y revisión de cabeceras de respuesta.",
            Severity.MEDIUM, listOf("OWASP Top 10 A05", "OWASP API8:2023"), { c -> if (c.isWeb) c.anyOrNull(c.ids(K.API)) else null }),
        Rule("API-03", "Seguridad de API", "Inventario y documentación de endpoints",
            "Mantener una lista (por ejemplo OpenAPI) de todos los endpoints con su versión; retirar los que no se usen.",
            "Los endpoints olvidados o de prueba suelen quedar sin proteger.",
            "Archivo OpenAPI en el repo que coincide con las rutas reales.",
            Severity.LOW, listOf("OWASP API9:2023"), { c -> c.anyOrNull(c.ids(K.API)) }),
        Rule("LOG-01", "Registro y monitoreo", "Registro de eventos de seguridad",
            "Registrar inicios de sesión, fallos de acceso y cambios de permisos con fecha y usuario, y alertar ante patrones anómalos.",
            "Sin registros no se puede detectar ni investigar un ataque.",
            "Test que provoca un acceso denegado y comprueba que queda registrado sin datos sensibles.",
            Severity.MEDIUM, listOf("OWASP Top 10 A09", "OWASP ASVS V7"), { c -> c.anyOrNull(c.backend) }),

        // ---- Datos ----
        Rule("DB-01", "Inyección SQL", "Consultas parametrizadas",
            "Todas las consultas usan parámetros o un ORM. Nunca concatenar texto del usuario en SQL.",
            "La inyección SQL permite leer o borrar toda la base de datos.",
            "Búsqueda en el código de SQL construido con concatenación (sin resultados) y test con «' OR 1=1 --».",
            Severity.CRITICAL, listOf("OWASP Top 10 A03", "OWASP ASVS V5"), { c -> c.anyOrNull(c.ids(K.DATABASE, K.LOCAL_DB)) }),
        Rule("DB-02", "Copias de seguridad", "Copias de seguridad y restauración probada",
            "Copias automáticas y cifradas de la base de datos, y una prueba de restauración documentada.",
            "Sin copias, un fallo o un ataque de ransomware puede borrar todo.",
            "Registro de la última restauración de prueba correcta.",
            Severity.HIGH, listOf("OWASP ASVS V8"), { c -> c.anyOrNull(c.ids(K.DATABASE)) }),
        Rule("DB-03", "Base de datos", "Mínimo privilegio en la base de datos",
            "La aplicación se conecta con un usuario que solo tiene los permisos que necesita (sin permisos de administrador).",
            "Limita el daño si alguien consigue ejecutar consultas.",
            "Revisión de los permisos del usuario de conexión.",
            Severity.MEDIUM, listOf("OWASP ASVS V1", "OWASP ASVS V14"), { c -> c.anyOrNull(c.ids(K.DATABASE)) }),
        Rule("DB-04", "Protección de datos", "Cifrar los datos sensibles",
            "Los campos marcados como sensibles (datos personales, documentos, salud, pagos) se cifran en reposo y se minimizan.",
            "Si los datos se filtran, el cifrado evita que se puedan leer.",
            "Test o revisión que muestra que esos campos no se guardan en claro.",
            Severity.HIGH, listOf("OWASP Top 10 A02", "OWASP ASVS V6", "OWASP ASVS V8"),
            { c -> if (c.sensitiveEntities.isEmpty()) null else c.sensitiveEntities.mapNotNull { it.componentId } }),

        // ---- Android ----
        Rule("MOB-01", "Almacenamiento móvil", "Secretos y datos sensibles con Android Keystore",
            "Tokens y datos sensibles se cifran con claves del Android Keystore. Nada sensible en SharedPreferences en claro ni en archivos externos.",
            "Un teléfono rooteado o una copia de seguridad expone lo que esté guardado en claro.",
            "Revisión del almacenamiento y test que confirma que el valor guardado está cifrado.",
            Severity.HIGH, listOf("MASVS-STORAGE", "MASVS-CRYPTO"), { c -> if (c.isAndroid) c.ids(K.CLIENT_APP, K.LOCAL_DB) else null }),
        Rule("MOB-02", "Almacenamiento móvil", "Copias de seguridad de la app controladas",
            "Desactivar o limitar `allowBackup` y las reglas de extracción de datos para no copiar datos sensibles a la nube.",
            "Las copias automáticas pueden sacar los datos del dispositivo.",
            "Revisión del AndroidManifest y de data_extraction_rules.",
            Severity.MEDIUM, listOf("MASVS-STORAGE"), { c -> if (c.isAndroid) c.ids(K.CLIENT_APP) else null }),
        Rule("MOB-03", "Plataforma móvil", "Componentes exportados al mínimo",
            "Solo se exportan las activities, servicios y receivers imprescindibles, y los intents recibidos se validan.",
            "Otra app instalada podría abrir pantallas internas o enviar datos falsos.",
            "Revisión del manifest fusionado: solo la activity principal exportada.",
            Severity.MEDIUM, listOf("MASVS-PLATFORM"), { c -> if (c.isAndroid) c.ids(K.CLIENT_APP) else null }),
        Rule("MOB-04", "Código móvil", "Build de release protegido",
            "La versión de release usa R8/minificación, no es depurable y no escribe logs de depuración.",
            "Una app depurable o con logs facilita la ingeniería inversa.",
            "Revisión de buildTypes.release y prueba del APK de release.",
            Severity.MEDIUM, listOf("MASVS-RESILIENCE", "MASVS-CODE"), { c -> if (c.isAndroid) c.ids(K.CLIENT_APP) else null }),

        // ---- Web ----
        Rule("WEB-01", "XSS", "Protección contra XSS",
            "Escapar toda salida que venga del usuario, no usar innerHTML con datos externos y definir una Content-Security-Policy.",
            "El XSS permite ejecutar código en el navegador de otros usuarios y robar sus sesiones.",
            "Test que guarda «<script>alert(1)</script>» y comprueba que se muestra como texto.",
            Severity.HIGH, listOf("OWASP Top 10 A03", "OWASP ASVS V5"), { c -> if (c.isWeb) c.ids(K.CLIENT_APP) else null }),
        Rule("WEB-02", "CSRF", "Protección contra CSRF",
            "Si la sesión usa cookies, las acciones que cambian datos exigen token anti-CSRF o cookies SameSite=Strict/Lax.",
            "Otra web podría hacer acciones en nombre del usuario sin que lo sepa.",
            "Test que envía un POST sin token CSRF y recibe 403.",
            Severity.HIGH, listOf("OWASP ASVS V4"), { c -> if (c.isWeb && c.hasAuth) c.ids(K.CLIENT_APP, K.API) else null }),
        Rule("WEB-03", "Gestión de sesiones", "Cookies seguras",
            "Las cookies de sesión llevan Secure, HttpOnly y SameSite.",
            "Sin estas banderas la cookie se puede robar por XSS o por red.",
            "Revisión de las cabeceras Set-Cookie.",
            Severity.HIGH, listOf("OWASP ASVS V3"), { c -> if (c.isWeb && c.hasAuth) c.ids(K.AUTH) else null }),

        // ---- Archivos ----
        Rule("FILE-01", "Subida de archivos", "Subida de archivos segura",
            "Validar tipo real y tamaño máximo, renombrar con nombres aleatorios, guardar fuera de la carpeta pública y servir con permisos por usuario (URLs firmadas).",
            "Un archivo malicioso subido puede ejecutarse o exponer archivos de otros.",
            "Tests que suben un archivo demasiado grande y uno con extensión falsa, y ambos se rechazan.",
            Severity.HIGH, listOf("OWASP ASVS V12"), { c -> c.anyOrNull(c.ids(K.FILE_STORAGE)) }),

        // ---- Servicios externos ----
        Rule("EXT-01", "SSRF", "Prevención de SSRF",
            "Si el servidor descarga URLs, solo permite dominios de una lista blanca y bloquea IPs internas.",
            "Un atacante podría hacer que el servidor ataque la red interna.",
            "Test que pide una URL interna (127.0.0.1, 169.254.169.254) y se rechaza.",
            Severity.HIGH, listOf("OWASP Top 10 A10", "OWASP API7:2023"), { c -> if (c.backend.isNotEmpty()) c.anyOrNull(c.ids(K.EXTERNAL_API, K.AI_SERVICE)) else null }),
        Rule("EXT-02", "Integraciones", "Respuestas de terceros validadas",
            "Validar y limitar lo que devuelven las APIs externas, con tiempos de espera y reintentos acotados.",
            "Un proveedor caído o comprometido no debe tumbar ni engañar a tu app.",
            "Test con una respuesta externa inválida o lenta que se maneja sin fallar.",
            Severity.MEDIUM, listOf("OWASP API10:2023"), { c -> c.anyOrNull(c.ids(K.EXTERNAL_API, K.AI_SERVICE, K.PAYMENTS)) }),
        Rule("EXT-03", "Gestión de secretos", "Claves de terceros solo en el servidor",
            "La app no llama directamente a servicios que requieren una clave secreta: pasa por tu servidor, que guarda la clave.",
            "Cualquier clave dentro de la app se puede extraer del APK o del código web.",
            "Búsqueda de claves en el código del cliente sin resultados.",
            Severity.CRITICAL, listOf("OWASP Top 10 A02", "MASVS-STORAGE"), { c -> c.anyOrNull(c.clientToExternal) }),
        Rule("PAY-01", "Pagos", "Pagos solo con el proveedor y verificación en servidor",
            "Nunca manejar datos de tarjeta: usar el checkout del proveedor. Confirmar compras en el servidor y verificar la firma de los webhooks.",
            "Evita fraude con compras falsas y el alcance de PCI-DSS.",
            "Test que envía un webhook sin firma válida y se rechaza.",
            Severity.CRITICAL, listOf("OWASP ASVS V11", "PCI-DSS"), { c -> c.anyOrNull(c.ids(K.PAYMENTS)) }),
        Rule("AI-01", "IA", "Protección contra prompt injection",
            "Separar instrucciones del sistema de los datos del usuario, no dar a la IA permisos para acciones sin confirmación y validar su salida antes de usarla.",
            "Un texto malicioso puede hacer que la IA ignore tus reglas o filtre datos.",
            "Tests con entradas que intentan cambiar las instrucciones y no lo consiguen.",
            Severity.HIGH, listOf("OWASP Top 10 para LLM: LLM01"), { c -> c.anyOrNull(c.ids(K.AI_SERVICE)) }),
        Rule("AI-02", "IA", "Privacidad de los datos enviados a la IA",
            "Enviar al modelo solo los datos necesarios, nunca secretos, y anonimizar datos personales cuando sea posible.",
            "Lo que se envía a un proveedor de IA sale de tu control.",
            "Revisión de los prompts enviados (con datos de prueba) sin datos personales innecesarios.",
            Severity.HIGH, listOf("OWASP Top 10 para LLM: LLM02"), { c -> c.anyOrNull(c.ids(K.AI_SERVICE)) }),
        Rule("NOT-01", "Notificaciones", "Notificaciones sin datos sensibles",
            "Las notificaciones no muestran datos privados en la pantalla de bloqueo y los tokens push se asocian a cada usuario.",
            "Las notificaciones se ven aunque el teléfono esté bloqueado.",
            "Revisión de los textos de notificación.",
            Severity.LOW, listOf("MASVS-PRIVACY"), { c -> c.anyOrNull(c.ids(K.NOTIFICATIONS)) }),
        Rule("PRIV-01", "Privacidad", "Analítica con consentimiento y sin datos personales",
            "Pedir consentimiento cuando lo exija la ley y no enviar datos personales a la analítica.",
            "La analítica es una fuente común de filtraciones y multas.",
            "Revisión de los eventos enviados.",
            Severity.MEDIUM, listOf("MASVS-PRIVACY"), { c -> c.anyOrNull(c.ids(K.ANALYTICS)) }),
    )
}
