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
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import java.util.Properties

private const val PLAYER_ADS = "Lapp/spicetify/extension/spotify/ads/PlayerAdCards;"

@Suppress("unused")
val playerAdCardsPatch = bytecodePatch(
    name = "Hide player ad cards",
    description = "Hides image brand-ad cards, embedded ad pages, video ads, and interrupting ads in " +
        "Now Playing and playback. Does not hide Home and Browse brand ads. Experimental.",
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

        // Video-ad formats are selected by this single helper for the fullscreen video-ad overlay,
        // embedded video ads, and interrupting video ads. Its null result means no video ad is ready.
        val videoFormat = mutableClassDefBy("Lp/pu0;").methods.single {
            it.name == "b" && it.parameterTypes == listOf("Lp/np0;", "Ljava/util/List;")
                && it.returnType == "Lp/h2z0;"
        }
        val videoCode = videoFormat.implementation!!.instructions.toList()
        val videoReturn = videoCode.indices.singleOrNull { index ->
            val instruction = videoCode[index]
            val previous = videoCode.getOrNull(index - 1)
            instruction.opcode == Opcode.RETURN_OBJECT && previous?.opcode == Opcode.MOVE_RESULT_OBJECT &&
                (previous as OneRegisterInstruction).registerA == (instruction as OneRegisterInstruction).registerA
        } ?: throw PatchException("Expected the selected video-ad format return in Lp/pu0;->b.")
        val videoRegister = (videoCode[videoReturn] as OneRegisterInstruction).registerA
        videoFormat.addInstructions(videoReturn, """
            invoke-static {v$videoRegister}, $PLAYER_ADS->filterVideoAd(Ljava/lang/Object;)Ljava/lang/Object;
            move-result-object v$videoRegister
            check-cast v$videoRegister, Lp/h2z0;
        """.trimIndent())

        // GetAds responses from every ad slot converge at Lp/ux0;->c. Empty the ad list on both
        // completed paths so callers take their existing "no ad available" branch.
        val getAds = mutableClassDefBy("Lp/ux0;").methods.single {
            it.name == "c" && it.parameterTypes == listOf("Lp/ux0;", "Ljava/util/Map;", "Lp/zbo;")
                && it.returnType == "Ljava/lang/Object;"
        }
        val getAdsCode = getAds.implementation!!.instructions.toList()
        val resumedReturn = getAdsCode.indices.singleOrNull { index ->
            val instruction = getAdsCode[index]
            val previous = getAdsCode.getOrNull(index - 1)
            instruction.opcode == Opcode.RETURN_OBJECT &&
                previous?.opcode == Opcode.INVOKE_STATIC &&
                (previous as ReferenceInstruction).reference.toString() == "Lp/ix5;->o0(Ljava/lang/Object;)V" &&
                (previous as FiveRegisterInstruction).let {
                    it.registerCount == 1 && it.registerC == (instruction as OneRegisterInstruction).registerA
                }
        } ?: throw PatchException("Expected the resumed GetAds result return in Lp/ux0;->c.")
        val finalReturn = getAdsCode.lastIndex.takeIf { index ->
            getAdsCode[index].opcode == Opcode.RETURN_OBJECT &&
                getAdsCode.getOrNull(index - 1)?.opcode == Opcode.RETURN_OBJECT
        } ?: throw PatchException("Expected the immediate GetAds result return in Lp/ux0;->c.")
        for (index in listOf(resumedReturn, finalReturn).sortedDescending()) {
            val register = (getAdsCode[index] as OneRegisterInstruction).registerA
            getAds.addInstructions(index, """
                invoke-static {v$register}, $PLAYER_ADS->filterGetAds(Ljava/lang/Object;)Ljava/lang/Object;
                move-result-object v$register
            """.trimIndent())
        }

        // The slot stream feeds interrupting ads and update events separately from GetAds. Ending
        // this ad-only stream normally when hidden makes its collectors take their existing empty path.
        val slotStream = mutableClassDefBy("Lp/iee1;").methods.single {
            it.name == "collect" && it.parameterTypes == listOf("Lp/ep50;", "Lp/wbo;")
                && it.returnType == "Ljava/lang/Object;"
        }
        slotStream.addInstructionsWithLabels(0, """
            invoke-static {}, $PLAYER_ADS->hidePlaybackAds()Z
            move-result v0
            if-eqz v0, :native
            sget-object v0, Lp/n5o1;->a:Lp/n5o1;
            return-object v0
        """.trimIndent(), ExternalLabel("native", slotStream.getInstruction(0)))

        // The interrupting video-ad trigger shares the same one-at-a-time ad controller.
        val interruptingAd = mutableClassDefBy("Lp/fhc0;").methods.single {
            it.name == "f" && it.parameterTypes == listOf("Lp/wgc0;", "Lp/wbo;")
                && it.returnType == "Ljava/lang/Object;"
        }
        interruptingAd.addInstructionsWithLabels(0, """
            invoke-static {}, $PLAYER_ADS->hidePlaybackAds()Z
            move-result v0
            if-eqz v0, :native
            sget-object v0, Lp/n5o1;->a:Lp/n5o1;
            return-object v0
        """.trimIndent(), ExternalLabel("native", interruptingAd.getInstruction(0)))

        // InStream audio/video ad pushes arrive on their own subscription, started here.
        val inStream = mutableClassDefBy("Lp/aq0;").methods.single {
            it.name == "start" && it.parameterTypes.isEmpty() && it.returnType == "V"
        }
        inStream.addInstructionsWithLabels(0, """
            invoke-static {}, $PLAYER_ADS->hidePlaybackAds()Z
            move-result v0
            if-eqz v0, :native
            return-void
        """.trimIndent(), ExternalLabel("native", inStream.getInstruction(0)))
    }
}
