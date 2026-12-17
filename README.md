# Vibecodear

App Android nativa para planificar, especificar y supervisar proyectos de software hechos con agentes de IA
(Claude Code, Codex…). Local primero: sin nube, sin cuentas, sin consumo de APIs de IA.

Plan, arquitectura y decisiones: [docs/PLAN.md](docs/PLAN.md).

## Estado

Funcional de punta a punta: proyectos, asistente «¿Qué necesita tu app?», diagrama editable (arquitectura, flujo de
pantallas, datos), diseñador de pantallas, tareas, requisitos, decisiones, seguridad OWASP con verificación por evidencia,
bóveda de claves con biometría, subida a GitHub (o `.zip`) y lectura de los avances de la IA. Detalle en el plan.

## Compilar

Requiere JDK 17+ y Android SDK (platform 37.2).

```bash
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest    # tests de dominio, Room (Robolectric), export y UI Compose
```
