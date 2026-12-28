# U1 Twin en español

[Instalación y firma](RELEASES.md) · [Cambios](../CHANGELOG.md) · [English](GUIDE.md)

## Primera conexión

Descarga el APK de [Releases](https://github.com/Gorebar/Snapmaker-U1-Twin-Android/releases).
Necesitas Android 9 o posterior y OpenGL ES 3.0. En Android 13 o posterior, ve a
**Ajustes → Aplicaciones → U1 Twin → Idioma** y elige español, inglés o el idioma del sistema.
En versiones anteriores se usa el idioma del móvil, con inglés como opción predeterminada.

Pulsa **Probar la demo** para explorar tres piezas sin impresora. Para usar la U1, conecta el móvil a la misma red,
concede el permiso de red local si aparece y pulsa **Buscar en la red**. Si no la encuentra, escribe la IP de la
pantalla de la U1 o un nombre con puerto como `u1.local:7125`. Comprueba si la red de invitados aísla los equipos.
La conexión local usa HTTP sin cifrar. No expongas Moonraker a internet.

## Explorar la pieza

- Gira con un dedo, desplaza y amplía con dos. Un doble toque vuelve a encuadrar.
  Alterna entre vista libre, seguimiento de boquilla, vista superior y cine. Puedes ocultar los controles.
- Arrastra la barra de capas para ver el pasado o anticipar el resultado. **Volver al directo** recupera la posición actual.
  Mover la barra solo cambia la vista. Para insertar una tuerca, elige una capa futura y pulsa **Pausar tras la capa**.
  La pausa se ejecuta al empezar la siguiente y se puede retirar antes.
- En rayos X, activa el holograma pendiente y colorea por filamento, tipo, velocidad o altura.
  Filtra paredes interiores y exteriores, voladizos, rellenos, tapas, bases, puentes, huecos, soportes,
  interfaces, torre de purga, falda, borde y otros trazos.
- Consulta el cabezal activo, material, temperatura, gramos, desgaste y próximos cambios.
  La vista 3D interpola la trayectoria con 0,4 segundos de retraso. Comprueba el resultado físico con la cámara y la luz.
- Con Android 10 o posterior, exporta desde rayos X un modelo de varias capas. El MP4 se guarda en
  **Movies/U1 Twin** y se puede compartir. Es una reconstrucción de la impresión.

## Preparar y controlar una impresión

En **Ficheros e historial**, abre un trabajo de la impresora, añade un `.gcode` laminado o compártelo desde Android.
Si el nombre existe, la aplicación añade un número. Previsualiza el modelo y toca cada filamento para asignar el cabezal.
Revisa los avisos de material, color y cabezal vacío. Comprueba que la cama está despejada antes de imprimir.

| Opción | Qué conviene saber |
| --- | --- |
| Pausar, reanudar y cancelar | Cancelar termina el trabajo de forma irreversible. Si falta la confirmación, comprueba el estado antes de repetir una orden. |
| Omitir una pieza | Activa **Label objects** al laminar. Toca la pieza en el modelo o la lista y confirma. No se puede deshacer ni omitir la última. |
| Velocidad y ventilación | Del 50 al 150 % de la velocidad del laminador y del 0 al 100 % del ventilador. El fichero puede volver a modificarlo. |
| Calentar o apagar | El selector permite de 30 a 300 °C por cabezal y de 30 a 100 °C para la cama. Son límites de la interfaz. |
| Historial | Consulta tiempos, consumo, resultados y tasa de éxito. Si el fichero sigue disponible, abre una impresión fallida o cancelada para estimar la capa de parada. |

## Seguimiento

Pulsa la campana durante la impresión y permite las notificaciones. Puedes pausar y reanudar desde el aviso,
consultar capa y hora prevista y recibir alertas de pausa, fin, error y falta de filamento por cabezal.
Activa las notificaciones en directo si el móvil lo admite. El seguimiento termina al acabar el trabajo,
al desactivarlo o tras 30 minutos sin conexión. El widget permite actualizar a mano y, sin seguimiento,
se refresca aproximadamente cada media hora.

## Límites de la beta

Probada originalmente con una U1, firmware 2.2.0 y Snapmaker Orca 2.4.3. La cámara puede tardar varios minutos en apagarse.
Se conservan los ajustes anteriores de nivelación, calibración de flujo y cámara rápida. El flujo se restablece al cambiar de cabezal.
Los modelos grandes pueden agotar la memoria. Al reconectar pueden aparecer capas de una pieza omitida y la estimación
de parada puede desviarse una capa. Para actualizar, instala el nuevo APK firmado sobre la versión anterior.
