# Recordatorios

App Android personal de recordatorios y listas que usa como base un calendario aparte de Google
Calendar llamado **Recordatorios**. La app lee y escribe ese calendario a través del
Calendar Provider de Android (el calendario sincronizado del teléfono), así que cualquier
recordatorio que se cree o se mueva desde Google Calendar o desde Claude aparece solo.

## Cómo funciona

- **Notificación persistente**: cuando llega la hora de un evento del calendario
  "Recordatorios", aparece una notificación fija con tres botones: **Hecho**, **15 min** y **Más…**.
- **Más…**: abre una hoja sin entrar a la app, para posponer (15 min, 1 h, 3 h, esta noche,
  mañana 9:00, el lunes o fecha a elección), cambiar el estado, marcar hecho o cancelar.
- **Hecho**: agrega `✅ ` al principio del título del evento. El evento queda en el calendario
  como historial y la notificación desaparece.
- **Posponer**: mueve el evento en el calendario. El recordatorio vuelve a quedar pendiente y
  suena cuando llega la nueva hora.
- **Repetir aviso**: si un recordatorio vencido sigue sin marcarse como hecho, la notificación
  vuelve a sonar cada 1 hora contando desde la hora programada. El intervalo se cambia en el
  menú (⋮) → **Repetir aviso…**: no repetir, 15 min, 30 min, 1 h, 2 h o 3 h.
- **Deslizar la notificación**: no cambia el calendario; vuelve a aparecer a los 10 minutos.
- **Lista**: agrupa en Vencidos, Hoy, Mañana, Próximos y En espera (de los últimos 30 días y
  el próximo año; lo que está en espera, desde hace un año). Tildar = hecho (con "Deshacer"). Tocar = la misma hoja de opciones, más
  **Editar**. Botón **+** = agregar.
- **Aviso de en espera**: los lunes a las 18:00, si hay algo en espera, llega una notificación
  que lo enumera y pregunta si sacarlo de espera: **Sacar todos**, **Elegir…** (marcar cuáles) o
  **Dejar así** (no cambia nada y vuelve a preguntar en el próximo turno). En el menú (⋮) → **Aviso de en espera…** se cambia a todos los días, se cambia
  la hora, se apaga o se ve en el momento (**Ver ahora**). Lo que sale de espera y ya venció
  avisa enseguida; si tenía más de 30 días, además pasa a la fecha y hora actuales.
- **Eventos de todo el día** suenan a las 9:00.
- **Eventos que se repiten**: hecho/posponer/editar afecta solo esa fecha (crea una excepción
  en la serie), no toda la serie.
- **Después de reiniciar** el teléfono (o de cambiar hora / zona horaria / actualizar la app)
  vuelve a programar todo y muestra lo que esté vencido.
- Cuando cambia algo en el calendario (por ejemplo, lo sincroniza Google) la app lo nota en
  segundos; además revisa cada 15 minutos por las dudas.

### Estados (para Claude o para editar a mano)

El estado es un prefijo del **título** del evento. Para cambiarlo se reemplaza el prefijo; el
resto del título no cambia.

| Estado | Título | Qué hace la app |
|---|---|---|
| Pendiente | `Llamar al banco` | Avisa a la hora y repite |
| En curso | `▶️ Llamar al banco` | Avisa una vez, sin repetir; se muestra con la etiqueta |
| En espera | `⏸️ Llamar al banco` | No avisa; queda en la sección "En espera" |
| Hecho | `✅ Llamar al banco` | No se muestra |
| Cancelado | `❌ Llamar al banco` | No se muestra |

Si Claude reprograma un recordatorio en espera y tiene que volver a sonar, hay que quitarle el `⏸️ `.
Uno en espera se sigue viendo hasta un año después de su fecha (los demás, 30 días).
Los títulos que empiezan con `📋` son listas, no recordatorios.

## Diseño

Interfaz inspirada en iOS: títulos grandes, filas agrupadas en tarjetas, casillas redondas y
efecto vidrio (desenfoque real en la barra inferior en Android 12 o superior; en versiones
anteriores queda translúcida). Tiene tema claro y oscuro: el botón de sol / luna, arriba, los
alterna, y en el menú (⋮) → **Tema…** se puede volver a "Según el teléfono". El widget sigue
siempre el tema del teléfono.

## Listas

Listas tipo Keep (súper, valija, pendientes sin fecha) con ítems para tildar.

- **En la app**, pestaña **Listas**: **+** crea una lista. Dentro de una lista se agregan ítems
  abajo, se tildan, se tocan para editarlos o borrarlos, y el menú (⋮) permite cambiar el
  nombre, borrar los tildados o borrar la lista.
- **Widget**: mantener apretada la pantalla de inicio → Widgets → Recordatorios → **Listas**.
  Al agregarlo pregunta si mostrar todas las listas o una sola.
  Tocar un ítem lo tilda o destilda sin abrir la app; **⟳** sincroniza, **+** agrega y el
  título abre la app.

### Formato en el calendario (para Claude o para editar a mano)

Cada lista es **un evento** del calendario "Recordatorios". No aparece como recordatorio ni suena.

| Campo | Valor |
|---|---|
| Título | `📋 ` + nombre de la lista, p. ej. `📋 Súper` |
| Fecha | Todo el día, **la fecha de hoy** (la del día en que se crea o se edita) |
| Descripción | Un ítem por línea: `☐ ` pendiente, `✅ ` hecho |
| Repetición / avisos | Ninguno |

```
☐ Leche
☐ Pan
✅ Café
```

La app reconoce las listas por el `📋` del título, **no** por la fecha. Pero la fecha importa para
sincronizar: el teléfono no baja eventos muy lejanos (con 2035 la lista no aparecía). Por eso cada
cambio hecho desde la app o el widget mueve la lista a hoy, y si una pasa más de 90 días sin
cambios la app la trae a hoy sola. En Google Calendar se ve como un evento de todo el día que no suena.

Al leer, la app es tolerante: una línea sin casilla cuenta como pendiente; también entiende
`[ ]` / `[x]`, viñetas (`- `) y el HTML que genera el editor web de Google Calendar. Cuando la app
guarda un cambio, reescribe la descripción en el formato canónico de arriba.

**Instrucciones para Claude** (con el conector de Google Calendar):

- *Ver las listas*: buscar `📋` en el calendario "Recordatorios" (pueden tener cualquier fecha).
- *Crear*: un evento de todo el día **con la fecha de hoy** en el calendario "Recordatorios", con
  el título y la descripción de la tabla, sin notificaciones.
- *Editar*: **leer el evento justo antes**, cambiar solo las líneas necesarias y guardar la
  descripción completa, para no pisar lo que se tildó en el teléfono. En el mismo cambio, **mover
  el evento a la fecha de hoy**.
- *Borrar*: eliminar el evento.

Por ejemplo, alcanza con pedir: *"agregá huevos y yerba a la lista Súper del calendario
Recordatorios (formato del README de la app)"*.

Si el teléfono y el chat cambian **la misma lista** antes de que el teléfono sincronice, puede
quedar solo uno de los dos cambios. Tocar **⟳** en el widget antes de tildar trae lo último.

## Instalar

1. En Google Calendar (web) crear un calendario nuevo llamado exactamente **Recordatorios**.
2. En el teléfono, abrir la app Google Calendar → Configuración → la cuenta → **Recordatorios**
   y activar **Sincronizar**.
3. Bajar `Recordatorios.apk` del último release:
   <https://github.com/juanmamix/Recordatorios/releases/latest> e instalarlo
   (Android va a pedir permitir instalar apps de esa fuente).
4. Abrir la app y aceptar los permisos de **calendario** y **notificaciones**.
5. Seguir el aviso de la app para sacarla de la **optimización de batería**
   (en Samsung: Ajustes → Aplicaciones → Recordatorios → Batería → **Sin restricciones**).
   Sin esto, Samsung puede atrasar los avisos.

Las alarmas exactas usan el permiso `USE_EXACT_ALARM`, que en Android 13+ se concede solo.

## Compilar

Cada push compila el APK con GitHub Actions (`.github/workflows/build.yml`): queda como
artefacto del run y como release `build-N`. El APK está firmado con una clave fija que está
en el repo (`app/recordatorios.keystore`), así cada versión se instala encima de la anterior
sin desinstalar. Es una app personal, no para Play Store.

Antes de compilar se corren los tests (formato de listas, estados y horarios) (`./gradlew testReleaseUnitTest`).

Localmente: `./gradlew assembleRelease` (requiere Android SDK).
