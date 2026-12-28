package com.gorebar.u1twin.domain.model

import java.io.IOException

/** Everything the app can ask the printer to do. */
sealed interface PrinterCommand {
    data object Pause : PrinterCommand
    data object Resume : PrinterCommand
    data object Cancel : PrinterCommand

    /** 100 is what the slicer asked for. */
    data class SetSpeed(val percent: Int) : PrinterCommand

    /** Part cooling of the head in use. */
    data class SetFan(val percent: Int) : PrinterCommand

    /** 0 turns it off. */
    data class SetHeadTemperature(val head: Int, val degrees: Int) : PrinterCommand
    data class SetBedTemperature(val degrees: Int) : PrinterCommand

    /** Leaves one piece unfinished and goes on with the rest. There is no way back. */
    data class ExcludeObject(val name: String) : PrinterCommand

    /** Pauses once [layer] is done, to put a magnet or a nut in. Null forgets it. */
    data class PauseAfterLayer(val layer: Int?) : PrinterCommand

    data class SetLight(val on: Boolean) : PrinterCommand

    /** [headByTool] says which physical head prints each logical tool of the file. */
    data class Start(val fileName: String, val headByTool: Map<Int, Int>) : PrinterCommand
}

/** The printer answered, but refused. */
class CommandRejectedException(message: String) : IOException(message)
