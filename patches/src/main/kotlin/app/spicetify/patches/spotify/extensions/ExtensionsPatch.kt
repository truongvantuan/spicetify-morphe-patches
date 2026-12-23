package app.spicetify.patches.spotify.extensions

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.BytecodePatchContext
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.spicetify.patches.spotify.settings.NativeSettingsAbi
import app.spicetify.patches.spotify.settings.enableSetting
import app.spicetify.patches.spotify.settings.settingsPatch
import app.spicetify.patches.spotify.spotifyCompatibility
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import java.util.Properties

// The router service lost its kept name in 9.2.10.3040; the snapshot pins it as this, and H1 finds it by what it calls.
private const val COSMOS_SERVICE = "Lp/pqd1;"
private const val NATIVE_ROUTER = "Lcom/spotify/cosmos/cosmosimpl/NativeRouter;"
private const val PLAYER_BRIDGE = "Lapp/spicetify/extension/spotify/extensions/PlayerBridge;"
private const val MENU_BRIDGE = "Lapp/spicetify/extension/spotify/extensions/nativebridge/MenuBridge;"
private const val TRACK_MENU = "Lp/mam1;"
private const val ARTIST_MENU = "Lp/xy6;"
private const val MENU_MODEL = "Lp/z7o;"
private const val COLLECTION_TRACK = "Lspotify/collection/esperanto/proto/CollectionTrack;"
private const val COLLECTION_ARTIST = "Lspotify/collection/esperanto/proto/CollectionArtist;"
private const val ARTIST_METADATA = "Lcom/spotify/cosmos/util/proto/ArtistMetadata;"
private const val HOME_FEEDS = "Lp/ze50;"
private const val CHIP_EVENTS = "Lp/orw;"
private const val HOME_CHIP_BRIDGE = "Lapp/spicetify/extension/spotify/extensions/nativebridge/HomeChipBridge;"
private const val SHUFFLE_BUTTON = "Lp/zyu;"
private const val LIST_MENU = "Lp/wfg0;"
private const val PLAYLIST_MENU_PROVIDER =
    "Lapp/spicetify/extension/spotify/extensions/nativebridge/PlaylistMenuProvider;"
private const val HIDE_PODCASTS = "Lapp/spicetify/extension/spotify/extensions/HidePodcasts;"
private const val SECTION = "Lcom/spotify/casita/v1/resolved/Section;"
private const val PROVIDED = "Lcom/spotify/casita/v1/resolved/Provided;"
private const val LIBRARY_HEADER = "spotify/your_library/esperanto/proto/YourLibraryResponseHeader"

// Every protobuf field number the extension's Esperanto.java and Catalog.java write or read that the
// trimmed generated protobuf schemas still declare, as class#NAME_FIELD_NUMBER, for the extensions and
// for the Home pins picker, which reads Your Library's names and covers. Spotify 9.2.10 no longer emits
// *_FIELD_NUMBER constants; each class's dynamicMethod carries a compact schema string instead, and the
// check reads the field numbers from that. A build that renumbers or drops a field fails here.
// Map entries are not covered: protobuf numbers their key and value 1 and 2. Nor are enum values, since
// obfuscated enums keep no constants: the playlist query's BoolPredicate (4, 3, 7 and 6), Your Library's
// Filter (PLAYLIST 2, ALBUM 0) and LinkType (TRACK 4), and the album type COMPILATION (3). Nor is
// UpdateContextRequest, which has no Java class. A few fields the extension still reads or writes are
// trimmed out of Spotify's client classes (play-as-next reasons, album copyrights, old playlist allows);
// the server protocol keeps their numbers, but there is no schema here to check them against.
internal val esperantoFieldNumbers = mapOf(
    "Lcom/spotify/player/esperanto/proto/EsContextPlayerState\$ContextPlayerState;" to mapOf(
        "TIMESTAMP" to 1, "CONTEXT_URI" to 2, "CONTEXT_RESTRICTIONS" to 4, "TRACK" to 7, "PLAYBACK_ID" to 8,
        "PLAYBACK_SPEED" to 10, "POSITION_AS_OF_TIMESTAMP" to 11, "DURATION" to 12, "IS_PLAYING" to 13,
        "IS_PAUSED" to 14, "RESTRICTIONS" to 18, "NEXT_TRACKS" to 21, "CONTEXT_METADATA" to 22, "SESSION_ID" to 24,
    ),
    "Lcom/spotify/player/esperanto/proto/EsRestrictions\$Restrictions;" to mapOf(
        "DISALLOW_SEEKING_REASONS" to 3, "DISALLOW_INSERTING_INTO_NEXT_TRACKS_REASONS" to 15,
        "DISALLOW_ADD_TO_QUEUE_REASONS" to 22, "DISALLOW_ADD_TO_QUEUE_TRACK_REASONS" to 31,
        "DISALLOW_VIEWING_QUEUE_REASONS" to 37,
    ),
    "Lcom/spotify/player/esperanto/proto/EsSeekTo\$SeekToRequest;" to mapOf("OPTIONS" to 1, "POSITION" to 3),
    "Lcom/spotify/player/esperanto/proto/EsPlayAsNextInQueueRequest\$PlayAsNextInQueueRequest;" to mapOf("TRACKS" to 1),
    "Lcom/spotify/player/esperanto/proto/EsResume\$ResumeRequest;" to mapOf("OPTIONS" to 1),
    "Lcom/spotify/player/esperanto/proto/EsCommandOptions\$CommandOptions;" to
        mapOf("ONLY_FOR_LOCAL_DEVICE" to 2, "ONLY_FOR_PLAYBACK_ID" to 4),
    "Lcom/spotify/player/esperanto/proto/EsOptional\$OptionalDouble;" to mapOf("VALUE" to 1),
    "Lcom/spotify/player/esperanto/proto/EsProvidedTrack\$ProvidedTrack;" to mapOf("CONTEXT_TRACK" to 1),
    "Lcom/spotify/player/esperanto/proto/EsContextTrack\$ContextTrack;" to mapOf("URI" to 1, "UID" to 2, "METADATA" to 3),
    "Lcom/spotify/player/esperanto/proto/EsGetStateRequest\$GetStateRequest;" to
        mapOf("PREV_TRACKS_CAP" to 1, "NEXT_TRACKS_CAP" to 2),
    "Lcom/spotify/player/esperanto/proto/EsOptional\$OptionalInt64;" to mapOf("VALUE" to 1),
    "Lcom/spotify/player/esperanto/proto/EsResponseWithReasons\$ResponseWithReasons;" to mapOf("ERROR" to 1),
    "Lcom/spotify/player/esperanto/proto/EsPlay\$PlayRequest;" to mapOf("PREPARE_PLAY_REQUEST" to 1),
    "Lcom/spotify/player/esperanto/proto/EsPreparePlay\$PreparePlayRequest;" to mapOf("CONTEXT" to 1, "OPTIONS" to 2),
    "Lcom/spotify/player/esperanto/proto/EsContext\$Context;" to mapOf("PAGES" to 1, "URI" to 3, "URL" to 4),
    "Lcom/spotify/player/esperanto/proto/EsContextPage\$ContextPage;" to mapOf("TRACKS" to 1),
    "Lcom/spotify/player/esperanto/proto/EsPreparePlayOptions\$PreparePlayOptions;" to
        mapOf("SKIP_TO" to 3, "PLAYER_OPTIONS_OVERRIDE" to 7),
    "Lcom/spotify/player/esperanto/proto/EsSkipToTrack\$SkipToTrack;" to mapOf("TRACK_URI" to 4, "TRACK_INDEX" to 5),
    "Lcom/spotify/player/esperanto/proto/EsContextPlayerOptions\$ContextPlayerOptionOverrides;" to
        mapOf("SHUFFLING_CONTEXT" to 1),
    "Lcom/spotify/player/esperanto/proto/EsOptional\$OptionalBoolean;" to mapOf("VALUE" to 1),
    "Lspotify/playlist/esperanto/proto/PlaylistGetRequest;" to mapOf("URI" to 1, "QUERY" to 2, "POLICY" to 3),
    "Lspotify/playlist/esperanto/proto/PlaylistQuery;" to
        mapOf("BOOL_PREDICATES" to 1, "RANGE" to 4, "SHOW_UNAVAILABLE" to 8),
    "Lspotify/playlist/esperanto/proto/PlaylistRange;" to mapOf("START" to 1, "LENGTH" to 2),
    "Lcom/spotify/playlist/policy/proto/PlaylistRequestDecorationPolicy;" to mapOf("PLAYLIST" to 1, "ITEM" to 4),
    "Lcom/spotify/playlist/policy/proto/PlaylistDecorationPolicy;" to
        mapOf("NAME" to 3, "OWNED_BY_SELF" to 19, "BASE_PERMISSION" to 41, "USER_CAPABILITIES" to 42,
            "UNRANGED_LENGTH" to 49),
    "Lcom/spotify/playlist/policy/proto/PlaylistItemDecorationPolicy;" to
        mapOf("URI" to 1, "ADD_TIME" to 10, "ADDED_BY" to 11),
    "Lcom/spotify/playlist/policy/proto/UserDecorationPolicy;" to mapOf("USERNAME" to 1, "LINK" to 2, "NAME" to 3),
    "Lspotify/playlist/esperanto/proto/PlaylistGetResponse;" to mapOf("STATUS" to 1, "DATA" to 2),
    "Lspotify/playlist/esperanto/proto/ResponseStatus;" to mapOf("STATUS_CODE" to 1),
    "Lcom/spotify/playlist/proto/PlaylistRequest\$Response;" to
        mapOf("ITEM" to 1, "PLAYLIST" to 2, "UNRANGED_LENGTH" to 4, "LOADING_CONTENTS" to 6,
            "USER_CAPABILITIES" to 24),
    "Lcom/spotify/playlist/proto/PlaylistRequest\$Item;" to mapOf("ADD_TIME" to 2, "ADDED_BY" to 3, "URI" to 18),
    "Lcom/spotify/playlist/proto/PlaylistRequest\$Playlist;" to mapOf("PLAYLIST_METADATA" to 1),
    "Lcom/spotify/playlist/proto/PlaylistMetadata;" to mapOf("NAME" to 2, "OWNED_BY_SELF" to 4),
    "Lcom/spotify/playlist/proto/Capabilities;" to mapOf("CAN_EDIT_ITEMS" to 5),
    "Lcom/spotify/playlist/proto/User;" to mapOf("LINK" to 1, "USERNAME" to 2, "DISPLAY_NAME" to 3),
    "Lcom/spotify/metadata/esperanto/proto/GetEntityRequest;" to mapOf("URI" to 1),
    "Lcom/spotify/metadata/esperanto/proto/GetEntityResponse;" to mapOf("ITEM" to 1),
    "Lcom/spotify/metadata/cosmos/proto/MetadataCosmos\$MultiRequest;" to mapOf("URIS" to 1),
    "Lcom/spotify/metadata/cosmos/proto/MetadataCosmos\$MultiResponse;" to mapOf("ITEMS" to 1),
    "Lcom/spotify/metadata/cosmos/proto/MetadataCosmos\$MetadataItem;" to mapOf("ARTIST" to 2, "ALBUM" to 3, "TRACK" to 4),
    "Lcom/spotify/metadata/proto/Metadata\$Artist;" to mapOf(
        "GID" to 1, "NAME" to 2, "ALBUM_GROUP" to 5, "SINGLE_GROUP" to 6, "COMPILATION_GROUP" to 7,
        "APPEARS_ON_GROUP" to 8,
    ),
    "Lcom/spotify/metadata/proto/Metadata\$AlbumGroup;" to mapOf("ALBUM" to 1),
    "Lcom/spotify/metadata/proto/Metadata\$Album;" to
        mapOf("GID" to 1, "NAME" to 2, "TYPE" to 4, "LABEL" to 5, "DATE" to 6, "DISC" to 11),
    "Lcom/spotify/metadata/proto/Metadata\$Copyright;" to mapOf("TEXT" to 2),
    "Lcom/spotify/metadata/proto/Metadata\$Date;" to mapOf("YEAR" to 1, "MONTH" to 2, "DAY" to 3),
    "Lcom/spotify/metadata/proto/Metadata\$Disc;" to mapOf("TRACK" to 3),
    "Lcom/spotify/metadata/proto/Metadata\$Track;" to
        mapOf("GID" to 1, "NAME" to 2, "ALBUM" to 3, "ARTIST" to 4, "DURATION" to 7, "EXTERNAL_ID" to 10),
    "Lcom/spotify/metadata/proto/Metadata\$ExternalId;" to mapOf("TYPE" to 1, "ID" to 2),
    "Lspotify/your_library/esperanto/proto/YourLibraryRequest;" to mapOf("HEADER" to 1),
    "Lspotify/your_library/esperanto/proto/YourLibraryRequestHeader;" to mapOf(
        "LENGTH" to 12, "FILTERS" to 14, "ALL_PLAYLISTS" to 17, "NUM_LINK_TYPES_IN_PLAYLISTS" to 25,
        "IGNORE_PINNING" to 26,
    ),
    "Lspotify/your_library/proto/YourLibraryConfig\$YourLibraryFilters;" to mapOf("FILTER" to 1),
    "Lspotify/your_library/esperanto/proto/YourLibraryResponse;" to
        mapOf("HEADER" to 1, "ENTITY" to 2, "PINNED_ENTITY" to 3, "STATUS_CODE" to 98, "ERROR" to 99),
    "Lspotify/your_library/esperanto/proto/YourLibraryResponseHeader;" to mapOf("IS_LOADING" to 12),
    "Lspotify/your_library/proto/YourLibraryDecoratedEntityOuterClass\$YourLibraryDecoratedEntity;" to
        mapOf("ENTITY_INFO" to 1, "ALBUM" to 2, "PLAYLIST" to 4),
    "Lspotify/your_library/proto/YourLibraryDecoratedEntityOuterClass\$YourLibraryEntityInfo;" to
        mapOf("NAME" to 2, "URI" to 3, "IMAGE_URI" to 6),
    "Lspotify/your_library/proto/YourLibraryDecoratedEntityOuterClass\$YourLibraryPlaylistExtraInfo;" to
        mapOf("NUMBER_OF_ITEMS_PER_LINK_TYPE" to 12),
    "Lspotify/your_library/proto/YourLibraryDecoratedEntityOuterClass\$NumberOfItemsForLinkType;" to
        mapOf("LINK_TYPE" to 1, "NUM_ITEMS" to 2),
).flatMap { (type, fields) -> fields.map { (name, number) -> "$type#${name}_FIELD_NUMBER" to number } }.toMap()

/**
 * H1 and the protocol check, shared by every patch that talks to Spotify's core through the player
 * bridge: the extensions, and Home pins, whose picker reads Your Library through it. It has no name,
 * so Manager never lists it. It leaves InstalledPatches.extensions() off, since only the extensions
 * patch turns that on, and without it the bridge starts no extension.
 */
internal val playerBridgePatch = bytecodePatch {
    dependsOn(settingsPatch) // H1 calls into the extension, which the settings patch merges

    execute {
        checkSnapshot { it == COSMOS_SERVICE }
        val mismatches = fieldNumberMismatches(esperantoFieldNumbers) { type ->
            schemaFieldNumbers(type, ::classDefByOrNull)
        }
        if (mismatches.isNotEmpty()) throw PatchException("Spotify extensions protocol changed: $mismatches")

        // H1: hand each new service's native router to the player bridge, which sends through it, and
        // tell the bridge before the service shuts that router down. The service has no kept name, so
        // it is the one class whose constructor starts the router's scheduling.
        val services = mutableListOf<ClassDef>()
        classDefForEach { if (isCosmosService(it)) services += it }
        val abiChanged = PatchException("Spotify extensions ABI changed: $COSMOS_SERVICE. Use the verified Spotify 9.2.10.3040 APK.")
        val service = mutableClassDefBy(services.singleOrNull()?.takeIf { it.type == COSMOS_SERVICE } ?: throw abiChanged)
        val constructor = service.methods.single { it.name == "<init>" }
        val shutdown = service.methods.single { it.name == "shutdown" && it.parameterTypes.isEmpty() }
        val started = bridgeHookIndex(constructor.implementation!!.instructions) ?: throw abiChanged
        val closing = shutdownHookIndex(shutdown.implementation!!.instructions) ?: throw abiChanged
        // The router is the receiver of the call each hook goes next to, so the hook passes that register.
        val router = constructor.getInstruction<FiveRegisterInstruction>(started - 1).registerC
        val stopped = shutdown.getInstruction<TwoRegisterInstruction>(0).registerA
        constructor.addInstructions(started, "invoke-static {v$router}, $PLAYER_BRIDGE->onCosmos(Ljava/lang/Object;)V")
        shutdown.addInstructions(closing, "invoke-static {v$stopped}, $PLAYER_BRIDGE->onShutdown(Ljava/lang/Object;)V")
    }
}

@Suppress("unused")
val extensionsPatch = bytecodePatch(
    name = "Spicetify extensions",
    description = "Adds Android versions of Spicetify extensions to the Spicetify Marketplace's Extensions tab, " +
        "in Spicetify settings, each off until you turn it on. Trash Bin skips the songs and artists you throw " +
        "away, Play a random song adds a Random pill on Home, Shuffle+ plays in a truly random order from a long " +
        "press on Now Playing's shuffle button or a playlist's menu, and Hide podcasts hides podcasts and " +
        "episodes, and audiobooks unless you turn that off. Also: WikiFy, What It Means, YT Video, Extended " +
        "copy, Image opener, Display full Album date, What's That Genre?, WhoAdded, Find Duplicates, Auto Skip, " +
        "Skip by duration, Skip after timestamp, AI Band Blocker, Basify, SkipStats, Session Stats, Star " +
        "Ratings, Writeify, Playlists with this song, Playlist intersection, Find duplicate tracks, All of " +
        "Artist, Play without Context, Context Switcher, LuckyLP, Autoplay, Weighted Playlists, Bookmark, " +
        "Loopy Loop, Skip song part, Play Next and Queue Time.",
    default = true,
) {
    compatibleWith(spotifyCompatibility)
    dependsOn(settingsPatch, playerBridgePatch)

    execute {
        // The player bridge patch checked, then hooked, the router service before this runs.
        checkSnapshot { it != COSMOS_SERVICE }

        // T1 and T2: the menu bridge gets each context menu's frozen item list, with its CollectionTrack
        // or CollectionArtist, right before the menu model is built from it. The track menu freezes its
        // list on two paths that meet before its model's header is built, so T1 goes after that, in v4's
        // place, since 1725 stores the model's default mask there. T2's v1 is dead until its new-instance.
        val trackMenu = mutableClassDefBy(TRACK_MENU).methods.single {
            it.name == "g" && it.parameterTypes.getOrNull(2) == COLLECTION_TRACK
        }
        val trackMenuInstructions = trackMenu.implementation!!.instructions.toList()
        val trackMenuEnd = trackMenuInstructions.indices.singleOrNull { isTrackMenuEnd(trackMenuInstructions, it) }
            ?: throw PatchException("Spotify extensions ABI changed: $TRACK_MENU. Use the verified Spotify 9.2.10.3040 APK.")
        val track = parameterRegister(trackMenu.implementation!!.registerCount, trackMenu.parameterTypes, 2)
        val artistMenu = mutableClassDefBy(ARTIST_MENU).methods.single {
            it.name == "invokeSuspend" && it.parameterTypes == listOf("Ljava/lang/Object;")
        }
        val artistMenuInstructions = artistMenu.implementation!!.instructions.toList()
        val artistMenuIndex = artistMenuInstructions.indices.singleOrNull { artistRegister(artistMenuInstructions, it) != null }
            ?: throw PatchException("Spotify extensions ABI changed: $ARTIST_MENU. Use the verified Spotify 9.2.10.3040 APK.")
        val artist = artistRegister(artistMenuInstructions, artistMenuIndex)!!

        // A and B: Home's filter row gets the Random pill once Lp/va30;->a has rewritten the server's chips,
        // which v5 holds until 84 copies them. Each chip tap is offered to the chip bridge before its
        // Lp/lp20; reaches Home's loop at 742. v1, the chip's id, is dead after 741, so it takes the answer,
        // and a handled tap skips to the case's return at 754.
        val homeFeeds = mutableClassDefBy(HOME_FEEDS).methods.single {
            it.name == "a" && it.parameterTypes == listOf("Lp/su60;", "Z", "Lp/zbo;")
        }
        val homeFeedInstructions = homeFeeds.implementation!!.instructions.toList()
        val chipsCopy = homeFeedInstructions.indices.singleOrNull { isChipsCopy(homeFeedInstructions, it) }
            ?: throw PatchException("Spotify extensions ABI changed: $HOME_FEEDS. Use the verified Spotify 9.2.10.3040 APK.")
        val chipEvents = mutableClassDefBy(CHIP_EVENTS).methods.single {
            it.name == "invoke" && it.parameterTypes == listOf("Ljava/lang/Object;", "Ljava/lang/Object;")
        }
        val chipInstructions = chipEvents.implementation!!.instructions.toList()
        val chipSend = chipInstructions.indices.singleOrNull { isChipTapSend(chipInstructions, it) }
            ?: throw PatchException("Spotify extensions ABI changed: $CHIP_EVENTS. Use the verified Spotify 9.2.10.3040 APK.")
        val chipSkip = (chipSend + 1 until chipInstructions.size).singleOrNull { isChipTapReturn(chipInstructions, it) }
            ?: throw PatchException("Spotify extensions ABI changed: $CHIP_EVENTS. Use the verified Spotify 9.2.10.3040 APK.")

        // N1: Now Playing's shuffle button gets its long-press at the end of its constructor, where v2
        // still holds the button that 62 stored.
        val shuffleButton = mutableClassDefBy(SHUFFLE_BUTTON).methods.single {
            it.name == "<init>" && it.parameterTypes == listOf("Landroid/content/Context;")
        }
        if (!isShuffleButtonEnd(shuffleButton.implementation!!.instructions, 63)) {
            throw PatchException("Spotify extensions ABI changed: $SHUFFLE_BUTTON. Use the verified Spotify 9.2.10.3040 APK.")
        }

        // M1: the list menu, which playlists and Liked Songs open, gets one more item provider. v4 holds
        // the providers until 4 stores them.
        val listMenu = mutableClassDefBy(LIST_MENU).methods.single {
            it.name == "<init>" &&
                it.parameterTypes == listOf("Lp/zm91;", "Lp/m0f;", "Ljava/util/List;", "Ljava/util/List;", "Lp/qy4;")
        }
        if (!isItemProvidersStore(listMenu.implementation!!.instructions.getOrNull(4))) {
            throw PatchException("Spotify extensions ABI changed: $LIST_MENU. Use the verified Spotify 9.2.10.3040 APK.")
        }

        // P1 to P6: Hide podcasts' filters. Each index must hold the instruction found there in this
        // build, so a wrong index refuses.
        val homeSection = hookSite("Lp/onl;", "x", listOf(SECTION), 0,
            Opcode.INVOKE_VIRTUAL, "Lp/onl;->m($SECTION)Lp/ur90;")
        // P2: Spotify 9.2.10 reads the Provided protobuf's list field directly in its Home mappers.
        val homeItems = mutableClassDefBy("Lp/onl;").methods.flatMap { method ->
            val instructions = method.implementation?.instructions?.toList() ?: return@flatMap emptyList()
            instructions.withIndex().filter { (_, instruction) ->
                isHookSite(instruction, Opcode.IGET_OBJECT, "$PROVIDED->a:Lp/ebc0;")
            }.map { (index, instruction) -> Triple(method, index, (instruction as OneRegisterInstruction).registerA) }
        }
        if (homeItems.size != 6) {
            throw PatchException("Spotify extensions ABI changed: $PROVIDED. Use the verified Spotify 9.2.10.3040 APK.")
        }
        // P3's list is copied into v0 first, so its second instruction must be the ArrayList the code builds next.
        val homeChips = hookSite("Lp/va30;", "a", listOf("Ljava/util/List;"), 0, Opcode.MOVE_OBJECT_FROM16)
        hookSite("Lp/va30;", "a", listOf("Ljava/util/List;"), 2, Opcode.NEW_INSTANCE, "Ljava/util/ArrayList;")
        val searchEntity = hookSite("Lp/jma1;", "a", listOf("Lcom/spotify/searchview/proto/Entity;"), 0,
            Opcode.MOVE_OBJECT_FROM16)
        val searchChips = hookSite("Lp/n2n;", "<init>", listOf("Ljava/util/ArrayList;"), 1,
            Opcode.IPUT_OBJECT, "Lp/n2n;->a:Ljava/util/ArrayList;")
        // P6 takes the Your Library chips as Spotify's mapper gets them from the chip builder, on their way
        // to Lp/pwh0;'s constructor. Not in that constructor: the server-files patch pins Lp/pwh0;, and
        // patches run in name order, so a changed Lp/pwh0; would refuse that patch whenever it ran second.
        val libraryChips = hookSite("Lp/qav;", "invoke", listOf("Ljava/lang/Object;", "Ljava/lang/Object;"), 49,
            Opcode.INVOKE_INTERFACE_RANGE, "Lp/hff0;->a(ZZL$LIBRARY_HEADER;Ljava/util/List;Ljava/util/List;)Ljava/util/List;")
        hookSite("Lp/qav;", "invoke", listOf("Ljava/lang/Object;", "Ljava/lang/Object;"), 50, Opcode.MOVE_RESULT_OBJECT)
        val chips = libraryChips.getInstruction<OneRegisterInstruction>(50).registerA

        trackMenu.addInstructions(trackMenuEnd, """
            move-object/from16 v3, v$track
            invoke-static {v0, v3}, $MENU_BRIDGE->track(Ljava/util/List;Ljava/lang/Object;)Ljava/util/List;
            move-result-object v0
        """.trimIndent())
        artistMenu.addInstructions(artistMenuIndex, """
            move-object/from16 v1, v$artist
            invoke-static {v0, v1}, $MENU_BRIDGE->artist(Ljava/util/List;Ljava/lang/Object;)Ljava/util/List;
            move-result-object v0
        """.trimIndent())
        homeFeeds.addInstructions(chipsCopy, """
            invoke-static {v5}, $HOME_CHIP_BRIDGE->chips(Ljava/util/List;)Ljava/util/List;
            move-result-object v5
        """.trimIndent())
        chipEvents.addInstructionsWithLabels(chipSend, """
            invoke-static {v1}, $HOME_CHIP_BRIDGE->onTap(Ljava/lang/String;)Z
            move-result v1
            if-nez v1, :handled
        """.trimIndent(), ExternalLabel("handled", chipEvents.getInstruction(chipSkip)))
        shuffleButton.addInstructions(63,
            "invoke-static {v2}, Lapp/spicetify/extension/spotify/extensions/NowPlayingShuffle;->onButton(Landroid/view/View;)V")
        listMenu.addInstructions(4, """
            invoke-static {v4}, $PLAYLIST_MENU_PROVIDER->providers(Ljava/util/List;)Ljava/util/List;
            move-result-object v4
        """.trimIndent())

        // P1 and P4 return null for a dropped section or result, which every caller already skips. v0 is
        // free at both: x writes it in its catch handler before any read, and a's index 0 writes it. The
        // code lands before x's try block, which starts at the original index 0.
        homeSection.addInstructionsWithLabels(0, """
            invoke-static {p1}, $HIDE_PODCASTS->hideHomeSection(Ljava/lang/Object;)Z
            move-result v0
            if-eqz v0, :keep
            const/4 v0, 0x0
            return-object v0
        """.trimIndent(), ExternalLabel("keep", homeSection.getInstruction(0)))
        // Filter each direct read of Provided's list field, after the field has been loaded.
        homeItems.groupBy { it.first }.forEach { (method, sites) ->
            sites.sortedByDescending { it.second }.forEach { (_, index, register) ->
                val call = if (register <= 15) "invoke-static {v$register}" else "invoke-static/range {v$register .. v$register}"
                method.addInstructions(index + 1, """
                    $call, $HIDE_PODCASTS->filterHomeItems(Ljava/util/List;)Ljava/util/List;
                    move-result-object v$register
                """.trimIndent())
            }
        }
        // p0 is v21 here, beyond the 4-bit registers of invoke-static {p0}.
        homeChips.addInstructions(0, """
            invoke-static/range {p0 .. p0}, $HIDE_PODCASTS->filterHomeChips(Ljava/util/List;)Ljava/util/List;
            move-result-object p0
        """.trimIndent())
        searchEntity.addInstructionsWithLabels(0, """
            invoke-static/range {p1 .. p1}, $HIDE_PODCASTS->hideSearchEntity(Ljava/lang/Object;)Z
            move-result v0
            if-eqz v0, :keep
            const/4 v0, 0x0
            return-object v0
        """.trimIndent(), ExternalLabel("keep", searchEntity.getInstruction(0)))
        // The constructors' lists are filtered right after Object.<init>, before they're stored.
        searchChips.addInstructions(1, """
            invoke-static {p1}, $HIDE_PODCASTS->filterSearchChips(Ljava/util/ArrayList;)Ljava/util/ArrayList;
            move-result-object p1
        """.trimIndent())
        libraryChips.addInstructions(51, """
            invoke-static/range {v$chips .. v$chips}, $HIDE_PODCASTS->filterLibraryChips(Ljava/util/List;)Ljava/util/List;
            move-result-object v$chips
        """.trimIndent())
        enableSetting("extensions")
    }
}

/** Refuses to patch unless each class of the extensions snapshot that [selected] picks has its recorded digest. */
private fun BytecodePatchContext.checkSnapshot(selected: (String) -> Boolean) {
    val snapshot = Properties().apply {
        NativeSettingsAbi::class.java.getResourceAsStream("/extensions/9.2.10.3040.properties")!!.use(::load)
    }
    for (type in snapshot.stringPropertyNames().filter(selected)) {
        val definition = classDefByOrNull(type)
            ?: throw PatchException("Spotify extensions ABI changed: missing $type")
        if (NativeSettingsAbi.digest(definition) != snapshot.getProperty(type)) {
            throw PatchException("Spotify extensions ABI changed: $type. Use the verified Spotify 9.2.10.3040 APK.")
        }
    }
}

/** [type]'s method [name]([parameters]), once the instruction at [index] is [opcode] with [reference]. Throws otherwise. */
private fun BytecodePatchContext.hookSite(
    type: String,
    name: String,
    parameters: List<String>,
    index: Int,
    opcode: Opcode,
    reference: String? = null,
): MutableMethod {
    val method = mutableClassDefBy(type).methods.single { it.name == name && it.parameterTypes == parameters }
    if (!isHookSite(method.implementation!!.instructions.getOrNull(index), opcode, reference)) {
        throw PatchException("Spotify extensions ABI changed: $type. Use the verified Spotify 9.2.10.3040 APK.")
    }
    return method
}

/** Whether [instruction] is [opcode] with [reference], written like `Lp/a;->b:I`, or with none when it's null. */
internal fun isHookSite(instruction: Instruction?, opcode: Opcode, reference: String? = null): Boolean =
    instruction?.opcode == opcode && (instruction as? ReferenceInstruction)?.reference?.toString() == reference

/**
 * Whether [index] holds A's place in `Lp/ze50;->a`: `new-instance v7, ArrayList`, which copies
 * the chips, right after `move-result-object v5` took them from `Lp/va30;->a`. A replaces them in v5 first.
 */
internal fun isChipsCopy(instructions: List<Instruction>, index: Int): Boolean {
    val chips = instructions.getOrNull(index - 1)
    val copy = instructions.getOrNull(index)
    return isHookSite(chips, Opcode.MOVE_RESULT_OBJECT) && (chips as OneRegisterInstruction).registerA == 5 &&
        isHookSite(copy, Opcode.NEW_INSTANCE, "Ljava/util/ArrayList;") && (copy as OneRegisterInstruction).registerA == 7
}

/**
 * Whether [index] holds B's place in `Lp/orw;->invoke`: `invoke-virtual {v3, v0}, Lp/zt60;->invoke`, which
 * sends a chip tap's `Lp/lp20;` to Home's loop, right after the event is built with the chip's id in v1.
 */
internal fun isChipTapSend(instructions: List<Instruction>, index: Int): Boolean {
    val event = instructions.getOrNull(index - 1)
    val send = instructions.getOrNull(index)
    return isHookSite(event, Opcode.INVOKE_DIRECT, "Lp/lp20;-><init>(Ljava/lang/String;Lp/f3c0;I)V") &&
        (event as FiveRegisterInstruction).let {
            it.registerCount == 4 && it.registerC == 0 && it.registerD == 1 && it.registerE == 2
        } &&
        isHookSite(send, Opcode.INVOKE_VIRTUAL, "Lp/zt60;->invoke(Ljava/lang/Object;)Ljava/lang/Object;") &&
        (send as FiveRegisterInstruction).let { it.registerCount == 2 && it.registerC == 3 && it.registerD == 0 }
}

/**
 * Whether [index] holds the return that a handled chip tap skips to in `Lp/orw;->invoke`:
 * `const/4 v9, 0`, then `return-object v9`.
 */
internal fun isChipTapReturn(instructions: List<Instruction>, index: Int): Boolean {
    val reset = instructions.getOrNull(index)
    val done = instructions.getOrNull(index + 1)
    return isHookSite(reset, Opcode.CONST_4) && (reset as OneRegisterInstruction).registerA == 9 &&
        (reset as NarrowLiteralInstruction).narrowLiteral == 0 &&
        isHookSite(done, Opcode.RETURN_OBJECT) && (done as OneRegisterInstruction).registerA == 9
}

/**
 * Whether [index] holds N1's place in the shuffle button's constructor: `return-void`, right after
 * `iput-object v2, v4, Lp/zyu;->t`, which stores the button that N1 passes on from v2. The field is an
 * Object now, since the class also builds another component.
 */
internal fun isShuffleButtonEnd(instructions: List<Instruction>, index: Int): Boolean {
    val store = instructions.getOrNull(index - 1)
    return isHookSite(store, Opcode.IPUT_OBJECT, "$SHUFFLE_BUTTON->t:Ljava/lang/Object;") &&
        (store as TwoRegisterInstruction).registerA == 2 && store.registerB == 4 &&
        isHookSite(instructions.getOrNull(index), Opcode.RETURN_VOID)
}

/**
 * Whether [instruction] is `iput-object v4, v0, Lp/wfg0;->d`, the list menu's constructor storing its item
 * providers, which M1 replaces in v4 first.
 */
internal fun isItemProvidersStore(instruction: Instruction?): Boolean =
    isHookSite(instruction, Opcode.IPUT_OBJECT, "$LIST_MENU->d:Ljava/util/List;") &&
        (instruction as TwoRegisterInstruction).registerA == 4 && instruction.registerB == 0

/** Whether [instruction] is `new-instance v1, Lp/z7o;`, the menu model that T2 inserts before. */
internal fun isMenuModel(instruction: Instruction?): Boolean =
    isHookSite(instruction, Opcode.NEW_INSTANCE, MENU_MODEL) && (instruction as OneRegisterInstruction).registerA == 1

/**
 * T2's CollectionArtist: [index] holds the menu model's `new-instance v1`, and the next instruction reads the
 * artist's metadata from a register that stays the artist, `invoke-virtual/range {v35}, CollectionArtist;->q()`.
 * That register, or null for any other shape.
 */
internal fun artistRegister(instructions: List<Instruction>, index: Int): Int? {
    val read = instructions.getOrNull(index + 1)
    val range = read as? RegisterRangeInstruction ?: return null
    val method = (read as? ReferenceInstruction)?.reference as? MethodReference
    return range.startRegister.takeIf {
        isMenuModel(instructions.getOrNull(index)) && range.opcode == Opcode.INVOKE_VIRTUAL_RANGE &&
            range.registerCount == 1 && method?.definingClass == COLLECTION_ARTIST && method.returnType == ARTIST_METADATA
    }
}

/**
 * Whether [index] holds T1's place in `Lp/mam1;->g`: `const/4 v3, 0x4`, the default mask that the menu model's
 * constructor takes. The frozen list is in v0 by then, on both paths to the model, and the model,
 * `new-instance v1, Lp/z7o;`, is twelve instructions back and built by the next one:
 * `invoke-direct {v1, v2, v0, v3}, Lp/z7o;-><init>(Lp/t4o;Ljava/util/List;I)V`, with the header in v2.
 */
internal fun isTrackMenuEnd(instructions: List<Instruction>, index: Int): Boolean {
    val model = instructions.getOrNull(index - 12)
    val mask = instructions.getOrNull(index)
    val build = instructions.getOrNull(index + 1)
    return isHookSite(model, Opcode.NEW_INSTANCE, MENU_MODEL) && (model as OneRegisterInstruction).registerA == 1 &&
        isHookSite(mask, Opcode.CONST_4) && (mask as OneRegisterInstruction).registerA == 3 &&
        (mask as NarrowLiteralInstruction).narrowLiteral == 4 &&
        isHookSite(build, Opcode.INVOKE_DIRECT, "$MENU_MODEL-><init>(Lp/t4o;Ljava/util/List;I)V") &&
        (build as FiveRegisterInstruction).let {
            it.registerCount == 4 && it.registerC == 1 && it.registerD == 2 && it.registerE == 0 && it.registerF == 3
        }
}

/**
 * The register that holds parameter [position] of an instance method with [registerCount] registers and
 * [parameters], counting from 0 after `this`: parameters sit in the last registers, a long or double in two.
 */
internal fun parameterRegister(registerCount: Int, parameters: List<CharSequence>, position: Int): Int {
    fun words(types: List<CharSequence>) = types.sumOf { if (it.toString() == "J" || it.toString() == "D") 2 else 1 }
    return registerCount - words(parameters) + words(parameters.take(position))
}

/**
 * Each expected `class#FIELD_NUMBER` that the schema of [type] in the APK lacks. [schemaFields] returns
 * the field numbers of a class's generated protobuf schema, or null when that class or schema is absent.
 * The generated classes no longer carry FIELD_NUMBER constants; their dynamicMethod builds a compact
 * schema string instead, and this reads the numbers from it.
 */
internal fun fieldNumberMismatches(expected: Map<String, Int>, schemaFields: (String) -> Set<Int>?): List<String> {
    val cache = mutableMapOf<String, Set<Int>?>()
    return expected.mapNotNull { (key, number) ->
        val type = key.substringBefore('#')
        val fields = cache.getOrPut(type) { schemaFields(type) }
        when {
            fields == null -> "$key missing"
            number in fields -> null
            else -> "$key expected $number, found schema fields ${fields.sorted()}"
        }
    }
}

/** The field numbers of [type]'s generated protobuf schema, also considering its classic metadata twin. */
internal fun schemaFieldNumbers(type: String, classDefByType: (String) -> ClassDef?): Set<Int>? {
    val candidates = mutableListOf(type)
    val classicMarker = "Lcom/spotify/metadata/classic/proto/"
    val slimMarker = "Lcom/spotify/metadata/proto/"
    when {
        type.startsWith(slimMarker) -> candidates += classicMarker + type.removePrefix(slimMarker)
        type.startsWith(classicMarker) -> candidates += slimMarker + type.removePrefix(classicMarker)
    }
    var fields: Set<Int>? = null
    for (candidate in candidates) {
        val definition = classDefByType(candidate) ?: continue
        val found = protobufSchemaFieldNumbers(definition) ?: continue
        fields = fields?.plus(found) ?: found
    }
    return fields
}

/**
 * Reads the field numbers from a generated protobuf message's `dynamicMethod`: the string passed to
 * `com.google.protobuf.f.newMessageInfo(defaultInstance, schema, objects)` is protobuf-java's compact
 * RawMessageInfo encoding. It starts with the flags and field count, then the counts and bounds, then
 * one entry per field: field number, type-with-extra-bits, and for oneof fields or fields with a has-bit
 * one more encoded integer. Null when the class has no dynamicMethod or schema call.
 */
internal fun protobufSchemaFieldNumbers(definition: ClassDef): Set<Int>? {
    val dynamicMethod = definition.methods.firstOrNull { it.name == "dynamicMethod" } ?: return null
    val instructions = dynamicMethod.implementation?.instructions?.toList() ?: return null
    val callIndex = instructions.indexOfFirst { instruction ->
        instruction.opcode == Opcode.INVOKE_STATIC &&
            ((instruction as? ReferenceInstruction)?.reference as? MethodReference)?.let {
                it.definingClass == "Lcom/google/protobuf/f;" && it.name == "newMessageInfo" &&
                    it.parameterTypes == listOf("Lp/p4n0;", "Ljava/lang/String;", "[Ljava/lang/Object;")
            } == true
    }
    if (callIndex < 0) return null
    val call = instructions[callIndex]
    val schemaRegister = when (call) {
        is FiveRegisterInstruction -> call.registerD
        is RegisterRangeInstruction -> call.startRegister + 1
        else -> return null
    }
    for (index in callIndex - 1 downTo 0) {
        val instruction = instructions[index]
        if (instruction !is OneRegisterInstruction || instruction.registerA != schemaRegister) continue
        if (instruction.opcode != Opcode.CONST_STRING && instruction.opcode != Opcode.CONST_STRING_JUMBO) return null
        val schema = ((instruction as ReferenceInstruction).reference as? StringReference)?.string ?: return null
        return decodeProtobufSchemaFieldNumbers(schema)
    }
    return null
}

/** Decodes field numbers from protobuf-java's RawMessageInfo schema string; see protobufSchemaFieldNumbers. */
internal fun decodeProtobufSchemaFieldNumbers(info: String): Set<Int>? {
    var position = 0
    fun nextInt(): Int? {
        if (position >= info.length) return null
        val first = info[position++].code
        if (first < 0xD800) return first
        var result = first and 0x1FFF
        var shift = 13
        while (position < info.length) {
            val next = info[position++].code
            if (next < 0xD800) {
                result = result or (next shl shift)
                return result
            }
            result = result or ((next and 0x1FFF) shl shift)
            shift += 13
            if (shift > 28) return null
        }
        return null
    }
    nextInt() ?: return null // flags
    val fieldCount = nextInt() ?: return null
    if (fieldCount == 0) return emptySet()
    if (fieldCount < 0 || fieldCount > 10_000) return null
    repeat(8) { nextInt() ?: return null } // oneof, has-bits, min, max, entries, maps, repeated, checkInitialized
    val fields = LinkedHashSet<Int>()
    repeat(fieldCount) {
        val number = nextInt() ?: return null
        val typeWithExtra = nextInt() ?: return null
        val type = typeWithExtra and 0xFF
        if (type >= 51 || (type <= 17 && (typeWithExtra and 0x1000) != 0)) {
            nextInt() ?: return null
        }
        fields += number
    }
    return fields
}

/** Whether [instruction] calls [name] on Spotify's `NativeRouter`, whose methods keep their names. */
private fun callsNativeRouter(instruction: Instruction?, name: String): Boolean {
    val method = (instruction as? ReferenceInstruction)?.reference as? MethodReference
    return method?.definingClass == NATIVE_ROUTER && method.name == name
}

/** Whether [definition] has a constructor that calls `NativeRouter.initializeScheduling`: the cosmos router service. */
internal fun isCosmosService(definition: ClassDef): Boolean = definition.methods.any { method ->
    method.name == "<init>" &&
        method.implementation?.instructions?.any { it.opcode == Opcode.INVOKE_VIRTUAL && callsNativeRouter(it, "initializeScheduling") } == true
}

/**
 * H1's place in the service's constructor: before its only return-void, which must directly follow
 * `NativeRouter.initializeScheduling` on the router, so the router already takes requests. That call's receiver
 * is the router the hook passes on. Null for any other shape.
 */
internal fun bridgeHookIndex(instructions: List<Instruction>): Int? {
    val index = instructions.indices.singleOrNull { instructions[it].opcode == Opcode.RETURN_VOID } ?: return null
    val call = instructions.getOrNull(index - 1)
    return index.takeIf {
        call?.opcode == Opcode.INVOKE_VIRTUAL && callsNativeRouter(call, "initializeScheduling") &&
            (call as FiveRegisterInstruction).registerCount == 2
    }
}

/**
 * H1's second place, in the service's `shutdown()`: 1, between the load of its router into a register and
 * `NativeRouter.deinitializeScheduling` on that register, which is the first thing Spotify does to stop it.
 * Null for any other shape.
 */
internal fun shutdownHookIndex(instructions: List<Instruction>): Int? {
    val load = instructions.getOrNull(0)
    val call = instructions.getOrNull(1)
    val field = (load as? ReferenceInstruction)?.reference as? FieldReference
    return 1.takeIf {
        load?.opcode == Opcode.IGET_OBJECT && field?.type == NATIVE_ROUTER && call?.opcode == Opcode.INVOKE_VIRTUAL &&
            callsNativeRouter(call, "deinitializeScheduling") && (call as FiveRegisterInstruction).registerCount == 1 &&
            call.registerC == (load as TwoRegisterInstruction).registerA
    }
}
