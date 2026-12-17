# Vibecodear

App Android nativa para planificar, especificar y supervisar proyectos de software hechos con agentes de IA
(Claude Code, Codex…). Local primero: sin nube, sin cuentas, sin consumo de APIs de IA.

Plan, arquitectura y decisiones: [docs/PLAN.md](docs/PLAN.md).

## Estado

Fase 1 lista: proyectos (crear, editar, archivar, duplicar, eliminar con confirmación), dashboard, persistencia Room,
tema oscuro/claro, exportación JSON y Markdown.

## Compilar

Requiere JDK 17+ y Android SDK (platform 37.2).

```bash
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest    # tests de dominio, Room (Robolectric), export y UI Compose
```
