# Minecraft Plugins · by FR

Tres plugins originales para **Paper 1.21.4+ (Java 21)**, escritos desde cero por **Cristopher Pinales (FR) — FRPROGRAMITY**.
Cada uno muestra un área distinta del desarrollo de plugins: economía entre jugadores, gameplay y herramientas para el staff.

| Plugin | Para qué sirve | Lo que demuestra |
|---|---|---|
| [TradePacts](TradePacts/) | Pactos de comercio con depósito seguro y buzón offline | SQLite/MySQL con HikariCP, consultas asíncronas, transacciones anti-duplicación, menús paginados |
| [ThreatScale](ThreatScale/) | Dificultad adaptativa: los mobs escalan según la amenaza de cada jugador | AttributeModifiers, PersistentDataContainer, BossBars de Adventure, rangos configurables |
| [LagSentinel](LagSentinel/) | Detecta lag, encuentra los chunks culpables y avisa por Discord | Escaneo con presupuesto por tick, worker thread, HttpClient async, historial en SQLite |

## Compilar

Cada plugin es un proyecto Maven independiente:

```bash
cd TradePacts && mvn package
```

El `.jar` queda en `target/`. GitHub Actions compila los tres en cada push (`.github/workflows/build.yml`).

## Buenas prácticas aplicadas

- Ninguna consulta a base de datos corre en el hilo principal del servidor.
- La API de Bukkit solo se usa en el hilo principal (los callbacks vuelven con `Bukkit.getScheduler().runTask`).
- Sin credenciales en el repo: `config.yml` trae valores de ejemplo y el webhook de Discord va vacío.
- Mensajes 100 % configurables con MiniMessage.

## Licencia

MIT — ver [LICENSE](LICENSE).

---
by FR · FRPROGRAMITY
