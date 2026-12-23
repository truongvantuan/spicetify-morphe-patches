package app.spicetify.patches.spotify.extensions

import app.spicetify.patches.spotify.home.homePinsPatch
import app.spicetify.patches.spotify.settings.settingsPatch
import com.android.tools.smali.dexlib2.HiddenApiRestriction
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.MethodImplementation
import com.android.tools.smali.dexlib2.iface.MethodParameter
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.Annotation as DexAnnotation
import com.android.tools.smali.dexlib2.iface.Field as DexField
import com.android.tools.smali.dexlib2.immutable.ImmutableClassDef
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction10x
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction11n
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction11x
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction21c
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction22c
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction22x
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction35c
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction3rc
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableFieldReference
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableTypeReference
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.util.Properties

private const val PROVIDED = "Lcom/spotify/casita/v1/resolved/Provided;"
private const val ARRAY_LIST = "Ljava/util/ArrayList;"
private const val BUTTON = "Landroidx/appcompat/widget/AppCompatImageButton;"
private const val LIST = "Ljava/util/List;"
private const val OBJECT = "Ljava/lang/Object;"
private const val ROUTER = "Lcom/spotify/cosmos/cosmosimpl/NativeRouter;"
private const val ARTIST = "Lspotify/collection/esperanto/proto/CollectionArtist;"
private const val ARTIST_METADATA = "Lcom/spotify/cosmos/util/proto/ArtistMetadata;"

class ExtensionsPatchTest {
    /** Each class the extensions patch changes: H1, T1, T2, A, B, N1, M1 and P1 to P6. */
    private val changed = setOf("Lp/pqd1;", "Lp/mam1;", "Lp/xy6;", "Lp/ze50;", "Lp/orw;", "Lp/zyu;", "Lp/wfg0;",
        "Lp/onl;", PROVIDED, "Lp/va30;", "Lp/jma1;", "Lp/n2n;", "Lp/qav;")

    @Test
    fun `changes no class another patch pins with a digest`() {
        // Patches run in name order, and each compares its pinned classes before it changes anything. A
        // class this patch changes and another pins would make that one refuse whenever it ran second.
        val snapshots = File("src/main/resources").walk()
            .filter { it.extension == "properties" && it.parentFile.name != "extensions" }.toList()
        assertTrue(snapshots.any { it.parentFile.name == "localfiles" }, "no snapshots found in $snapshots")
        val pinned = snapshots.flatMap { file -> Properties().apply { file.inputStream().use(::load) }.stringPropertyNames() }
        assertEquals(emptySet<String>(), changed intersect pinned.toSet())
    }

    @Test
    fun `reports each field number the schema lacks`() {
        val schemas = mapOf("A" to setOf(1, 3))
        assertEquals(listOf("A#Y expected 2, found schema fields [1, 3]"),
            fieldNumberMismatches(mapOf("A#X" to 1, "A#Y" to 2)) { schemas[it] })
    }

    @Test
    fun `reports a field whose class schema is missing`() {
        assertEquals(listOf("A#X missing"), fieldNumberMismatches(mapOf("A#X" to 1)) { null })
    }

    @Test
    fun `reads field numbers and skips schema extras`() {
        // flags 0, 2 fields, no oneof, no hasbits, min 1, max 2, 2 entries, no maps, no repeated,
        // no initialized checks; field 1 message with has-bit 0; field 2 oneof message index 0.
        val schema = ints(0, 2, 0, 0, 1, 2, 2, 0, 0, 0, 1, 0x1009, 0, 2, 0x003C, 0)
        assertEquals(setOf(1, 2), decodeProtobufSchemaFieldNumbers(schema))
        assertNull(decodeProtobufSchemaFieldNumbers(schema.dropLast(1)))
    }

    private fun ints(vararg values: Int): String = values.joinToString("") { value ->
        when {
            value < 0xD800 -> value.toChar().toString()
            value < 1 shl 26 -> listOf(0xE000 or (value and 0x1FFF), value ushr 13)
                .joinToString("") { it.toChar().toString() }
            else -> listOf(0xE000 or (value and 0x1FFF), 0xE000 or ((value ushr 13) and 0x1FFF), value ushr 26)
                .joinToString("") { it.toChar().toString() }
        }
    }

    @Test
    fun `the extensions and Home pins both get the player bridge from one shared patch`() {
        assertTrue(playerBridgePatch in extensionsPatch.dependencies)
        assertTrue(playerBridgePatch in homePinsPatch.dependencies)
        // H1 calls into the extension, which the settings patch merges.
        assertTrue(settingsPatch in playerBridgePatch.dependencies)
        assertNull(playerBridgePatch.name, "internal, so Manager never lists it")
    }

    @Test
    fun `the protocol check covers the names and covers the Home pins picker reads`() {
        val info = "Lspotify/your_library/proto/YourLibraryDecoratedEntityOuterClass\$YourLibraryEntityInfo;#"
        assertEquals(mapOf("NAME" to 2, "URI" to 3, "IMAGE_URI" to 6),
            esperantoFieldNumbers.filterKeys { it.startsWith(info) }
                .mapKeys { it.key.removePrefix(info).removeSuffix("_FIELD_NUMBER") })
    }

    @Test
    fun `the protocol check covers every field of the Your Library request`() {
        val header = "Lspotify/your_library/esperanto/proto/YourLibraryRequestHeader;#"
        assertEquals(mapOf("LENGTH" to 12, "FILTERS" to 14, "ALL_PLAYLISTS" to 17, "NUM_LINK_TYPES_IN_PLAYLISTS" to 25,
            "IGNORE_PINNING" to 26),
            esperantoFieldNumbers.filterKeys { it.startsWith(header) }
                .mapKeys { it.key.removePrefix(header).removeSuffix("_FIELD_NUMBER") })
    }

    @Test
    fun `hooks the return that follows initializeScheduling`() {
        assertEquals(2, bridgeHookIndex(listOf(schedule, schedule, returnVoid)))
    }

    @Test
    fun `refuses a constructor whose ending changed`() {
        assertNull(bridgeHookIndex(listOf(returnVoid)))
        assertNull(bridgeHookIndex(listOf(schedule, returnVoid, schedule, returnVoid)))
        assertNull(bridgeHookIndex(listOf(invoke(Opcode.INVOKE_DIRECT), returnVoid)))
        assertNull(bridgeHookIndex(listOf(invoke(Opcode.INVOKE_VIRTUAL, "shutdown"), returnVoid)))
        assertNull(bridgeHookIndex(listOf(invoke(Opcode.INVOKE_VIRTUAL, owner = "Lp/other;"), returnVoid)))
        // Without its scheduler argument the call has no receiver to tell apart from it.
        assertNull(bridgeHookIndex(listOf(invoke(Opcode.INVOKE_VIRTUAL, count = 1), returnVoid)))
    }

    @Test
    fun `hooks the shutdown that stops the router it loaded`() {
        assertEquals(1, shutdownHookIndex(listOf(loadRouter(0), stop(0), returnVoid)))
        assertEquals(1, shutdownHookIndex(listOf(loadRouter(3), stop(3))))
    }

    @Test
    fun `refuses a shutdown of any other shape`() {
        assertNull(shutdownHookIndex(emptyList()))
        assertNull(shutdownHookIndex(listOf(loadRouter(0))))
        assertNull(shutdownHookIndex(listOf(stop(0), loadRouter(0))))
        assertNull(shutdownHookIndex(listOf(returnVoid, loadRouter(0), stop(0))))
        // Another register, another field type, another load, another call, another receiver class.
        assertNull(shutdownHookIndex(listOf(loadRouter(0), stop(1))))
        assertNull(shutdownHookIndex(listOf(field(Opcode.IGET, 0, 5, "Lp/pqd1;", "b", ROUTER), stop(0))))
        assertNull(shutdownHookIndex(listOf(loadRouter(0), stop(0, "destroy"))))
        assertNull(shutdownHookIndex(listOf(loadRouter(0), stop(0, owner = "Lp/other;"))))
        assertNull(shutdownHookIndex(listOf(loadRouter(0), stop(0, opcode = Opcode.INVOKE_DIRECT))))
        assertNull(shutdownHookIndex(listOf(loadRouter(0), stop(0, count = 2))))
    }

    @Test
    fun `finds the cosmos service by the constructor that starts the router`() {
        assertTrue(isCosmosService(classOf(method("<init>", schedule, returnVoid))))
        assertTrue(isCosmosService(classOf(method("a", returnVoid), method("<init>", schedule, returnVoid))))
    }

    @Test
    fun `finds no other class as the cosmos service`() {
        assertFalse(isCosmosService(classOf()))
        assertFalse(isCosmosService(classOf(method("<init>", returnVoid))))
        assertFalse(isCosmosService(classOf(method("run", schedule, returnVoid)))) // not a constructor
        assertFalse(isCosmosService(classOf(method("<init>", invoke(Opcode.INVOKE_VIRTUAL, "shutdown"), returnVoid))))
        assertFalse(isCosmosService(classOf(method("<init>", invoke(Opcode.INVOKE_VIRTUAL, owner = "Lp/other;"), returnVoid))))
        assertFalse(isCosmosService(classOf(method("<init>", invoke(Opcode.INVOKE_DIRECT), returnVoid))))
        // An abstract method has no body to read.
        val bodyless: MethodImplementation? = null
        assertFalse(isCosmosService(classOf(ImmutableMethod("Lp/pqd1;", "<init>", emptyList<MethodParameter>(), "V", 0x401,
            emptySet<DexAnnotation>(), emptySet<HiddenApiRestriction>(), bodyless))))
    }

    @Test
    fun `accepts the menu model that T2 inserts before and finds the artist it reads`() {
        assertEquals(35, artistRegister(listOf(type(Opcode.NEW_INSTANCE, 1, "Lp/z7o;"), readArtist(35)), 0))
        assertEquals(35, artistRegister(listOf(returnVoid, type(Opcode.NEW_INSTANCE, 1, "Lp/z7o;"), readArtist(35)), 1))
        assertTrue(isMenuModel(type(Opcode.NEW_INSTANCE, 1, "Lp/z7o;")))
    }

    @Test
    fun `refuses any other instruction at T2`() {
        val model = type(Opcode.NEW_INSTANCE, 1, "Lp/z7o;")
        assertNull(artistRegister(listOf(model, readArtist(35)), 1))
        assertNull(artistRegister(listOf(model), 0))
        assertNull(artistRegister(listOf(type(Opcode.NEW_INSTANCE, 2, "Lp/z7o;"), readArtist(35)), 0))
        assertNull(artistRegister(listOf(type(Opcode.NEW_INSTANCE, 1, "Lp/other;"), readArtist(35)), 0))
        assertNull(artistRegister(listOf(type(Opcode.CONST_CLASS, 1, "Lp/z7o;"), readArtist(35)), 0))
        assertNull(artistRegister(listOf(model, returnVoid), 0))
        assertNull(artistRegister(listOf(model, readArtist(35, owner = "Lp/other;")), 0))
        assertNull(artistRegister(listOf(model, readArtist(35, result = "Ljava/lang/String;")), 0))
        assertNull(artistRegister(listOf(model, readArtist(35, opcode = Opcode.INVOKE_STATIC_RANGE)), 0))
        assertNull(artistRegister(listOf(model, readArtist(35, count = 2)), 0))
        assertFalse(isMenuModel(null))
        assertFalse(isMenuModel(type(Opcode.NEW_INSTANCE, 2, "Lp/z7o;")))
        assertFalse(isMenuModel(type(Opcode.NEW_INSTANCE, 1, "Lp/other;")))
        assertFalse(isMenuModel(type(Opcode.CONST_CLASS, 1, "Lp/z7o;")))
        assertFalse(isMenuModel(returnVoid))
    }

    @Test
    fun `accepts the end of the track menu that T1 goes in before`() {
        assertTrue(isTrackMenuEnd(trackMenuEnd(), 12))
        // The same code later in a method.
        assertTrue(isTrackMenuEnd(listOf(returnVoid, returnVoid) + trackMenuEnd(), 14))
    }

    @Test
    fun `refuses any other end of the track menu`() {
        val end = trackMenuEnd()
        assertFalse(isTrackMenuEnd(end, 11))
        assertFalse(isTrackMenuEnd(end, 13))
        assertFalse(isTrackMenuEnd(end, 0))
        assertFalse(isTrackMenuEnd(end.take(13), 12))
        // The model, the mask and the constructor call each have to match.
        assertFalse(isTrackMenuEnd(listOf(type(Opcode.NEW_INSTANCE, 2, "Lp/z7o;")) + end.drop(1), 12))
        assertFalse(isTrackMenuEnd(listOf(type(Opcode.NEW_INSTANCE, 1, "Lp/other;")) + end.drop(1), 12))
        assertFalse(isTrackMenuEnd(listOf(type(Opcode.CONST_CLASS, 1, "Lp/z7o;")) + end.drop(1), 12))
        assertFalse(isTrackMenuEnd(trackMenuEnd(mask = ImmutableInstruction11n(Opcode.CONST_4, 2, 4)), 12))
        assertFalse(isTrackMenuEnd(trackMenuEnd(mask = ImmutableInstruction11n(Opcode.CONST_4, 3, 3)), 12))
        assertFalse(isTrackMenuEnd(trackMenuEnd(mask = ImmutableInstruction11x(Opcode.MOVE_RESULT, 3)), 12))
        assertFalse(isTrackMenuEnd(trackMenuEnd(build = buildModel(2, 2, 0, 3)), 12))
        assertFalse(isTrackMenuEnd(trackMenuEnd(build = buildModel(1, 0, 2, 3)), 12))
        assertFalse(isTrackMenuEnd(trackMenuEnd(build = buildModel(1, 2, 1, 3)), 12))
        assertFalse(isTrackMenuEnd(trackMenuEnd(build = buildModel(1, 2, 3, 0)), 12))
        assertFalse(isTrackMenuEnd(trackMenuEnd(build = buildModel(1, 2, 0, 3, name = "<clinit>")), 12))
        assertFalse(isTrackMenuEnd(trackMenuEnd(build = buildModel(1, 2, 0, 3, owner = "Lp/other;")), 12))
        assertFalse(isTrackMenuEnd(trackMenuEnd(build = buildModel(1, 2, 0, 3, opcode = Opcode.INVOKE_STATIC)), 12))
        assertFalse(isTrackMenuEnd(trackMenuEnd(build = buildModel(1, 2, 0, 3, count = 3)), 12))
    }

    @Test
    fun `finds the register of a parameter past this`() {
        // umj1.e: 78 registers, 30 one-word parameters, so this is v47 and the track, the third, v50.
        assertEquals(50, parameterRegister(78, List(30) { "Ljava/lang/Object;" }, 2))
        assertEquals(48, parameterRegister(78, List(30) { "Ljava/lang/Object;" }, 0))
        assertEquals(77, parameterRegister(78, List(30) { "Ljava/lang/Object;" }, 29))
        // A long takes two registers, so the parameters after it sit one register further on.
        assertEquals(9, parameterRegister(10, listOf("J", "I", "Ljava/lang/String;"), 2))
        assertEquals(8, parameterRegister(10, listOf("J", "I", "Ljava/lang/String;"), 1))
        assertEquals(6, parameterRegister(10, listOf("J", "I", "Ljava/lang/String;"), 0))
    }

    /** `iget-object v[register], v5, Lp/pqd1;->b:NativeRouter`, the first thing shutdown does. */
    private fun loadRouter(register: Int) = field(Opcode.IGET_OBJECT, register, 5, "Lp/pqd1;", "b", ROUTER)

    /** `invoke-virtual {v[receiver]}, NativeRouter;->[name]()V`, the first thing shutdown does to the router. */
    private fun stop(receiver: Int, name: String = "deinitializeScheduling", owner: String = ROUTER,
        opcode: Opcode = Opcode.INVOKE_VIRTUAL, count: Int = 1) =
        ImmutableInstruction35c(opcode, count, receiver, 0, 0, 0, 0, ImmutableMethodReference(owner, name, emptyList(), "V"))

    /** `invoke-virtual/range {v[start]}, CollectionArtist;->q()ArtistMetadata`, which T2's artist is read by. */
    private fun readArtist(start: Int, owner: String = ARTIST, result: String = ARTIST_METADATA,
        opcode: Opcode = Opcode.INVOKE_VIRTUAL_RANGE, count: Int = 1) =
        ImmutableInstruction3rc(opcode, start, count, ImmutableMethodReference(owner, "q", emptyList(), result))

    /** The tail of mam1.g up to T1's place: the model, its padding, the header, its result, the mask, the build. */
    private fun trackMenuEnd(
        model: Instruction = type(Opcode.NEW_INSTANCE, 1, "Lp/z7o;"),
        mask: Instruction = ImmutableInstruction11n(Opcode.CONST_4, 3, 4),
        build: Instruction = buildModel(1, 2, 0, 3),
    ): List<Instruction> = listOf(model) + List(9) { ImmutableInstruction10x(Opcode.NOP) } + listOf(
        ImmutableInstruction35c(Opcode.INVOKE_VIRTUAL, 5, 0, 2, 4, 5, 6,
            ImmutableMethodReference("Lp/mam1;", "h", listOf("Lp/a;", "Lp/b;", "Lp/c;", "Z"), "Lp/t4o;")),
        ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 2), mask, build)

    /** `invoke-direct {v[model], v[header], v[list], v[flags]}, Lp/z7o;-><init>(Lp/t4o;List;I)V`. */
    private fun buildModel(model: Int, header: Int, list: Int, flags: Int, name: String = "<init>",
        owner: String = "Lp/z7o;", opcode: Opcode = Opcode.INVOKE_DIRECT, count: Int = 4) =
        ImmutableInstruction35c(opcode, count, model, header, list, flags, 0,
            ImmutableMethodReference(owner, name, listOf("Lp/t4o;", LIST, "I"), "V"))

    private fun method(name: String, vararg code: Instruction): ImmutableMethod {
        val body: List<Instruction> = code.toList()
        val implementation: MethodImplementation = ImmutableMethodImplementation(4, body, emptyList(), emptyList())
        return ImmutableMethod("Lp/pqd1;", name, emptyList<MethodParameter>(), "V", 0x10001, emptySet<DexAnnotation>(),
            emptySet<HiddenApiRestriction>(), implementation)
    }

    private fun classOf(vararg methods: ImmutableMethod) = ImmutableClassDef("Lp/pqd1;", 1, OBJECT, emptyList<String>(),
        null, emptySet<DexAnnotation>(), emptyList<DexField>(), methods.toList())

    @Test
    fun `accepts the copy of Home's chips that A goes in before`() {
        assertTrue(isChipsCopy(listOf(chips(5), copy(7)), 1))
    }

    @Test
    fun `refuses any other place for A`() {
        val site = listOf(chips(5), copy(7))
        assertFalse(isChipsCopy(site, 0))
        assertFalse(isChipsCopy(site, 2))
        assertFalse(isChipsCopy(listOf(chips(0), copy(7)), 1))
        assertFalse(isChipsCopy(listOf(chips(4), copy(5)), 1)) // where the chips were before 9.2.10
        assertFalse(isChipsCopy(listOf(ImmutableInstruction11x(Opcode.MOVE_RESULT, 5), copy(7)), 1))
        assertFalse(isChipsCopy(listOf(chips(5), copy(5)), 1))
        assertFalse(isChipsCopy(listOf(chips(5), type(Opcode.NEW_INSTANCE, 7, "Ljava/util/LinkedList;")), 1))
        assertFalse(isChipsCopy(listOf(chips(5), type(Opcode.CONST_CLASS, 7, ARRAY_LIST)), 1))
    }

    @Test
    fun `accepts the send of a chip tap that B goes in before, and the return B skips to`() {
        assertTrue(isChipTapSend(listOf(lp20Event(), sendTap(3, 0)), 1))
        assertTrue(isChipTapReturn(listOf(ImmutableInstruction11n(Opcode.CONST_4, 9, 0), returnObject(9)), 0))
    }

    @Test
    fun `refuses any other place for B`() {
        val site = listOf(lp20Event(), sendTap(3, 0))
        assertFalse(isChipTapSend(site, 0))
        assertFalse(isChipTapSend(site, 2))
        assertFalse(isChipTapSend(listOf(lp20Event(eventRegister = 1), sendTap(3, 0)), 1))
        assertFalse(isChipTapSend(listOf(lp20Event(idRegister = 2), sendTap(3, 0)), 1))
        assertFalse(isChipTapSend(listOf(lp20Event(type = "Lp/other;"), sendTap(3, 0)), 1))
        assertFalse(isChipTapSend(listOf(lp20Event(), sendTap(0, 3)), 1))
        assertFalse(isChipTapSend(listOf(lp20Event(), sendTap(1, 0)), 1))
        assertFalse(isChipTapSend(listOf(lp20Event(), sendTap(3, 1)), 1))
        assertFalse(isChipTapSend(listOf(lp20Event(), sendTap(3, 0, "b")), 1))
        assertFalse(isChipTapSend(listOf(lp20Event(), sendTap(3, 0, opcode = Opcode.INVOKE_INTERFACE)), 1))
        assertFalse(isChipTapSend(listOf(lp20Event(), sendTap(3, 0, owner = "Lp/other;")), 1))
        assertFalse(isChipTapReturn(listOf(ImmutableInstruction11n(Opcode.CONST_4, 8, 0), returnObject(9)), 0))
        assertFalse(isChipTapReturn(listOf(ImmutableInstruction11n(Opcode.CONST_4, 9, 1), returnObject(9)), 0))
        assertFalse(isChipTapReturn(listOf(ImmutableInstruction11n(Opcode.CONST_4, 9, 0), returnObject(8)), 0))
        assertFalse(isChipTapReturn(listOf(ImmutableInstruction11n(Opcode.CONST_4, 9, 0)), 0))
    }

    @Test
    fun `accepts the end of the shuffle button's constructor that N1 goes in before`() {
        assertTrue(isShuffleButtonEnd(listOf(storeButton(2, 4), returnVoid), 1))
    }

    @Test
    fun `refuses any other end of the shuffle button's constructor`() {
        val end = listOf(storeButton(2, 4), returnVoid)
        assertFalse(isShuffleButtonEnd(end, 0))
        assertFalse(isShuffleButtonEnd(end, 2))
        assertFalse(isShuffleButtonEnd(listOf(storeButton(3, 4), returnVoid), 1))
        assertFalse(isShuffleButtonEnd(listOf(storeButton(2, 5), returnVoid), 1))
        assertFalse(isShuffleButtonEnd(listOf(field(Opcode.IPUT_OBJECT, 2, 4, "Lp/zyu;", "i", OBJECT), returnVoid), 1))
        assertFalse(isShuffleButtonEnd(listOf(field(Opcode.IPUT_OBJECT, 2, 4, "Lp/zyu;", "t", BUTTON), returnVoid), 1)) // typed as before 9.2.4
        assertFalse(isShuffleButtonEnd(listOf(field(Opcode.IGET_OBJECT, 2, 4, "Lp/zyu;", "t", OBJECT), returnVoid), 1))
        assertFalse(isShuffleButtonEnd(listOf(field(Opcode.IPUT_OBJECT, 2, 4, "Lp/other;", "t", OBJECT), returnVoid), 1))
        assertFalse(isShuffleButtonEnd(listOf(storeButton(2, 4), returnObject(2)), 1))
    }

    @Test
    fun `accepts the store of the list menu's item providers that M1 goes in before`() {
        assertTrue(isItemProvidersStore(storeProviders(4, 0)))
    }

    @Test
    fun `refuses any other instruction where M1 goes`() {
        assertFalse(isItemProvidersStore(null))
        assertFalse(isItemProvidersStore(storeProviders(3, 0)))
        assertFalse(isItemProvidersStore(storeProviders(4, 1)))
        assertFalse(isItemProvidersStore(field(Opcode.IPUT_OBJECT, 4, 0, "Lp/wfg0;", "c", LIST)))
        assertFalse(isItemProvidersStore(field(Opcode.IGET_OBJECT, 4, 0, "Lp/wfg0;", "d", LIST)))
        assertFalse(isItemProvidersStore(returnVoid))
    }

    /** `iput-object v[value], v[instance], Lp/wfg0;->d`, the list menu's constructor storing its item providers. */
    private fun storeProviders(value: Int, instance: Int) = field(Opcode.IPUT_OBJECT, value, instance, "Lp/wfg0;", "d", LIST)

    /** `iput-object v[value], v[instance], Lp/zyu;->t`, the shuffle button's constructor storing its button. */
    private fun storeButton(value: Int, instance: Int) = field(Opcode.IPUT_OBJECT, value, instance, "Lp/zyu;", "t", OBJECT)

    private fun field(opcode: Opcode, value: Int, instance: Int, owner: String, name: String, type: String) =
        ImmutableInstruction22c(opcode, value, instance, ImmutableFieldReference(owner, name, type))

    /** `move-result-object v[register]`, which takes `Lp/va30;->a`'s chips in Home's feed mapping. */
    private fun chips(register: Int) = ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, register)

    /** `new-instance v[register], ArrayList`, the copy of the chips that follows. */
    private fun copy(register: Int) = type(Opcode.NEW_INSTANCE, register, ARRAY_LIST)

    private fun returnObject(register: Int) = ImmutableInstruction11x(Opcode.RETURN_OBJECT, register)

    /** `new-instance v0, Lp/lp20; invoke-direct {v0, v1, v2, v3}, Lp/lp20;-><init>(String,f3c0,I)V`. */
    private fun lp20Event(eventRegister: Int = 0, idRegister: Int = 1, type: String = "Lp/lp20;"): Instruction =
        ImmutableInstruction35c(Opcode.INVOKE_DIRECT, 4, eventRegister, idRegister, 2, 3, 0,
            ImmutableMethodReference(type, "<init>", listOf("Ljava/lang/String;", "Lp/f3c0;", "I"), "V"))

    /** `invoke-virtual {v[loop], v[event]}, Lp/zt60;->[name]`, which sends a chip tap's event to Home's loop. */
    private fun sendTap(loop: Int, event: Int, name: String = "invoke", opcode: Opcode = Opcode.INVOKE_VIRTUAL,
        owner: String = "Lp/zt60;") =
        ImmutableInstruction35c(opcode, 2, loop, event, 0, 0, 0,
            ImmutableMethodReference(owner, name, listOf("Ljava/lang/Object;"), "Ljava/lang/Object;"))

    @Test
    fun `accepts the instruction a Hide podcasts hook expects at its index`() {
        val section = "Lcom/spotify/casita/v1/resolved/Section;"
        val mapSection = ImmutableInstruction35c(Opcode.INVOKE_VIRTUAL, 2, 3, 4, 0, 0, 0,
            ImmutableMethodReference("Lp/onl;", "d", listOf(section), "Lp/tj80;"))
        assertTrue(isHookSite(mapSection, Opcode.INVOKE_VIRTUAL, "Lp/onl;->d($section)Lp/tj80;"))
        assertTrue(isHookSite(type(Opcode.NEW_INSTANCE, 0, ARRAY_LIST), Opcode.NEW_INSTANCE, ARRAY_LIST))
        assertTrue(isHookSite(ImmutableInstruction22x(Opcode.MOVE_OBJECT_FROM16, 0, 44), Opcode.MOVE_OBJECT_FROM16))
        assertTrue(isHookSite(field(Opcode.IPUT_OBJECT, 1, 0, "Lp/n2n;", "a", ARRAY_LIST),
            Opcode.IPUT_OBJECT, "Lp/n2n;->a:$ARRAY_LIST"))
    }

    @Test
    fun `refuses any other instruction at a Hide podcasts hook`() {
        assertFalse(isHookSite(null, Opcode.MOVE_OBJECT_FROM16))
        assertFalse(isHookSite(returnVoid, Opcode.MOVE_OBJECT_FROM16))
        assertFalse(isHookSite(type(Opcode.NEW_INSTANCE, 0, "Ljava/util/LinkedList;"), Opcode.NEW_INSTANCE, ARRAY_LIST))
        assertFalse(isHookSite(type(Opcode.CONST_CLASS, 0, ARRAY_LIST), Opcode.NEW_INSTANCE, ARRAY_LIST))
        assertFalse(isHookSite(type(Opcode.NEW_INSTANCE, 0, ARRAY_LIST), Opcode.NEW_INSTANCE))
        assertFalse(isHookSite(field(Opcode.IPUT_OBJECT, 1, 0, "Lp/n2n;", "b", ARRAY_LIST),
            Opcode.IPUT_OBJECT, "Lp/n2n;->a:$ARRAY_LIST"))
    }

    private fun type(opcode: Opcode, register: Int, type: String) =
        ImmutableInstruction21c(opcode, register, ImmutableTypeReference(type))

    private val returnVoid = ImmutableInstruction10x(Opcode.RETURN_VOID)
    private val schedule = invoke(Opcode.INVOKE_VIRTUAL)

    private fun invoke(
        opcode: Opcode,
        name: String = "initializeScheduling",
        owner: String = ROUTER,
        count: Int = 2,
    ) = ImmutableInstruction35c(opcode, count, 3, 0, 0, 0, 0,
        ImmutableMethodReference(owner, name, listOf("Lcom/spotify/cosmos/cosmosimpl/Scheduler;"), "V"))
}
