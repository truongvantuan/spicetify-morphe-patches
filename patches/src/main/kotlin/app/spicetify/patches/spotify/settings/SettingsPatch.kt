package app.spicetify.patches.spotify.settings

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import java.util.Properties

private const val EXTENSION = "Lapp/spicetify/extension/spotify/settings/"

// Adds nothing to the manifest. A root mount install keeps the stock manifest, so the settings
// pages are dialogs over Spotify's activity (SpicetifySettingsScreen) instead of an activity.
internal val settingsPatch = bytecodePatch {
    extendWith("extensions/spotify.mpe")
    extendWith("extensions/settings.dex")

    execute {
        val snapshot = Properties().apply {
            NativeSettingsAbi::class.java.getResourceAsStream("/settings/9.2.10.3040.properties")!!.use(::load)
        }
        for (type in NativeSettingsAbi.TYPES) {
            val definition = classDefByOrNull(type)
                ?: throw PatchException("Spotify settings ABI changed: missing $type")
            if (NativeSettingsAbi.digest(definition) != snapshot.getProperty(type)) {
                throw PatchException("Spotify settings ABI changed: $type. Use the verified Spotify 9.2.10.3040 APK.")
            }
        }

        // The settings root is built by Lp/pb2;->a as one of several lists of rows, handed to
        // Lp/kg6;->Q0. Keep the settings root (v0 right after its cast) in v44, free on this path, and pass
        // it with the root rows array to the bridge, which returns the array with the Spicetify row added.
        val root = mutableClassDefBy("Lp/pb2;").methods.single { it.name == "a" }
        val rootInstructions = root.implementation!!.instructions
        val capture = rootInstructions.indices.singleOrNull { index ->
            val instruction = rootInstructions[index]
            instruction.opcode == Opcode.CHECK_CAST &&
                (instruction as ReferenceInstruction).reference.toString() == "Lp/w2s;" &&
                (instruction as OneRegisterInstruction).registerA == 0
        } ?: throw PatchException("Spotify settings ABI changed: the settings root cast is not in Lp/pb2;->a")
        val assemble = rootInstructions.indices.singleOrNull { index ->
            index > capture && rootInstructions[index].let { instruction ->
                instruction.opcode == Opcode.INVOKE_STATIC &&
                    (instruction as ReferenceInstruction).reference.toString() ==
                    "Lp/kg6;->Q0([Ljava/lang/Object;)Ljava/util/List;" &&
                    (instruction as FiveRegisterInstruction).registerCount == 1 &&
                    instruction.registerC == 0
            }
        } ?: throw PatchException("Spotify settings ABI changed: the root rows are not collected by Lp/kg6;->Q0")
        val rows = rootInstructions.subList(capture, assemble).lastOrNull {
            it.opcode == Opcode.NEW_ARRAY && (it as ReferenceInstruction).reference.toString() == "[Lp/kjc1;"
        } ?: throw PatchException("Spotify settings ABI changed: the root rows are not a kjc1 array")
        check(rows is OneRegisterInstruction && rows.registerA == 0) { "The root rows are not in v0" }
        root.addInstructions(assemble, """
            move-object/from16 v45, v0
            invoke-static/range {v44 .. v45}, ${EXTENSION}nativebridge/SettingsBridge;->append(Lp/w2s;[Lp/kjc1;)[Lp/kjc1;
            move-result-object v0
        """.trimIndent())
        root.addInstructions(capture + 1, "move-object/from16 v44, v0")

        val analytics = mutableClassDefBy("Lp/z0q0;").methods.single {
            it.name == "<init>" && it.parameterTypes == listOf("I", "Lp/spn1;", "B")
        }
        val instructions = analytics.implementation!!.instructions
        val marker = instructions.indexOfFirst {
            (it as? ReferenceInstruction)?.reference.toString() == "mobile-settings-element-standard-navigation"
        }
        val switch = (marker + 1 until instructions.size).first { instructions[it].opcode == Opcode.PACKED_SWITCH }
        val sink = (switch + 1 until instructions.size).first {
            (instructions[it] as? ReferenceInstruction)?.reference.toString() == "Lp/ypn1;->b:Ljava/lang/String;"
        }
        // v13's group discriminator and metadata strings have been consumed. All native cases
        // use v0 for their label, including ad_partners, so leave v0 intact on mismatch.
        analytics.addInstructionsWithLabels(switch, """
            const/4 v13, -0x1
            if-ne v11, v13, :native_labels
            const-string v0, "spicetify_settings"
            goto/16 :label_sink
        """.trimIndent(), ExternalLabel("native_labels", analytics.getInstruction(switch)),
            ExternalLabel("label_sink", analytics.getInstruction(sink)))

        // SpotifyApplication is an empty subclass now; its onCreate is final in the base class Lp/k8h1;.
        mutableClassDefBy("Lp/k8h1;").methods.single { it.name == "onCreate" }
            .addInstructions(0,
                "invoke-static/range {p0 .. p0}, ${EXTENSION}PatchSettings;->initialize(Landroid/content/Context;)V")
    }
}

internal fun BytecodePatchContext.enableSetting(name: String) {
    mutableClassDefBy("${EXTENSION}InstalledPatches;").methods.single { it.name == name }
        .replaceInstruction(0, "const/4 v0, 0x1")
}

internal val themeSettingsPatch = bytecodePatch {
    dependsOn(settingsPatch)
    execute { enableSetting("themeColors") }
}
