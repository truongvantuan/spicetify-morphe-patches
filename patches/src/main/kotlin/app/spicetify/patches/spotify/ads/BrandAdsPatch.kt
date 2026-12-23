package app.spicetify.patches.spotify.ads

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.spicetify.patches.spotify.settings.NativeSettingsAbi
import app.spicetify.patches.spotify.settings.enableSetting
import app.spicetify.patches.spotify.settings.settingsPatch
import app.spicetify.patches.spotify.spotifyCompatibility
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import java.util.Properties

private data class AdsHook(val owner: String, val methodName: String, val field: String, val helper: String)

@Suppress("unused")
val brandAdsPatch = bytecodePatch(
    name = "Hide Home and Browse ads",
    description = "Hides image and video brand-ad sections on Home and Browse. " +
        "Does not suppress audio ads, player ads, or upgrade prompts. Experimental.",
    default = true,
) {
    compatibleWith(spotifyCompatibility)
    dependsOn(settingsPatch)

    execute {
        val snapshot = Properties().apply {
            NativeSettingsAbi::class.java.getResourceAsStream("/ads/9.2.10.3040.properties")!!.use(::load)
        }
        for (type in snapshot.stringPropertyNames()) {
            val definition = classDefByOrNull(type)
                ?: throw PatchException("Spotify advertising ABI changed: missing $type")
            if (NativeSettingsAbi.digest(definition) != snapshot.getProperty(type)) {
                throw PatchException("Spotify advertising ABI changed: $type. Use the verified Spotify 9.2.10.3040 APK.")
            }
        }

        for ((owner, methodName, field, helper) in listOf(
            AdsHook(owner = "Lp/wt90;", methodName = "invoke",
                field = "Lcom/spotify/casita/v1/resolved/HomeStructure;->a:Lp/ebc0;", helper = "home"),
            AdsHook(owner = "Lp/w2s;", methodName = "o",
                field = "Lcom/spotify/casita/v1/resolved/HomeStructure;->a:Lp/ebc0;", helper = "home"),
            AdsHook(owner = "Lp/ad81;", methodName = "a",
                field = "Lcom/spotify/browsita/v1/resolved/BrowseStructure;->a:Lp/ebc0;", helper = "browse"),
        )) {
            val method = mutableClassDefBy(owner).methods.single { it.name == methodName }
            val instructions = method.implementation!!.instructions.toList()
            val matches = instructions.indices.filter { index ->
                val read = instructions[index]
                val copy = instructions.getOrNull(index + 1)
                read.opcode == Opcode.IGET_OBJECT &&
                    (read as? ReferenceInstruction)?.reference?.toString() == field &&
                    copy?.opcode == Opcode.NEW_INSTANCE &&
                    (copy as? ReferenceInstruction)?.reference?.toString() == "Ljava/util/ArrayList;"
            }
            if (matches.size != 1) {
                throw PatchException("Expected one advertising section list in $owner->$methodName.")
            }
            val index = matches.single()
            val register = (instructions[index] as OneRegisterInstruction).registerA
            // These consumers use Iterable.iterator, so a filtered copy does not mutate protobuf storage.
            method.addInstructions(index + 1, """
                invoke-static/range {v$register .. v$register}, Lapp/spicetify/extension/spotify/ads/BrandAds;->$helper(Ljava/util/List;)Ljava/util/List;
                move-result-object v$register
            """.trimIndent())
        }
        enableSetting("hideBrandAds")
    }
}
