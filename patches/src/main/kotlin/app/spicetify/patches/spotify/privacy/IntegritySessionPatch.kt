package app.spicetify.patches.spotify.privacy

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.spicetify.patches.spotify.spotifyCompatibility
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference

/**
 * Disables Spotify's Play Integrity session plugin at construction. The plugin is one of the
 * session plugins registered in the app's plugin registry; the patch flips only that plugin's
 * enabled argument to false, leaving the neighbouring plugins untouched.
 *
 * This is an experimental mitigation for accounts that stop loading playback after a day on a
 * re-signed build (issue #45). It does not create a Play Integrity token and cannot undo a
 * server-side account flag; use a fresh account or stock Spotify if the account is already flagged.
 */
@Suppress("unused")
val integritySessionPatch = bytecodePatch(
    name = "Disable Play Integrity session plugin",
    description = "Stops Spotify's PlayIntegritySessionPlugin from starting its session checks. " +
        "Experimental mitigation for re-signed builds whose playback stops loading after a day; " +
        "does not bypass a server-side account flag.",
    default = false,
) {
    compatibleWith(spotifyCompatibility)

    execute {
        val owner = mutableListOf<Pair<String, String>>()
        classDefForEach { definition ->
            for (method in definition.methods) {
                val instructions = method.implementation?.instructions ?: continue
                if (instructions.any { instruction ->
                        val reference = (instruction as? ReferenceInstruction)?.reference as? StringReference
                        reference?.string == "PlayIntegritySessionPlugin"
                    }
                ) owner += definition.type to method.name
            }
        }
        if (owner.size != 1) {
            throw PatchException("Expected one PlayIntegritySessionPlugin registration, found ${owner.size}.")
        }
        val (type, name) = owner.single()
        val method = mutableClassDefBy(type).methods.single { it.name == name }
        val code = method.implementation!!.instructions.toList()
        val marker = code.indexOfFirst { instruction ->
            val reference = (instruction as? ReferenceInstruction)?.reference as? StringReference
            reference?.string == "PlayIntegritySessionPlugin"
        }
        if (marker < 0) throw PatchException("PlayIntegritySessionPlugin registration disappeared.")
        val callIndex = (marker + 1 until minOf(code.size, marker + 12)).firstOrNull { index ->
            val instruction = code[index]
            instruction.opcode == Opcode.INVOKE_DIRECT &&
                ((instruction as? ReferenceInstruction)?.reference as? MethodReference)?.returnType == "V"
        } ?: throw PatchException("PlayIntegritySessionPlugin registration has no constructor call.")
        val call = code[callIndex] as FiveRegisterInstruction
        val enabled = call.registerF
        val previous = code.getOrNull(callIndex - 1)
        if (previous?.opcode != Opcode.CONST_4 || (previous as NarrowLiteralInstruction).narrowLiteral != 1) {
            throw PatchException("PlayIntegritySessionPlugin registration changed its enabled argument.")
        }
        method.addInstructions(callIndex, "const/4 v$enabled, 0x0")
        method.addInstructions(callIndex + 2, "const/4 v$enabled, 0x1")
    }
}
