# ThreatScale

- **Qué hace:** dificultad adaptativa por jugador. Cada jugador tiene una amenaza (0-100) según su equipo y su racha de combate; los mobs hostiles que aparecen cerca suben vida, daño y velocidad por rangos (Calma → Alerta → Peligro → Pesadilla) y sueltan más XP. Morir baja la amenaza.
- **Comandos:** `/amenaza`, `/amenaza ver <jugador>`, `/amenaza barra`, `/amenaza reset <jugador>`, `/amenaza reload`.
- **Permisos:** `threatscale.use` (todos), `threatscale.view.others` (op), `threatscale.exempt` (nadie por defecto), `threatscale.admin` (op).
- **Versión:** Paper 1.21.4+ · Java 21 · sin base de datos (usa PersistentDataContainer).
- **Técnico:** AttributeModifiers con NamespacedKey propia, rangos 100 % configurables, BossBar de Adventure que solo se actualiza cuando cambia el valor.

Compilar: `mvn package` → `target/ThreatScale-1.0.0.jar`

by FR · FRPROGRAMITY
