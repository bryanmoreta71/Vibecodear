# Vibecodear — Plan técnico

Fuente de verdad: la especificación maestra (antes "AUREL Forge", renombrada a **Vibecodear** por decisión del dueño).
Este documento registra la arquitectura acordada, las desviaciones y el avance por fase.

## Stack

Kotlin · Jetpack Compose (Material 3, tema propio) · Clean Architecture + MVVM · Hilt · Room · DataStore ·
Coroutines/Flow · Kotlinx Serialization · Navigation Compose (rutas tipadas) · SAF para archivos.
AGP 9.5 (Kotlin integrado) · Kotlin 2.4 · KSP · minSdk 29 · compileSdk 37.2 · targetSdk 37.
Tests: JUnit, Turbine, Robolectric (Room y Compose UI en JVM).

## Módulos Gradle

| Módulo | Responsabilidad | Estado |
|---|---|---|
| `app` | Entrada, navegación adaptable (NavigationSuiteScaffold), ajustes (DataStore) | Fase 1 |
| `core` | Dispatcher de I/O y reloj inyectables | Fase 1 |
| `design_system` | Colores, tipografía, formas, componentes (tarjetas, chips, estados vacíos/carga, diálogo de confirmación) | Fase 1 |
| `database` | **Añadido**: una sola base Room para todos los módulos (ver D1) | Fase 1 |
| `projects` | Dominio, repositorio y pantallas de proyectos + dashboard | Fase 1 |
| `export` | Exportación JSON/Markdown determinista vía SAF | Fase 1 (básico) |
| `github_sync` | **Añadido por petición del dueño**: subir especificaciones a repos de GitHub (ver D4) | Fase 1.5 |
| `credentials` | Bóveda AES-256-GCM con Android Keystore + biometría | Fase 1.5 (núcleo) / 4 |
| `requirements`, `specifications`, `agent_instructions` | Requisitos, JSON + validación, instrucciones para agentes | Fase 2 |
| `architecture` | Editor de diagramas nativo | Fase 3 |
| `security` | Políticas, amenazas, checklists | Fase 4 |
| `tasks`, `documentation`, `audit` | Tareas, ADRs, historial | Fases 2/5 |

Dependencias: `app → projects, export, database, design_system, core`; `export → projects`; `projects → database, design_system, core`. Sin ciclos.
Los módulos de fases futuras se crean cuando tienen funcionalidad real (la especificación prohíbe pantallas vacías).

## Modelo de datos (Fase 1)

`projects(id UUID PK, name, description, type, status, objectives, target_users, constraints, technologies JSON, archived, created_at, updated_at)`
Índices en `updated_at` y `archived`. Esquemas exportados en `database/schemas/`.
Entidades de fases futuras (Requirement, Diagram, Credential, AuditEvent…) referencian `projects.id` con FK `ON DELETE CASCADE`.

## Decisiones

- **D1 — Base de datos única (`:database`).** La especificación no listaba este módulo. Una sola base permite claves foráneas reales entre proyecto, requisitos, tareas y auditoría. Toda subida de versión exige una `Migration` explícita y su test; nunca `fallbackToDestructiveMigration`.
- **D2 — Dashboard en `:projects`.** Hoy solo resume proyectos. Cuando existan seguridad/arquitectura se moverá a un módulo agregador.
- **D3 — Sin copia en la nube.** `allowBackup=false` y reglas de extracción que excluyen todo: la futura bóveda de credenciales no debe salir del dispositivo.
- **D4 — Integración con GitHub (petición del dueño, desviación de la política "sin red").** Opcional: el núcleo sigue funcionando offline.
  - Token: PAT *fine-grained* limitado a los repos elegidos, permiso `Contents: read/write` (+ `Pull requests` si se usan PRs). Se guarda cifrado con AES-256-GCM; la clave vive en Android Keystore; acceso con biometría.
  - Qué se sube: una carpeta `.vibecodear/` (project.json, especificaciones, políticas de seguridad) y `AGENTS.md` / `CLAUDE.md` generados, para que Claude Code / Codex lean la estructura y las políticas directamente del repo.
  - Cómo: API REST de GitHub (Git Data: blobs → tree → commit → ref), un solo commit por subida, en una rama `vibecodear/<fecha>` y opcionalmente un PR, para que el humano revise antes de `main`.
  - Nunca se suben: valores secretos, `.env`, tokens. Se verifica que `.gitignore` excluya `.env`.
  - Cada subida queda registrada (repo, rama, commit SHA, archivos) sin datos sensibles.

## Fases

| Fase | Contenido | Estado |
|---|---|---|
| 1 | Base: proyectos (crear, editar, archivar, duplicar, eliminar con confirmación), dashboard, Room, design system, export JSON/MD | **Hecha** |
| 1.5 | Bóveda mínima (token GitHub) + `github_sync` | Siguiente |
| 2 | Requisitos, restricciones, JSON + JSON Schema, versionado, instrucciones para agentes | Pendiente |
| 3 | Editor de diagramas | Pendiente |
| 4 | Seguridad + credenciales completas + `.env` | Pendiente |
| 5 | Memoria del proyecto, auditoría, documentación | Pendiente |
| 6 | Preparación del controlador de agentes | Pendiente |

## Ambigüedades y riesgos

- "PDF/SVG/PNG" de diagramas y "ZIP" llegan con las fases 3 y 2.
- "JSON Schema validation": no hay una librería ligera estándar en Android; en Fase 2 se evaluará una validación propia acotada antes de añadir dependencias.
- **Firma del APK:** cada build en un entorno nuevo usa una clave de depuración distinta; Android no deja instalar encima y desinstalar borra los datos locales. Hace falta una clave de firma estable (secreto en GitHub Actions) antes de depender de la app con datos reales.
- Textos en español escritos directamente en Kotlin (`shortcut:` pasar a `strings.xml` si se añade otro idioma).
