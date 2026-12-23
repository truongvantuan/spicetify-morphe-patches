package app.spicetify.patches.spotify.ads

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.smali.ExternalLabel
import app.spicetify.patches.spotify.settings.NativeSettingsAbi
import app.spicetify.patches.spotify.settings.enableSetting
import app.spicetify.patches.spotify.settings.settingsPatch
import app.spicetify.patches.spotify.spotifyCompatibility
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import java.util.Properties

@Suppress("unused")
val playerAdCardsPatch = bytecodePatch(
    name = "Hide player ad cards",
    description = "Hides image brand-ad cards and embedded ad pages in Now Playing. " +
        "Does not suppress audio ads or other player overlays. Experimental.",
    default = true,
) {
    compatibleWith(spotifyCompatibility)
    dependsOn(settingsPatch)

    execute {
        val snapshot = Properties().apply {
            NativeSettingsAbi::class.java.getResourceAsStream("/ads/player-9.2.10.3040.properties")!!.use(::load)
        }
        for (type in snapshot.stringPropertyNames()) {
            val definition = classDefByOrNull(type)
                ?: throw PatchException("Spotify player advertising ABI changed: missing $type")
            if (NativeSettingsAbi.digest(definition) != snapshot.getProperty(type)) {
                throw PatchException("Spotify player advertising ABI changed: $type. Use the verified Spotify 9.2.10.3040 APK.")
            }
        }

        val method = mutableClassDefBy("Lp/lqi1;").methods.single {
            it.name == "invoke" && it.parameterTypes == listOf("Ljava/lang/Object;")
        }
        val instructions = method.implementation!!.instructions.toList()
        val sectionCase = instructions.indices.singleOrNull { index ->
            val read = instructions[index]
            if (read.opcode != Opcode.IGET) return@singleOrNull false
            val field = (read as? ReferenceInstruction)?.reference?.toString()
            val count = instructions.getOrNull(index + 1)
            val branch = instructions.getOrNull(index + 2)
            field == "Lcom/spotify/scrollsita/v1/Section;->b:I" &&
                count?.opcode == Opcode.CONST_16 &&
                (count as? NarrowLiteralInstruction)?.narrowLiteral == 30 &&
                branch?.opcode == Opcode.IF_NE &&
                (branch as? TwoRegisterInstruction)?.let {
                    it.registerA == (read as OneRegisterInstruction).registerA &&
                        it.registerB == (count as OneRegisterInstruction).registerA
                } == true
        } ?: throw PatchException("Expected one Now Playing image-ad section case in Lp/lqi1;->invoke.")
        val sectionRegister = (instructions[sectionCase] as OneRegisterInstruction).registerA
        val countRegister = (instructions[sectionCase + 1] as OneRegisterInstruction).registerA
        val branch = instructions[sectionCase + 2] as TwoRegisterInstruction
        if (branch.registerA != sectionRegister || branch.registerB != countRegister) {
            throw PatchException("Now Playing image-ad branch changed its section register.")
        }
        // When hidden, an invalid section case makes the first IF_NE skip to the next section, the same
        // null image-ad path the old boolean mapper took. With ads shown the section stays untouched.
        method.addInstructions(sectionCase + 2, """
            invoke-static/range {v$sectionRegister .. v$sectionRegister}, Lapp/spicetify/extension/spotify/ads/PlayerAdCards;->showImageBrandAdSection(I)I
            move-result v$sectionRegister
        """.trimIndent())

        val embeddedAd = mutableClassDefBy("Lp/zdw;").methods.single {
            it.name == "i" && it.returnType == "Z"
                && it.parameterTypes == listOf("Lcom/spotify/player/model/ContextTrack;")
        }
        val first = embeddedAd.getInstruction(0)
        if (first.opcode != Opcode.IGET_OBJECT
            || (first as ReferenceInstruction).reference.toString() != "Lp/zdw;->b:Ljava/lang/Object;"
        ) {
            throw PatchException("Expected the Now Playing embedded-ad predicate in Lp/zdw;->i.")
        }
        // The early return writes v0 before the body runs, so it must be a local, not a parameter.
        val parameterRegisters = embeddedAd.parameterTypes.sumOf { if (it == "J" || it == "D") 2 else 1 } + 1
        if (embeddedAd.implementation!!.registerCount <= parameterRegisters) {
            throw PatchException("Lp/zdw;->i has no free register for its hook.")
        }
        embeddedAd.addInstructionsWithLabels(0, """
            invoke-static {}, Lapp/spicetify/extension/spotify/ads/PlayerAdCards;->showEmbeddedAd()Z
            move-result v0
            if-nez v0, :show
            const/4 v0, 0x0
            return v0
        """.trimIndent(), ExternalLabel("show", first))
        enableSetting("hidePlayerAdCards")
    }
}
