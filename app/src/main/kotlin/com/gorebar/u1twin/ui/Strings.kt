package com.gorebar.u1twin.ui

import android.content.Context
import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalConfiguration
import com.gorebar.u1twin.domain.gcode.Feature
import com.gorebar.u1twin.domain.model.PrintResult
import com.gorebar.u1twin.domain.model.PrintStatus
import com.gorebar.u1twin.domain.watch.PrintAlert
import com.gorebar.u1twin.twin3d.CameraMode
import com.gorebar.u1twin.twin3d.ColorMode

/** Texts in Kotlin: a missing translation does not compile. */
interface Strings {
    val tagline: String
    val address: String
    val addressHint: String
    val connect: String
    val tryDemo: String
    val invalidAddress: String
    val unreachable: String
    val demo: String
    val live: String
    val backToLive: String
    val connecting: String
    val offline: String
    val changePrinter: String
    val noPrint: String
    val loadingModel: String
    val modelFailed: String
    val xray: String
    val only3d: String
    val showControls: String
    val colorBy: String
    val show: String
    val ghost: String
    val heads: String
    val bed: String
    val upcoming: String
    val noChanges: String
    val empty: String
    val inUse: String
    val switches: String
    val timeMachine: String
    val watch: String
    val stopWatching: String
    val notificationsBlocked: String
    val liveUpdatesTitle: String
    val liveUpdatesText: String
    val openSettings: String
    val notNow: String
    val progressChannel: String
    val alertsChannel: String
    val refresh: String
    val controls: String
    val pause: String
    val resume: String
    val cancelPrint: String
    val cancelTitle: String
    val cancelConfirm: String
    val cancelText: String
    val keepPrinting: String
    val speed: String
    val fan: String
    val fanHint: String
    val temperatures: String
    val heat: String
    val turnOff: String
    val pieces: String
    val piecesHint: String
    val excluded: String
    val lastPiece: String
    val printingNow: String
    val exclude: String
    val excludeText: String
    val close: String
    val library: String
    val files: String
    val history: String
    val libraryFailed: String
    val retry: String
    val nothingYet: String
    val deleted: String
    val prints: String
    val printing: String
    val filament: String
    val success: String
    val filaments: String
    val headEmpty: String
    val otherColor: String
    val headsHint: String
    val printerBusy: String
    val clearBed: String
    val seeIn3d: String
    val print: String
    val pickFile: String
    val preview: String
    val commandRefused: String
    val commandLost: String
    val search: String
    val searching: String
    val webcam: String
    val webcamWaiting: String
    val light: String
    val forgetPause: String
    val addFile: String
    val uploading: String
    val uploadFailed: String
    val notGcode: String
    val makeVideo: String
    val makingVideo: String
    val videoFailed: String
    fun pauseAfter(layer: Int): String
    fun pauseSet(layer: Int): String
    fun stoppedAt(layer: Int): String
    fun piece(number: Int): String
    fun excludeTitle(piece: String): String
    fun layers(count: Int): String
    fun otherMaterial(wanted: String, loaded: String): String
    fun result(result: PrintResult): String
    fun finishesAt(time: String): String
    fun alert(alert: PrintAlert): String
    fun layer(current: Int, total: Int): String
    fun remaining(minutes: Int): String
    fun nextChange(layer: Int, minutes: Int?): String
    fun head(number: Int): String
    fun grams(value: Float): String
    fun twinDescription(percent: Int, head: Int): String
    fun status(status: PrintStatus): String
    fun camera(mode: CameraMode): String
    fun color(mode: ColorMode): String
    fun feature(feature: Feature): String
}

val strings: Strings
    @Composable @ReadOnlyComposable
    get() = stringsFor(LocalConfiguration.current)

/** For notifications and widgets, outside of Compose UI. */
fun Context.strings(): Strings = stringsFor(resources.configuration)

private fun stringsFor(configuration: Configuration) =
    if (configuration.locales[0].language == "es") Spanish else English

internal fun printName(fileName: String): String? =
    fileName.substringAfterLast('/').removeSuffix(".gcode").ifEmpty { null }

internal fun duration(minutes: Int) = if (minutes < 60) "$minutes min" else "${minutes / 60} h ${minutes % 60} min"

private object English : Strings {
    override val tagline = "Your Snapmaker U1, live and in 3D"
    override val address = "Printer address"
    override val addressHint = "192.168.1.50"
    override val connect = "Connect"
    override val tryDemo = "Try the demo"
    override val invalidAddress = "Type an IP or a name, such as 192.168.1.50"
    override val unreachable = "No printer answers there. Check the address and that you are on the same Wi-Fi."
    override val demo = "Demo"
    override val live = "Live"
    override val backToLive = "Back to live"
    override val connecting = "Connecting"
    override val offline = "Reconnecting"
    override val changePrinter = "Change printer"
    override val noPrint = "Nothing printing"
    override val loadingModel = "Loading the model"
    override val modelFailed = "The 3D model could not be loaded"
    override val xray = "X-ray"
    override val only3d = "3D view only"
    override val showControls = "Show controls"
    override val colorBy = "Color by"
    override val show = "Show"
    override val ghost = "What is left, as a hologram"
    override val heads = "Toolheads"
    override val bed = "Bed"
    override val upcoming = "Next head changes"
    override val noChanges = "No more changes in this print"
    override val empty = "Empty"
    override val inUse = "In use"
    override val switches = "changes"
    override val timeMachine = "Time machine: pick a layer"
    override val watch = "Follow with the app closed"
    override val stopWatching = "Stop following"
    override val notificationsBlocked = "Allow notifications in Settings to follow the print"
    override val liveUpdatesTitle = "Progress always in sight"
    override val liveUpdatesText = "Turn on live notifications for U1 Twin to see the progress in the status bar and on the lock screen."
    override val openSettings = "Open settings"
    override val notNow = "Not now"
    override val progressChannel = "Print progress"
    override val alertsChannel = "Print alerts"
    override val refresh = "Refresh"
    override val controls = "Controls"
    override val pause = "Pause"
    override val resume = "Resume"
    override val cancelPrint = "Cancel"
    override val cancelConfirm = "Cancel print"
    override val cancelTitle = "Cancel this print?"
    override val cancelText = "The printer stops and cools down. It cannot be resumed."
    override val keepPrinting = "Keep printing"
    override val speed = "Speed"
    override val fan = "Fan"
    override val fanHint = "The file sets the fan too, and may change it again shortly."
    override val temperatures = "Temperatures"
    override val heat = "Heat"
    override val turnOff = "Turn off"
    override val pieces = "Pieces"
    override val piecesHint = "Has one come loose? Pick it here or in the 3D view to skip it."
    override val excluded = "Skipped"
    override val lastPiece = "The only one left"
    override val printingNow = "Printing now"
    override val exclude = "Skip"
    override val excludeText = "It stays as it is and the rest goes on. It cannot be undone."
    override val close = "Close"
    override val library = "Files and history"
    override val files = "Files"
    override val history = "History"
    override val libraryFailed = "The printer does not answer"
    override val retry = "Retry"
    override val nothingYet = "Nothing here yet"
    override val deleted = "file deleted"
    override val prints = "prints"
    override val printing = "printing"
    override val filament = "filament"
    override val success = "success"
    override val filaments = "Filaments"
    override val headEmpty = "That head has no filament"
    override val otherColor = "Different colour"
    override val headsHint = "Tap a filament to change its head."
    override val printerBusy = "The printer is busy with another print."
    override val clearBed = "Check that the bed is empty and clean."
    override val seeIn3d = "See in 3D"
    override val print = "Print"
    override val pickFile = "Print a file"
    override val preview = "Preview"
    override val commandRefused = "The printer refused"
    override val commandLost = "No confirmation from the printer. Check its state before trying again."
    override val search = "Search the network"
    override val searching = "Looking for printers nearby…"
    override val webcam = "Printer camera"
    override val webcamWaiting = "Waiting for the camera"
    override val light = "Light"
    override val forgetPause = "Remove the pause"
    override val addFile = "Add a file"
    override val uploading = "Sending to the printer"
    override val uploadFailed = "The file could not be sent"
    override val notGcode = "Only .gcode files can be printed"
    override val makeVideo = "Make a video of the print growing"
    override val makingVideo = "Making the video"
    override val videoFailed = "The video could not be made"
    override fun pauseAfter(layer: Int) = "Pause after layer $layer"
    override fun pauseSet(layer: Int) = "Will pause after layer $layer"
    override fun stoppedAt(layer: Int) = "It stopped around layer $layer"
    override fun piece(number: Int) = "Piece $number"
    override fun excludeTitle(piece: String) = "Skip ${piece.lowercase()}?"
    override fun layers(count: Int) = "$count layers"
    override fun otherMaterial(wanted: String, loaded: String) = "Sliced for $wanted, but it has $loaded"
    override fun result(result: PrintResult) = when (result) {
        PrintResult.COMPLETED -> "Done"
        PrintResult.CANCELLED -> "Cancelled"
        PrintResult.FAILED -> "Failed"
        PrintResult.RUNNING -> "Printing"
    }
    override fun finishesAt(time: String) = "Ends $time"
    override fun alert(alert: PrintAlert) = when (alert) {
        PrintAlert.FINISHED -> "Print finished"
        PrintAlert.PAUSED -> "Print paused"
        PrintAlert.OUT_OF_FILAMENT -> "Out of filament"
        PrintAlert.ERROR -> "The printer has a problem"
    }
    override fun layer(current: Int, total: Int) = "Layer $current of $total"
    override fun remaining(minutes: Int) = "${duration(minutes)} left"
    override fun nextChange(layer: Int, minutes: Int?) =
        "Layer $layer" + (minutes?.let { if (it < 1) " · now" else " · in ${duration(it)}" } ?: "")
    override fun head(number: Int) = "Head $number"
    override fun grams(value: Float) = "%.1f g".format(value)
    override fun twinDescription(percent: Int, head: Int) =
        "3D view of the print, $percent percent done" + if (head > 0) ", head $head in use" else ""
    override fun status(status: PrintStatus) = when (status) {
        PrintStatus.STANDBY -> "Ready"
        PrintStatus.PRINTING -> "Printing"
        PrintStatus.PAUSED -> "Paused"
        PrintStatus.COMPLETE -> "Done"
        PrintStatus.CANCELLED -> "Cancelled"
        PrintStatus.ERROR -> "Error"
    }
    override fun camera(mode: CameraMode) = when (mode) {
        CameraMode.FREE -> "Free camera"
        CameraMode.FOLLOW -> "Follow the nozzle"
        CameraMode.TOP -> "Top view"
        CameraMode.CINEMA -> "Cinema"
    }
    override fun color(mode: ColorMode) = when (mode) {
        ColorMode.FILAMENT -> "Filament"
        ColorMode.FEATURE -> "Type"
        ColorMode.SPEED -> "Speed"
        ColorMode.HEIGHT -> "Height"
    }
    override fun feature(feature: Feature) = when (feature) {
        Feature.OTHER -> "Other"
        Feature.OUTER_WALL -> "Outer wall"
        Feature.INNER_WALL -> "Inner wall"
        Feature.OVERHANG -> "Overhang"
        Feature.SPARSE_INFILL -> "Infill"
        Feature.SOLID_INFILL -> "Solid infill"
        Feature.TOP -> "Top"
        Feature.BOTTOM -> "Bottom"
        Feature.BRIDGE -> "Bridge"
        Feature.GAP_INFILL -> "Gap fill"
        Feature.SUPPORT -> "Support"
        Feature.SUPPORT_INTERFACE -> "Support interface"
        Feature.PRIME_TOWER -> "Prime tower"
        Feature.SKIRT -> "Skirt and brim"
        Feature.TRAVEL -> "Travel"
    }
}

private object Spanish : Strings {
    override val tagline = "Tu Snapmaker U1, en directo y en 3D"
    override val address = "Dirección de la impresora"
    override val addressHint = "192.168.1.50"
    override val connect = "Conectar"
    override val tryDemo = "Probar la demo"
    override val invalidAddress = "Escribe una IP o un nombre, como 192.168.1.50"
    override val unreachable = "Ahí no responde ninguna impresora. Revisa la dirección y que estés en la misma wifi."
    override val demo = "Demo"
    override val live = "En directo"
    override val backToLive = "Volver al directo"
    override val connecting = "Conectando"
    override val offline = "Reconectando"
    override val changePrinter = "Cambiar de impresora"
    override val noPrint = "Sin impresión"
    override val loadingModel = "Cargando el modelo"
    override val modelFailed = "No se ha podido cargar el modelo 3D"
    override val xray = "Rayos X"
    override val only3d = "Solo la vista 3D"
    override val showControls = "Mostrar controles"
    override val colorBy = "Colorear por"
    override val show = "Mostrar"
    override val ghost = "Lo que falta, como holograma"
    override val heads = "Cabezales"
    override val bed = "Cama"
    override val upcoming = "Próximos cambios de cabezal"
    override val noChanges = "No quedan cambios en esta impresión"
    override val empty = "Vacío"
    override val inUse = "En uso"
    override val switches = "cambios"
    override val timeMachine = "Máquina del tiempo: elige una capa"
    override val watch = "Seguir con la app cerrada"
    override val stopWatching = "Dejar de seguir"
    override val notificationsBlocked = "Permite las notificaciones en Ajustes para seguir la impresión"
    override val liveUpdatesTitle = "El progreso, siempre a la vista"
    override val liveUpdatesText = "Activa las notificaciones en directo de U1 Twin para ver el progreso en la barra de estado y en la pantalla de bloqueo."
    override val openSettings = "Abrir ajustes"
    override val notNow = "Ahora no"
    override val progressChannel = "Progreso de la impresión"
    override val alertsChannel = "Avisos de la impresión"
    override val refresh = "Actualizar"
    override val controls = "Controles"
    override val pause = "Pausar"
    override val resume = "Reanudar"
    override val cancelPrint = "Cancelar"
    override val cancelConfirm = "Cancelar impresión"
    override val cancelTitle = "¿Cancelar esta impresión?"
    override val cancelText = "La impresora se para y se enfría. No se puede reanudar."
    override val keepPrinting = "Seguir imprimiendo"
    override val speed = "Velocidad"
    override val fan = "Ventilador"
    override val fanHint = "El fichero también controla el ventilador y puede volver a cambiarlo enseguida."
    override val temperatures = "Temperaturas"
    override val heat = "Calentar"
    override val turnOff = "Apagar"
    override val pieces = "Piezas"
    override val piecesHint = "¿Se ha soltado una? Elígela aquí o tócala en el 3D para dejar de imprimirla."
    override val excluded = "Excluida"
    override val lastPiece = "La única que queda"
    override val printingNow = "Imprimiéndose ahora"
    override val exclude = "Excluir"
    override val excludeText = "Se queda como está y las demás continúan. No se puede deshacer."
    override val close = "Cerrar"
    override val library = "Ficheros e historial"
    override val files = "Ficheros"
    override val history = "Historial"
    override val libraryFailed = "La impresora no responde"
    override val retry = "Reintentar"
    override val nothingYet = "Aún no hay nada"
    override val deleted = "fichero borrado"
    override val prints = "impresiones"
    override val printing = "imprimiendo"
    override val filament = "filamento"
    override val success = "éxito"
    override val filaments = "Filamentos"
    override val headEmpty = "Ese cabezal no tiene filamento"
    override val otherColor = "Otro color"
    override val headsHint = "Toca un filamento para cambiarlo de cabezal."
    override val printerBusy = "La impresora está ocupada con otra impresión."
    override val clearBed = "Comprueba que la cama está vacía y limpia."
    override val seeIn3d = "Ver en 3D"
    override val print = "Imprimir"
    override val pickFile = "Imprimir un fichero"
    override val preview = "Vista previa"
    override val commandRefused = "La impresora no lo ha aceptado"
    override val commandLost = "La impresora no lo ha confirmado. Mira cómo está antes de repetirlo."
    override val search = "Buscar en la red"
    override val searching = "Buscando impresoras cerca…"
    override val webcam = "Cámara de la impresora"
    override val webcamWaiting = "Esperando a la cámara"
    override val light = "Luz"
    override val forgetPause = "Quitar la pausa"
    override val addFile = "Añadir un fichero"
    override val uploading = "Enviando a la impresora"
    override val uploadFailed = "No se ha podido enviar el fichero"
    override val notGcode = "Solo se pueden imprimir ficheros .gcode"
    override val makeVideo = "Crear un vídeo de la pieza creciendo"
    override val makingVideo = "Creando el vídeo"
    override val videoFailed = "No se ha podido crear el vídeo"
    override fun pauseAfter(layer: Int) = "Pausar tras la capa $layer"
    override fun pauseSet(layer: Int) = "Pausará tras la capa $layer"
    override fun stoppedAt(layer: Int) = "Se paró hacia la capa $layer"
    override fun piece(number: Int) = "Pieza $number"
    override fun excludeTitle(piece: String) = "¿Excluir la ${piece.lowercase()}?"
    override fun layers(count: Int) = "$count capas"
    override fun otherMaterial(wanted: String, loaded: String) = "Laminado para $wanted, pero tiene $loaded"
    override fun result(result: PrintResult) = when (result) {
        PrintResult.COMPLETED -> "Terminada"
        PrintResult.CANCELLED -> "Cancelada"
        PrintResult.FAILED -> "Fallida"
        PrintResult.RUNNING -> "Imprimiéndose"
    }
    override fun finishesAt(time: String) = "Termina $time"
    override fun alert(alert: PrintAlert) = when (alert) {
        PrintAlert.FINISHED -> "Impresión terminada"
        PrintAlert.PAUSED -> "Impresión en pausa"
        PrintAlert.OUT_OF_FILAMENT -> "Sin filamento"
        PrintAlert.ERROR -> "La impresora tiene un problema"
    }
    override fun layer(current: Int, total: Int) = "Capa $current de $total"
    override fun remaining(minutes: Int) = "Quedan ${duration(minutes)}"
    override fun nextChange(layer: Int, minutes: Int?) =
        "Capa $layer" + (minutes?.let { if (it < 1) " · ya" else " · en ${duration(it)}" } ?: "")
    override fun head(number: Int) = "Cabezal $number"
    override fun grams(value: Float) = "%.1f g".format(value)
    override fun twinDescription(percent: Int, head: Int) =
        "Vista 3D de la impresión, $percent por ciento" + if (head > 0) ", cabezal $head en uso" else ""
    override fun status(status: PrintStatus) = when (status) {
        PrintStatus.STANDBY -> "Lista"
        PrintStatus.PRINTING -> "Imprimiendo"
        PrintStatus.PAUSED -> "En pausa"
        PrintStatus.COMPLETE -> "Terminada"
        PrintStatus.CANCELLED -> "Cancelada"
        PrintStatus.ERROR -> "Error"
    }
    override fun camera(mode: CameraMode) = when (mode) {
        CameraMode.FREE -> "Cámara libre"
        CameraMode.FOLLOW -> "Seguir la boquilla"
        CameraMode.TOP -> "Vista cenital"
        CameraMode.CINEMA -> "Cine"
    }
    override fun color(mode: ColorMode) = when (mode) {
        ColorMode.FILAMENT -> "Filamento"
        ColorMode.FEATURE -> "Tipo"
        ColorMode.SPEED -> "Velocidad"
        ColorMode.HEIGHT -> "Altura"
    }
    override fun feature(feature: Feature) = when (feature) {
        Feature.OTHER -> "Otros"
        Feature.OUTER_WALL -> "Pared exterior"
        Feature.INNER_WALL -> "Pared interior"
        Feature.OVERHANG -> "Voladizo"
        Feature.SPARSE_INFILL -> "Relleno"
        Feature.SOLID_INFILL -> "Relleno sólido"
        Feature.TOP -> "Superior"
        Feature.BOTTOM -> "Inferior"
        Feature.BRIDGE -> "Puente"
        Feature.GAP_INFILL -> "Huecos"
        Feature.SUPPORT -> "Soporte"
        Feature.SUPPORT_INTERFACE -> "Interfaz de soporte"
        Feature.PRIME_TOWER -> "Torre de purga"
        Feature.SKIRT -> "Falda y borde"
        Feature.TRAVEL -> "Viaje"
    }
}
