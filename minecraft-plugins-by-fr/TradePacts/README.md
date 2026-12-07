# TradePacts

- **Qué hace:** los jugadores publican pactos de comercio ("doy esto que tengo en la mano, pido 32 diamantes"). El objeto queda en depósito y cualquiera puede cumplir el pacto desde un menú, aunque el creador esté desconectado; los pagos llegan a un buzón.
- **Comandos:** `/pacto` (tablón), `/pacto crear <material> <cantidad>`, `/pacto reclamar`, `/pacto cancelar <id>`.
- **Permisos:** `tradepacts.use` (todos), `tradepacts.limit.bypass` (op), `tradepacts.admin` (op).
- **Versión:** Paper 1.21.4+ · Java 21 · SQLite (por defecto) o MySQL con HikariCP.
- **Técnico:** consultas 100 % asíncronas, transacciones atómicas contra duplicación de objetos (si dos jugadores hacen click a la vez, solo uno gana y al otro se le devuelve todo).

Compilar: `mvn package` → `target/TradePacts-1.0.0.jar`

by FR · FRPROGRAMITY
