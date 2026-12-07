# LagSentinel

- **Qué hace:** vigila el MSPT/TPS del servidor; si el lag se mantiene, avisa al staff, encuentra los chunks más pesados (entidades + tile entities), guarda el incidente en un historial SQLite y puede mandar una alerta a Discord.
- **Comandos:** `/sentinel estado`, `/sentinel escanear`, `/sentinel top`, `/sentinel tp <n>`, `/sentinel historial`, `/sentinel reload`.
- **Permisos:** `lagsentinel.use`, `lagsentinel.scan`, `lagsentinel.tp`, `lagsentinel.alerts`, `lagsentinel.admin` (todos op por defecto).
- **Versión:** Paper 1.21.4+ · Java 21 · SQLite incluido en Paper, sin dependencias externas.
- **Técnico:** el escaneo se reparte en lotes de N chunks por tick para no generar el lag que busca; SQLite y el webhook (HttpClient async) corren fuera del hilo principal.

Compilar: `mvn package` → `target/LagSentinel-1.0.0.jar`

by FR · FRPROGRAMITY
