# Vibecodear — Plan técnico

Fuente de verdad: la especificación maestra (antes "AUREL Forge", renombrada a **Vibecodear** por decisión del dueño).
Este documento registra la arquitectura acordada, las desviaciones y el avance.

## Stack

Kotlin · Jetpack Compose (Material 3, tema propio) · Clean Architecture + MVVM · Hilt · Room · DataStore ·
Coroutines/Flow · Kotlinx Serialization · Navigation Compose (rutas tipadas) · SAF para archivos · BiometricPrompt.
AGP 9.5 (Kotlin integrado) · Kotlin 2.4 · KSP · minSdk 29 · compileSdk 37.2 · targetSdk 37.
Tests: JUnit, Turbine, Robolectric (Room, Compose UI y capturas en JVM).

## Cómo se usa

1. **Crear proyecto** → se abre la pestaña *Diagrama* con «¿Qué necesita tu app?» (cuentas, servidor, offline, archivos,
   pagos, notificaciones, IA, panel de administración). Las respuestas generan el **plano**.
2. **Plano** (pestañas del proyecto):
   - *Diagrama*: piezas por capa (frontend, backend, datos, externos), arrastrables, con conexiones, zoom, filtros y «Ordenar».
     Vistas de flujo de pantallas (derivada) y modelo de datos (entidades, campos sensibles, relaciones).
   - *Pantallas* (opcional): diseñador tipo teléfono; cada elemento dice qué hace, a qué pantalla lleva y qué pieza del backend usa.
   - *Trabajo*: tareas para la IA (generadas del plano, copiables como instrucción), requisitos RF/RNF/RN/RT, decisiones ADR.
   - *Seguridad*: controles OWASP sugeridos según el tipo de app y sus piezas; el dueño los verifica con evidencia.
   - *Claves*: bóveda de credenciales con biometría; muestra las variables que la IA dice necesitar; exporta `.env` con aviso.
3. **Subir a GitHub** → un commit en la rama principal con `AGENTS.md`, `CLAUDE.md`, `.vibecodear/*.json`,
   `docs/ARCHITECTURE.md` (Mermaid), `.claude/` (permisos + hook que instala el SDK). También descargable como `.zip`.
4. La IA trabaja en Claude Code y escribe su informe en `.vibecodear/status.json` (esquema incluido).
5. **Leer avances** → la app muestra tareas hechas, tests, problemas, commits, piezas fuera del plano (aprobables) y
   colorea el diagrama por estado.

## Módulos Gradle

| Módulo | Responsabilidad |
|---|---|
| `app` | Entrada (FragmentActivity), navegación, centro del proyecto con pestañas, ajustes |
| `core` | Dispatcher de I/O y reloj inyectables |
| `design_system` | Colores, tipografía, componentes (tarjetas, chips, desplegable, estados vacíos/carga, confirmación) |
| `database` | Una sola base Room (v2): proyectos, plano, versiones, auditoría, informes de la IA, credenciales |
| `projects` | Proyectos + dashboard |
| `export` | JSON/Markdown del proyecto vía SAF |
| `blueprint` | Plano: modelo, repositorio (con historial y auditoría), asistente, asesor de seguridad, planificador de tareas, lector de `status.json` |
| `architecture` | Lienzo de diagramas, asistente, diseñador de pantallas, historial, salud en el dashboard |
| `planning` | Tareas, requisitos, decisiones y seguridad |
| `agent_instructions` | Paquete "arquitecto" para el repo (+ `.zip`) e instrucciones copiables |
| `credentials` | Bóveda AES-256-GCM (Keystore, biometría para claves del proyecto) |
| `github_sync` | Conexión, subida, lectura de avances |

Dependencias sin ciclos: `app → architecture, planning, github_sync, credentials, export, projects…`;
`architecture, planning → blueprint → projects, database`; `github_sync → agent_instructions, blueprint, credentials`.

## Decisiones

- **D1 — Base de datos única (`:database`).** Claves foráneas reales y `ON DELETE CASCADE`. Cada versión nueva lleva migración (automática si basta) y test; nunca `fallbackToDestructiveMigration`.
- **D2 — Dashboard en `:projects`** con una ranura para la salud del plano, que aporta `:architecture` (evita el ciclo).
- **D3 — Sin copia en la nube.** `allowBackup=false` y reglas de extracción que excluyen todo.
- **D4 — Integración con GitHub (petición del dueño, desviación de la política "sin red").** Opcional: todo lo demás funciona offline.
  - Token *fine-grained* (`Contents: read/write`) cifrado con AES-256-GCM, clave en Android Keystore.
  - Un solo commit en la rama principal vía Git Data API; nunca `force`. Repos vacíos se inician con la Contents API. `status.json` y `.gitignore` solo se crean si no existen.
  - El hook se ejecuta con `bash`, así funciona aunque el repo o el `.zip` pierdan el bit de ejecución.
  - Nunca se suben valores secretos: `.env.example` solo lleva nombres.
- **D5 — El plano es un único documento JSON por proyecto** (tabla `blueprints`), no una tabla por concepto. Todo lo derivado (diagramas, JSON para la IA, tareas, seguridad, Mermaid) sale de él, así nunca se contradicen. `normalized()` elimina referencias rotas en cada guardado; cada subida guarda una versión restaurable.
- **D6 — Módulos agrupados.** En vez de `requirements`, `specifications`, `tasks`, `security`, `documentation`, `audit` por separado: `blueprint` (dominio), `architecture` y `planning` (UI). Menos módulos, mismas funciones.
- **D7 — Protocolo de informe.** La IA escribe `.vibecodear/status.json` (esquema en `.vibecodear/schemas/`). La app lo lee con límites de tamaño y texto. Lo que dice la IA se muestra aparte: **solo el dueño marca un control como verificado, y solo con evidencia escrita** (regla en el dominio, con test).
- **D8 — Diagramas para teléfono.** Capas de arriba a abajo, dos piezas por fila, ajuste automático al abrir.

## Ambigüedades y riesgos

- Exportar diagramas a PNG/PDF/SVG: no incluido. Los diagramas se publican como Mermaid en `docs/ARCHITECTURE.md`, que GitHub dibuja.
- Validación JSON Schema genérica dentro de la app: no incluida. La app valida su propio formato al leer; el esquema se entrega a la IA.
- **Firma del APK.** Clave de release propia (RSA 4096, alias `vibecodear`), guardada solo por el dueño, nunca en el repo.
  `assembleRelease` la toma de `VIBECODEAR_KEYSTORE` y `VIBECODEAR_KEYSTORE_PASSWORD`; en GitHub Actions, de los secretos
  `VIBECODEAR_KEYSTORE_BASE64` y `VIBECODEAR_KEYSTORE_PASSWORD` (artefacto `vibecodear-release`). Si se pierde la clave,
  no se puede actualizar la app instalada: habría que desinstalar y se perderían los datos locales.
- Textos en español directamente en Kotlin (`shortcut:` pasar a `strings.xml` si se añade otro idioma).
- Sin emulador en el entorno de desarrollo: la UI se prueba con Robolectric (interacciones y capturas), no en un dispositivo real.
