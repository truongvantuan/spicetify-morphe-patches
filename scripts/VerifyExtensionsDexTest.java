import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.immutable.*;
import com.android.tools.smali.dexlib2.immutable.instruction.*;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableFieldReference;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableTypeReference;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class VerifyExtensionsDexTest {
    static final String MENUS = VerifyExtensionsDex.MENU_BRIDGE;
    static final String CHIPS = VerifyExtensionsDex.CHIP_BRIDGE;
    static final String SHUFFLE = VerifyExtensionsDex.NOW_PLAYING_SHUFFLE;
    static final String PROVIDER = VerifyExtensionsDex.PLAYLIST_MENU_PROVIDER;
    static final List<String> LIST_MENU = List.of("Lp/zm91;", "Lp/m0f;", "Ljava/util/List;", "Ljava/util/List;", "Lp/qy4;");
    static final String FILTERS = VerifyExtensionsDex.HIDE_PODCASTS;
    static final String OBJECT = "Ljava/lang/Object;", LIST = "Ljava/util/List;", ARRAY_LIST = "Ljava/util/ArrayList;";
    static final String SECTION = "Lcom/spotify/casita/v1/resolved/Section;";
    static final String CHIP_BUILDER = "Lp/hff0;";
    static final String ROUTER = VerifyExtensionsDex.NATIVE_ROUTER;
    static final String SERVICE = VerifyExtensionsDex.SERVICE;
    static final String BRIDGE = VerifyExtensionsDex.BRIDGE;
    static final String TRACK_MENU = VerifyExtensionsDex.TRACK_MENU;
    static final String ARTIST_MENU = VerifyExtensionsDex.ARTIST_MENU;
    static final String MODEL = VerifyExtensionsDex.MENU_MODEL;
    static final String COLLECTION_TRACK = VerifyExtensionsDex.COLLECTION_TRACK;
    static final String COLLECTION_ARTIST = VerifyExtensionsDex.COLLECTION_ARTIST;
    static final String ARTIST_METADATA = VerifyExtensionsDex.ARTIST_METADATA;
    /** umj1.e's 30 parameters: only the first three matter, the third is the CollectionTrack. */
    static final List<String> TRACK_MENU_PARAMETERS = trackMenuParameters();

    enum Change {
        NONE, NO_HOOKS, MISSING_HOOK, SECOND_HOOK, WRONG_CALLER, WRONG_REGISTER, BEFORE_SCHEDULING, PRIVATE_TARGET,
        MISSING_TRACK_HOOK, TRACK_PASSES_ANOTHER_ROW, TRACK_RESULT_DROPPED, TRACK_AFTER_MODEL, TRACK_BEFORE_THE_HEADER,
        TRACK_AFTER_ANOTHER_HEADER, TRACK_BEFORE_ANOTHER_MODEL, TRACK_IN_ANOTHER_CLASS, ARTIST_WITHOUT_ITS_ROW,
        ARTIST_FROM_ANOTHER_ROW, ARTIST_IN_TRACK_MENU, MISSING_MENU_TARGET, PRIVATE_TRACK_TARGET, CAPABILITY_OFF,
        CAPABILITY_ON, MISSING_CHIPS_HOOK, CHIPS_IN_ANOTHER_CLASS, CHIPS_PASS_ANOTHER_REGISTER, CHIPS_RESULT_DROPPED,
        CHIPS_BEFORE_THE_REWRITE, CHIPS_AFTER_THE_COPY, MISSING_TAP_HOOK, TAP_IN_ANOTHER_CLASS,
        TAP_PASSES_ANOTHER_REGISTER, TAP_ANSWER_IGNORED, TAP_SKIPS_ELSEWHERE, TAP_AFTER_THE_SEND,
        TAP_BEFORE_THE_EVENT, MISSING_CHIP_TARGET, PRIVATE_TAP_TARGET, CHIPS_AFTER_ANOTHER_CALL,
        CHIPS_BEFORE_ANOTHER_COPY, TAP_AFTER_ANOTHER_EVENT, TAP_BRANCHES_ON_ANOTHER_REGISTER, TAP_BEFORE_SOMETHING_ELSE,
        MISSING_SHUFFLE_HOOK, SHUFFLE_IN_ANOTHER_CLASS, SHUFFLE_IN_ANOTHER_METHOD, SHUFFLE_PASSES_ANOTHER_REGISTER,
        SHUFFLE_BEFORE_THE_STORE, SHUFFLE_AFTER_ANOTHER_FIELD, SHUFFLE_AFTER_ANOTHER_REGISTERS_STORE,
        SHUFFLE_BEFORE_SOMETHING_ELSE, MISSING_SHUFFLE_TARGET, PRIVATE_SHUFFLE_TARGET,
        MISSING_PROVIDERS_HOOK, PROVIDERS_IN_ANOTHER_CLASS, PROVIDERS_IN_ANOTHER_METHOD, PROVIDERS_PASS_ANOTHER_REGISTER,
        PROVIDERS_RESULT_DROPPED, PROVIDERS_AFTER_THE_STORE, PROVIDERS_BEFORE_ANOTHER_STORE, PROVIDERS_STORED_ELSEWHERE,
        MISSING_PROVIDERS_TARGET, PRIVATE_PROVIDERS_TARGET, ONLY_FILTERS, MISSING_FILTER, SECOND_FILTER, FILTER_ELSEWHERE, FILTER_PASSES_THIS,
        FILTER_RESULT_DROPPED, GATE_INVERTED, GATE_SKIPS_TOO_FAR, GATE_AFTER_MAPPING, ITEMS_BEFORE_THEIR_FIELD,
        CHIPS_BEFORE_THE_BUILDER, SEARCH_CHIPS_BEFORE_SUPER, PRIVATE_FILTER, FILTER_WRONG_SIGNATURE,
        GATE_TESTS_ANOTHER_REGISTER, GATE_RETURNS_ONE, BRIDGE_ONLY,
        // The player bridge's second hook, in the service's shutdown, and what makes the first one fragile.
        MISSING_SHUTDOWN_HOOK, SECOND_SHUTDOWN_HOOK, SHUTDOWN_PASSES_ANOTHER_REGISTER, SHUTDOWN_BEFORE_THE_LOAD,
        SHUTDOWN_AFTER_THE_STOP, SHUTDOWN_IN_ANOTHER_METHOD, SHUTDOWN_IN_ANOTHER_CLASS, SHUTDOWN_STOPS_ANOTHER_ROUTER,
        SHUTDOWN_LOADS_ANOTHER_FIELD, MISSING_SHUTDOWN_TARGET, PRIVATE_SHUTDOWN_TARGET,
        BRIDGE_HOOK_IN_ANOTHER_CONSTRUCTOR, SECOND_ROUTER_STARTER, BRIDGE_AFTER_ANOTHER_CALL,
        // T1 and T2 after the move to 9.2.4.
        TRACK_PASSES_ANOTHER_TRACK, TRACK_MASK_CHANGED, TRACK_LIST_NOT_PASSED, ARTIST_AFTER_ANOTHER_LIST,
        ARTIST_RESULT_DROPPED, ARTIST_BEFORE_ANOTHER_MODEL, ARTIST_MODEL_READS_ANOTHER_REGISTER
    }

    @Test void acceptsEveryHook() throws Exception { check(Change.NONE, true); }
    @Test void acceptsNoHookWithoutThePatch() throws Exception { check(Change.NO_HOOKS, false); }
    @Test void acceptsTheBridgeHookAloneWithHomePins() throws Exception { check(Change.BRIDGE_ONLY, false, true); }
    @Test void acceptsEveryHookWithHomePinsToo() throws Exception { check(Change.NONE, true, true); }
    @Test void rejectsMenuHooksWithHomePinsAlone() { assertThrows(AssertionError.class, () -> check(Change.NONE, false, true)); }
    @Test void rejectsHomePinsWithoutTheBridgeHook() { assertThrows(AssertionError.class, () -> check(Change.NO_HOOKS, false, true)); }
    @Test void rejectsTheBridgeHookAloneWithoutHomePins() {
        assertThrows(AssertionError.class, () -> check(Change.BRIDGE_ONLY, false, false));
    }
    @Test void rejectsAMissingHook() { rejects(Change.MISSING_HOOK); }
    @Test void rejectsHooksWithoutThePatch() { assertThrows(AssertionError.class, () -> check(Change.NONE, false)); }
    @Test void rejectsASecondHook() { rejects(Change.SECOND_HOOK); }
    @Test void rejectsAHookInAnotherClass() { rejects(Change.WRONG_CALLER); }
    @Test void rejectsAHookThatPassesAnotherRegister() { rejects(Change.WRONG_REGISTER); }
    @Test void rejectsAHookBeforeTheRouterSchedules() { rejects(Change.BEFORE_SCHEDULING); }
    @Test void rejectsAHookAfterAnotherCall() { rejects(Change.BRIDGE_AFTER_ANOTHER_CALL); }
    @Test void rejectsAHookInAnotherConstructor() { rejects(Change.BRIDGE_HOOK_IN_ANOTHER_CONSTRUCTOR); }
    @Test void rejectsASecondClassThatStartsARouter() { rejects(Change.SECOND_ROUTER_STARTER); }
    @Test void rejectsAMissingShutdownHook() { rejects(Change.MISSING_SHUTDOWN_HOOK); }
    @Test void rejectsASecondShutdownHook() { rejects(Change.SECOND_SHUTDOWN_HOOK); }
    @Test void rejectsAShutdownHookThatPassesAnotherRegister() { rejects(Change.SHUTDOWN_PASSES_ANOTHER_REGISTER); }
    @Test void rejectsAShutdownHookBeforeTheRouterIsLoaded() { rejects(Change.SHUTDOWN_BEFORE_THE_LOAD); }
    @Test void rejectsAShutdownHookAfterTheRouterStops() { rejects(Change.SHUTDOWN_AFTER_THE_STOP); }
    @Test void rejectsAShutdownHookInAnotherMethod() { rejects(Change.SHUTDOWN_IN_ANOTHER_METHOD); }
    @Test void rejectsAShutdownHookInAnotherClass() { rejects(Change.SHUTDOWN_IN_ANOTHER_CLASS); }
    @Test void rejectsAShutdownHookBeforeAnotherRoutersStop() { rejects(Change.SHUTDOWN_STOPS_ANOTHER_ROUTER); }
    @Test void rejectsAShutdownHookAfterAnotherLoad() { rejects(Change.SHUTDOWN_LOADS_ANOTHER_FIELD); }
    @Test void rejectsAMissingShutdownTarget() { rejects(Change.MISSING_SHUTDOWN_TARGET); }
    @Test void rejectsAPrivateShutdownTarget() { rejects(Change.PRIVATE_SHUTDOWN_TARGET); }
    @Test void rejectsATargetSpotifyCantCall() { rejects(Change.PRIVATE_TARGET); }
    @Test void rejectsAMissingMenuHook() { rejects(Change.MISSING_TRACK_HOOK); }
    @Test void rejectsAMenuHookThatPassesAnotherRow() { rejects(Change.TRACK_PASSES_ANOTHER_ROW); }
    @Test void rejectsAMenuHookWhoseListIsDropped() { rejects(Change.TRACK_RESULT_DROPPED); }
    @Test void rejectsAMenuHookAfterTheModelIsBuilt() { rejects(Change.TRACK_AFTER_MODEL); }
    @Test void rejectsAMenuHookBeforeTheHeaderIsBuilt() { rejects(Change.TRACK_BEFORE_THE_HEADER); }
    @Test void rejectsAMenuHookAfterAnotherHeader() { rejects(Change.TRACK_AFTER_ANOTHER_HEADER); }
    @Test void rejectsAMenuHookThatPassesAnotherTrack() { rejects(Change.TRACK_PASSES_ANOTHER_TRACK); }
    @Test void rejectsAMenuHookBeforeAnotherMask() { rejects(Change.TRACK_MASK_CHANGED); }
    @Test void rejectsAMenuHookThatDoesNotPassTheList() { rejects(Change.TRACK_LIST_NOT_PASSED); }
    @Test void rejectsAnArtistHookAfterAnotherList() { rejects(Change.ARTIST_AFTER_ANOTHER_LIST); }
    @Test void rejectsAnArtistHookWhoseListIsDropped() { rejects(Change.ARTIST_RESULT_DROPPED); }
    @Test void rejectsAnArtistHookBeforeAnotherModel() { rejects(Change.ARTIST_BEFORE_ANOTHER_MODEL); }
    @Test void rejectsAnArtistHookWhoseArtistTheModelDoesNotRead() { rejects(Change.ARTIST_MODEL_READS_ANOTHER_REGISTER); }
    @Test void rejectsAMenuHookBeforeAnotherModel() { rejects(Change.TRACK_BEFORE_ANOTHER_MODEL); }
    @Test void rejectsAMenuHookInAnotherClass() { rejects(Change.TRACK_IN_ANOTHER_CLASS); }
    @Test void rejectsAnArtistHookWithoutTheArtist() { rejects(Change.ARTIST_WITHOUT_ITS_ROW); }
    @Test void rejectsAnArtistHookThatPassesAnotherRow() { rejects(Change.ARTIST_FROM_ANOTHER_ROW); }
    @Test void rejectsAnArtistHookInTheTrackMenu() { rejects(Change.ARTIST_IN_TRACK_MENU); }
    @Test void rejectsAMissingMenuBridge() { rejects(Change.MISSING_MENU_TARGET); }
    @Test void rejectsAPrivateMenuTarget() { rejects(Change.PRIVATE_TRACK_TARGET); }
    @Test void rejectsTheCapabilityOffWithThePatch() { rejects(Change.CAPABILITY_OFF); }
    @Test void rejectsTheCapabilityOnWithoutThePatch() { assertThrows(AssertionError.class, () -> check(Change.CAPABILITY_ON, false)); }
    @Test void rejectsAMissingChipsHook() { rejects(Change.MISSING_CHIPS_HOOK); }
    @Test void rejectsAChipsHookInAnotherClass() { rejects(Change.CHIPS_IN_ANOTHER_CLASS); }
    @Test void rejectsAChipsHookThatPassesAnotherRegister() { rejects(Change.CHIPS_PASS_ANOTHER_REGISTER); }
    @Test void rejectsAChipsHookWhoseListIsDropped() { rejects(Change.CHIPS_RESULT_DROPPED); }
    @Test void rejectsAChipsHookBeforeSpotifyRewritesTheChips() { rejects(Change.CHIPS_BEFORE_THE_REWRITE); }
    @Test void rejectsAChipsHookAfterTheChipsAreCopied() { rejects(Change.CHIPS_AFTER_THE_COPY); }
    @Test void rejectsAMissingTapHook() { rejects(Change.MISSING_TAP_HOOK); }
    @Test void rejectsATapHookInAnotherClass() { rejects(Change.TAP_IN_ANOTHER_CLASS); }
    @Test void rejectsATapHookThatPassesAnotherRegister() { rejects(Change.TAP_PASSES_ANOTHER_REGISTER); }
    @Test void rejectsATapHookWhoseAnswerIsIgnored() { rejects(Change.TAP_ANSWER_IGNORED); }
    @Test void rejectsATapHookThatSkipsElsewhere() { rejects(Change.TAP_SKIPS_ELSEWHERE); }
    @Test void rejectsATapHookAfterTheTapIsSent() { rejects(Change.TAP_AFTER_THE_SEND); }
    @Test void rejectsATapHookBeforeTheTapsEvent() { rejects(Change.TAP_BEFORE_THE_EVENT); }
    @Test void rejectsAMissingChipBridge() { rejects(Change.MISSING_CHIP_TARGET); }
    @Test void rejectsAPrivateTapTarget() { rejects(Change.PRIVATE_TAP_TARGET); }
    @Test void rejectsAChipsHookAfterAnotherCall() { rejects(Change.CHIPS_AFTER_ANOTHER_CALL); }
    @Test void rejectsAChipsHookBeforeAnotherCopy() { rejects(Change.CHIPS_BEFORE_ANOTHER_COPY); }
    @Test void rejectsATapHookAfterAnotherEvent() { rejects(Change.TAP_AFTER_ANOTHER_EVENT); }
    @Test void rejectsATapHookThatBranchesOnAnotherRegister() { rejects(Change.TAP_BRANCHES_ON_ANOTHER_REGISTER); }
    @Test void rejectsATapHookBeforeSomethingElse() { rejects(Change.TAP_BEFORE_SOMETHING_ELSE); }
    @Test void rejectsAMissingShuffleHook() { rejects(Change.MISSING_SHUFFLE_HOOK); }
    @Test void rejectsAShuffleHookInAnotherClass() { rejects(Change.SHUFFLE_IN_ANOTHER_CLASS); }
    @Test void rejectsAShuffleHookInAnotherMethod() { rejects(Change.SHUFFLE_IN_ANOTHER_METHOD); }
    @Test void rejectsAShuffleHookThatPassesAnotherRegister() { rejects(Change.SHUFFLE_PASSES_ANOTHER_REGISTER); }
    @Test void rejectsAShuffleHookBeforeTheButtonIsStored() { rejects(Change.SHUFFLE_BEFORE_THE_STORE); }
    @Test void rejectsAShuffleHookAfterAnotherFieldIsStored() { rejects(Change.SHUFFLE_AFTER_ANOTHER_FIELD); }
    @Test void rejectsAShuffleHookAfterAnotherRegisterIsStored() { rejects(Change.SHUFFLE_AFTER_ANOTHER_REGISTERS_STORE); }
    @Test void rejectsAShuffleHookBeforeSomethingElse() { rejects(Change.SHUFFLE_BEFORE_SOMETHING_ELSE); }
    @Test void rejectsAMissingShuffleTarget() { rejects(Change.MISSING_SHUFFLE_TARGET); }
    @Test void rejectsAPrivateShuffleTarget() { rejects(Change.PRIVATE_SHUFFLE_TARGET); }
    @Test void rejectsAMissingPlaylistMenuHook() { rejects(Change.MISSING_PROVIDERS_HOOK); }
    @Test void rejectsAPlaylistMenuHookInAnotherClass() { rejects(Change.PROVIDERS_IN_ANOTHER_CLASS); }
    @Test void rejectsAPlaylistMenuHookInAnotherMethod() { rejects(Change.PROVIDERS_IN_ANOTHER_METHOD); }
    @Test void rejectsAPlaylistMenuHookThatPassesAnotherRegister() { rejects(Change.PROVIDERS_PASS_ANOTHER_REGISTER); }
    @Test void rejectsAPlaylistMenuHookWhoseProvidersAreDropped() { rejects(Change.PROVIDERS_RESULT_DROPPED); }
    @Test void rejectsAPlaylistMenuHookAfterTheProvidersAreStored() { rejects(Change.PROVIDERS_AFTER_THE_STORE); }
    @Test void rejectsAPlaylistMenuHookBeforeAnotherStore() { rejects(Change.PROVIDERS_BEFORE_ANOTHER_STORE); }
    @Test void rejectsAPlaylistMenuHookWhoseProvidersGoElsewhere() { rejects(Change.PROVIDERS_STORED_ELSEWHERE); }
    @Test void rejectsAMissingPlaylistMenuProvider() { rejects(Change.MISSING_PROVIDERS_TARGET); }
    @Test void rejectsAPrivatePlaylistMenuTarget() { rejects(Change.PRIVATE_PROVIDERS_TARGET); }
    @Test void rejectsAPodcastFilterWithoutThePatch() {
        assertThrows(AssertionError.class, () -> check(Change.ONLY_FILTERS, false));
    }
    @Test void rejectsAMissingPodcastFilter() { rejects(Change.MISSING_FILTER); }
    @Test void rejectsASecondPodcastFilter() { rejects(Change.SECOND_FILTER); }
    @Test void rejectsAPodcastFilterInAnotherMethod() { rejects(Change.FILTER_ELSEWHERE); }
    @Test void rejectsAPodcastFilterThatPassesAnotherRegister() { rejects(Change.FILTER_PASSES_THIS); }
    @Test void rejectsAPodcastFilterWhoseResultIsDropped() { rejects(Change.FILTER_RESULT_DROPPED); }
    @Test void rejectsAGateThatDropsWhatItShouldKeep() { rejects(Change.GATE_INVERTED); }
    @Test void rejectsAGateThatSkipsSpotifysCode() { rejects(Change.GATE_SKIPS_TOO_FAR); }
    @Test void rejectsAGateAfterSpotifyMapsTheSection() { rejects(Change.GATE_AFTER_MAPPING); }
    @Test void rejectsAShelfFilterBeforeItsItems() { rejects(Change.ITEMS_BEFORE_THEIR_FIELD); }
    @Test void rejectsALibraryChipFilterBeforeTheChipsAreBuilt() { rejects(Change.CHIPS_BEFORE_THE_BUILDER); }
    @Test void rejectsASearchChipFilterBeforeTheSuperConstructor() { rejects(Change.SEARCH_CHIPS_BEFORE_SUPER); }
    @Test void rejectsAPrivatePodcastFilter() { rejects(Change.PRIVATE_FILTER); }
    @Test void rejectsAPodcastFilterCalledWithAnotherSignature() { rejects(Change.FILTER_WRONG_SIGNATURE); }
    @Test void rejectsAGateThatTestsAnotherRegister() { rejects(Change.GATE_TESTS_ANOTHER_REGISTER); }
    @Test void rejectsAGateThatReturnsSomethingButNull() { rejects(Change.GATE_RETURNS_ONE); }

    void rejects(Change change) {
        assertThrows(AssertionError.class, () -> check(change, true));
    }

    void check(Change change, boolean enabled) throws Exception {
        check(change, enabled, false);
    }

    void check(Change change, boolean enabled, boolean homePins) throws Exception {
        var classes = new ArrayList<ImmutableClassDef>();
        boolean serviceMoved = change == Change.SHUTDOWN_IN_ANOTHER_CLASS;
        classes.add(service(SERVICE, serviceMoved ? Change.MISSING_SHUTDOWN_HOOK : change));
        if (serviceMoved) {
            classes.add(definition("Lp/other;", method("Lp/other;", "shutdown", List.of(), "V", 0x11, 6, stopBody(Change.NONE, true))));
        }
        if (change == Change.SECOND_ROUTER_STARTER) classes.add(routerStarter("Lp/another;"));
        classes.add(new ImmutableClassDef(BRIDGE, 1, OBJECT, List.of(), null, Set.of(), List.of(), change == Change.MISSING_SHUTDOWN_TARGET
            ? List.of(target(BRIDGE, "onCosmos", List.of(OBJECT), "V", change == Change.PRIVATE_TARGET ? 0x0a : 0x09))
            : List.of(target(BRIDGE, "onCosmos", List.of(OBJECT), "V", change == Change.PRIVATE_TARGET ? 0x0a : 0x09),
                target(BRIDGE, "onShutdown", List.of(OBJECT), "V", change == Change.PRIVATE_SHUTDOWN_TARGET ? 0x0a : 0x09))));
        boolean moved = change == Change.TRACK_IN_ANOTHER_CLASS;
        classes.add(trackMenu(TRACK_MENU, moved ? Change.MISSING_TRACK_HOOK : change));
        if (moved) classes.add(trackMenu("Lp/other;", Change.NONE));
        classes.add(artistMenu(ARTIST_MENU, change));
        if (change != Change.MISSING_MENU_TARGET) {
            classes.add(new ImmutableClassDef(MENUS, 1, "Ljava/lang/Object;", List.of(), null, Set.of(), List.of(), List.of(
                target(MENUS, "track", List.of("Ljava/util/List;", "Ljava/lang/Object;"), "Ljava/util/List;",
                    change == Change.PRIVATE_TRACK_TARGET ? 0x0a : 0x09),
                target(MENUS, "artist", List.of("Ljava/util/List;", "Ljava/lang/Object;"), "Ljava/util/List;", 0x09))));
        }
        boolean capability = change == Change.CAPABILITY_ON || enabled && change != Change.CAPABILITY_OFF;
        classes.add(definition(VerifyExtensionsDex.INSTALLED, method(VerifyExtensionsDex.INSTALLED, "extensions", List.of(), "Z",
            0x09, 1, List.of(new ImmutableInstruction11n(Opcode.CONST_4, 0, capability ? 1 : 0), new ImmutableInstruction11x(Opcode.RETURN, 0)))));
        boolean chipsMoved = change == Change.CHIPS_IN_ANOTHER_CLASS;
        classes.add(definition("Lp/ze50;", feeds("Lp/ze50;", chipsMoved ? Change.MISSING_CHIPS_HOOK : change)));
        if (chipsMoved) classes.add(definition("Lp/elsewhere;", feeds("Lp/elsewhere;", Change.NONE)));
        boolean tapMoved = change == Change.TAP_IN_ANOTHER_CLASS;
        classes.add(definition("Lp/orw;", chipEvents("Lp/orw;", tapMoved ? Change.MISSING_TAP_HOOK : change)));
        if (tapMoved) classes.add(definition("Lp/somewhere;", chipEvents("Lp/somewhere;", Change.NONE)));
        if (change != Change.MISSING_CHIP_TARGET) {
            classes.add(new ImmutableClassDef(CHIPS, 1, "Ljava/lang/Object;", List.of(), null, Set.of(), List.of(), List.of(
                target(CHIPS, "chips", List.of("Ljava/util/List;"), "Ljava/util/List;", 0x09),
                method(CHIPS, "onTap", List.of("Ljava/lang/String;"), "Z", change == Change.PRIVATE_TAP_TARGET ? 0x0a : 0x09,
                    2, List.of(new ImmutableInstruction11n(Opcode.CONST_4, 0, 0), new ImmutableInstruction11x(Opcode.RETURN, 0))))));
        }
        boolean buttonMoved = change == Change.SHUFFLE_IN_ANOTHER_CLASS;
        classes.add(shuffleButton("Lp/zyu;", buttonMoved ? Change.MISSING_SHUFFLE_HOOK : change));
        if (buttonMoved) classes.add(shuffleButton("Lp/otherbutton;", Change.NONE));
        if (change != Change.MISSING_SHUFFLE_TARGET) {
            classes.add(definition(SHUFFLE, target(SHUFFLE, "onButton", List.of("Landroid/view/View;"), "V",
                change == Change.PRIVATE_SHUFFLE_TARGET ? 0x0a : 0x09)));
        }
        boolean menuMoved = change == Change.PROVIDERS_IN_ANOTHER_CLASS;
        classes.add(listMenu("Lp/wfg0;", menuMoved ? Change.MISSING_PROVIDERS_HOOK : change));
        if (menuMoved) classes.add(listMenu("Lp/othermenu;", Change.NONE));
        if (change != Change.MISSING_PROVIDERS_TARGET) {
            classes.add(definition(PROVIDER, target(PROVIDER, "providers", List.of("Ljava/util/List;"), "Ljava/util/List;",
                change == Change.PRIVATE_PROVIDERS_TARGET ? 0x0a : 0x09)));
        }
        classes.addAll(podcastFilters(change));
        if (change == Change.SECOND_HOOK || change == Change.WRONG_CALLER) {
            classes.add(definition("Lp/other;", method("Lp/other;", "run", List.of(), "V", 0x09, 4,
                List.of(schedule(), bridgeHook(0), new ImmutableInstruction10x(Opcode.RETURN_VOID)))));
        }
        if (change == Change.SECOND_SHUTDOWN_HOOK) {
            classes.add(definition("Lp/other;", method("Lp/other;", "run", List.of(), "V", 0x09, 4,
                List.of(shutdownHook(0), new ImmutableInstruction10x(Opcode.RETURN_VOID)))));
        }
        var dex = Files.createTempFile("extensions-verifier-", ".dex");
        try {
            DexPool.writeTo(dex.toString(), new ImmutableDexFile(Opcodes.getDefault(), classes));
            VerifyExtensionsDex.main(new String[]{dex.toString(), enabled ? "1" : "0", homePins ? "1" : "0"});
        } finally {
            Files.deleteIfExists(dex);
        }
    }

    /**
     * Hide podcasts' hooks, each in a stand-in for the Spotify method it sits in, and the filters they call.
     * P1 and P4 come first and return null for a dropped section or result; the others put the filtered list
     * back where Spotify reads it. P2 filters the six direct reads of Provided's list field in onl's mappers.
     */
    List<ImmutableClassDef> podcastFilters(Change change) {
        boolean hooked = !unhooked(change) && change != Change.BRIDGE_ONLY;
        var classes = new ArrayList<ImmutableClassDef>();
        var onlMethods = new ArrayList<ImmutableMethod>();
        var section = new ArrayList<Instruction>();
        var mapping = List.of(new ImmutableInstruction35c(Opcode.INVOKE_VIRTUAL, 2, 3, 4, 0, 0, 0,
                new ImmutableMethodReference("Lp/onl;", "m", List.of(SECTION), "Lp/ur90;")),
            new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0));
        if (change == Change.GATE_AFTER_MAPPING) section.addAll(mapping);
        if (hooked && change != Change.FILTER_ELSEWHERE) {
            section.addAll(gate("hideHomeSection", change == Change.FILTER_PASSES_THIS ? 3 : 4, false, change));
        }
        if (change != Change.GATE_AFTER_MAPPING) section.addAll(mapping);
        section.add(new ImmutableInstruction11x(Opcode.RETURN_OBJECT, 0));
        onlMethods.add(method("Lp/onl;", "x", List.of(SECTION), "Lp/ur90;", 0x11, 5, section));
        if (change == Change.FILTER_ELSEWHERE) {
            classes.add(definition("Lp/other;", method("Lp/other;", "x", List.of(SECTION), "Lp/ur90;", 0x11, 5,
                gate("hideHomeSection", 4, false, change))));
        }

        // P2: the six direct reads of Provided->a in the Home mappers e, m (three), n and w.
        var fieldType = "Lcom/spotify/casita/v1/resolved/Provided;";
        var eBody = new ArrayList<Instruction>();
        var eField = new ImmutableInstruction22c(Opcode.IGET_OBJECT, 9, 9, new ImmutableFieldReference(fieldType, "a", "Lp/ebc0;"));
        boolean early = hooked && change == Change.ITEMS_BEFORE_THEIR_FIELD;
        if (early) eBody.addAll(filter("filterHomeItems", LIST, LIST, 9, 9));
        eBody.add(eField);
        if (!early && hooked) eBody.addAll(filter("filterHomeItems", LIST, LIST, 9, 9));
        eBody.add(new ImmutableInstruction11x(Opcode.RETURN_OBJECT, 9));
        onlMethods.add(method("Lp/onl;", "e", List.of(SECTION), "Lp/tc4;", 0x11, 10, eBody));

        var mBody = new ArrayList<Instruction>();
        for (int i = 0; i < 3; i++) {
            var read = new ImmutableInstruction22c(Opcode.IGET_OBJECT, 2, 2, new ImmutableFieldReference(fieldType, "a", "Lp/ebc0;"));
            mBody.add(read);
            if (hooked) mBody.addAll(filter("filterHomeItems", LIST, LIST, 2, 2));
        }
        mBody.add(new ImmutableInstruction11x(Opcode.RETURN_OBJECT, 2));
        onlMethods.add(method("Lp/onl;", "m", List.of(SECTION), "Lp/ur90;", 0x11, 38, mBody));

        var nBody = new ArrayList<Instruction>();
        nBody.add(new ImmutableInstruction22c(Opcode.IGET_OBJECT, 5, 5, new ImmutableFieldReference(fieldType, "a", "Lp/ebc0;")));
        if (hooked) nBody.addAll(filter("filterHomeItems", LIST, LIST, 5, 5));
        nBody.add(new ImmutableInstruction11x(Opcode.RETURN_OBJECT, 5));
        onlMethods.add(method("Lp/onl;", "n", List.of(SECTION), "Lp/nwa0;", 0x11, 10, nBody));

        var wBody = new ArrayList<Instruction>();
        wBody.add(new ImmutableInstruction22c(Opcode.IGET_OBJECT, 7, 7, new ImmutableFieldReference(fieldType, "a", "Lp/ebc0;")));
        if (hooked) wBody.addAll(filter("filterHomeItems", LIST, LIST, 7, 7));
        wBody.add(new ImmutableInstruction11x(Opcode.RETURN_OBJECT, 7));
        onlMethods.add(method("Lp/onl;", "w", List.of(SECTION), "Lp/v0e1;", 0x11, 9, wBody));
        classes.add(new ImmutableClassDef("Lp/onl;", 1, OBJECT, List.of(), null, Set.of(), List.of(), onlMethods));

        // P3: the static va30.a(List), 22 registers, so the chips are v21, past what invoke-static can name.
        var homeChips = new ArrayList<Instruction>();
        if (hooked) homeChips.addAll(filterRange("filterHomeChips", change == Change.FILTER_WRONG_SIGNATURE ? "Ljava/util/Collection;" : LIST,
            LIST, 21, change == Change.FILTER_RESULT_DROPPED ? 0 : 21));
        homeChips.add(new ImmutableInstruction22x(Opcode.MOVE_OBJECT_FROM16, 0, 21));
        homeChips.add(new ImmutableInstruction21c(Opcode.NEW_INSTANCE, 1, new ImmutableTypeReference(ARRAY_LIST)));
        homeChips.add(new ImmutableInstruction11x(Opcode.RETURN_OBJECT, 1));
        classes.add(definition("Lp/va30;", method("Lp/va30;", "a", List.of(LIST), ARRAY_LIST, 0x19, 22, homeChips)));

        // P4: jma1.a(Entity)->pt00, 49 registers, so the entity is v48, past what invoke-static can name.
        var entity = new ArrayList<Instruction>();
        if (hooked) entity.addAll(gate("hideSearchEntity", 48, true, change));
        entity.add(new ImmutableInstruction22x(Opcode.MOVE_OBJECT_FROM16, 0, 47));
        entity.add(new ImmutableInstruction11x(Opcode.RETURN_OBJECT, 0));
        classes.add(definition("Lp/jma1;", method("Lp/jma1;", "a", List.of("Lcom/spotify/searchview/proto/Entity;"),
            "Lp/pt00;", 0x11, 49, entity)));

        // P5: n2n's constructor, 2 registers: this in v0, the chips in v1.
        var searchChips = new ArrayList<Instruction>();
        var init = new ImmutableInstruction35c(Opcode.INVOKE_DIRECT, 1, 0, 0, 0, 0, 0,
            new ImmutableMethodReference(OBJECT, "<init>", List.of(), "V"));
        boolean beforeSuper = change == Change.SEARCH_CHIPS_BEFORE_SUPER;
        if (!beforeSuper) searchChips.add(init);
        if (hooked) searchChips.addAll(filter("filterSearchChips", ARRAY_LIST, ARRAY_LIST, 1, 1));
        if (beforeSuper) searchChips.add(init);
        searchChips.add(new ImmutableInstruction22c(Opcode.IPUT_OBJECT, 1, 0, new ImmutableFieldReference("Lp/n2n;", "a", ARRAY_LIST)));
        searchChips.add(new ImmutableInstruction10x(Opcode.RETURN_VOID));
        classes.add(definition("Lp/n2n;", method("Lp/n2n;", "<init>", List.of(ARRAY_LIST), "V", 0x10001, 2, searchChips)));

        // P6: qav.invoke, 16 registers, where the chip builder's list lands in v9 on its way to Lp/pwh0;.
        var libraryChips = new ArrayList<Instruction>();
        var build = List.of(new ImmutableInstruction3rc(Opcode.INVOKE_INTERFACE_RANGE, 7, 6, new ImmutableMethodReference(
                CHIP_BUILDER, "a", List.of("Z", "Z", "Lspotify/your_library/esperanto/proto/YourLibraryResponseHeader;", LIST, LIST), LIST)),
            new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 9));
        boolean beforeBuilder = change == Change.CHIPS_BEFORE_THE_BUILDER;
        if (!beforeBuilder) libraryChips.addAll(build);
        if (hooked && change != Change.MISSING_FILTER) libraryChips.addAll(filter("filterLibraryChips", LIST, LIST, 9, 9));
        if (change == Change.SECOND_FILTER) libraryChips.addAll(filter("filterLibraryChips", LIST, LIST, 9, 9));
        if (beforeBuilder) libraryChips.addAll(build);
        libraryChips.add(new ImmutableInstruction11x(Opcode.RETURN_OBJECT, 9));
        classes.add(definition("Lp/qav;", method("Lp/qav;", "invoke", List.of(OBJECT, OBJECT), OBJECT, 0x11, 16, libraryChips)));
        // The extension's own settings call HidePodcasts too, for the audiobook switch, in every APK the settings
        // patch builds. Those calls aren't hooks.
        var settings = "Lapp/spicetify/extension/spotify/settings/ExtensionSettings;";
        classes.add(definition(settings, method(settings, "open", List.of("Landroid/content/Context;"), "V", 0x08, 2, List.of(
            new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 1, 1, 0, 0, 0, 0,
                new ImmutableMethodReference(FILTERS, "audiobooksHidden", List.of("Landroid/content/Context;"), "Z")),
            new ImmutableInstruction11x(Opcode.MOVE_RESULT, 0),
            new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 2, 1, 0, 0, 0, 0,
                new ImmutableMethodReference(FILTERS, "setAudiobooksHidden", List.of("Landroid/content/Context;", "Z"), "V")),
            new ImmutableInstruction10x(Opcode.RETURN_VOID)))));
        classes.add(new ImmutableClassDef(FILTERS, 1, OBJECT, List.of(), null, Set.of(), List.of(), List.of(
            target(FILTERS, "hideHomeSection", List.of(OBJECT), "Z", 0x09),
            target(FILTERS, "filterHomeItems", List.of(LIST), LIST, 0x09),
            target(FILTERS, "filterHomeChips", List.of(LIST), LIST, 0x09),
            target(FILTERS, "hideSearchEntity", List.of(OBJECT), "Z", 0x09),
            target(FILTERS, "filterSearchChips", List.of(ARRAY_LIST), ARRAY_LIST, 0x09),
            target(FILTERS, "filterLibraryChips", List.of(LIST), LIST, change == Change.PRIVATE_FILTER ? 0x0a : 0x09))));
        return classes;
    }

    /** `invoke-static {vArgument}, filter`, then `move-result-object vResult`. */
    List<Instruction> filter(String name, String parameter, String result, int argument, int resultRegister) {
        return List.of(new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 1, argument, 0, 0, 0, 0,
                new ImmutableMethodReference(FILTERS, name, List.of(parameter), result)),
            new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, resultRegister));
    }

    /** The same, as `invoke-static/range {vArgument .. vArgument}`, for a register past v15. */
    List<Instruction> filterRange(String name, String parameter, String result, int argument, int resultRegister) {
        return List.of(new ImmutableInstruction3rc(Opcode.INVOKE_STATIC_RANGE, argument, 1,
                new ImmutableMethodReference(FILTERS, name, List.of(parameter), result)),
            new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, resultRegister));
    }

    /** P1's and P4's gate: ask the filter, and return null when it says to drop, else skip to Spotify's code. */
    List<Instruction> gate(String name, int argument, boolean range, Change change) {
        var reference = new ImmutableMethodReference(FILTERS, name, List.of(OBJECT), "Z");
        return List.of(range ? new ImmutableInstruction3rc(Opcode.INVOKE_STATIC_RANGE, argument, 1, reference)
                : new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 1, argument, 0, 0, 0, 0, reference),
            new ImmutableInstruction11x(Opcode.MOVE_RESULT, 0),
            new ImmutableInstruction21t(change == Change.GATE_INVERTED && range ? Opcode.IF_NEZ : Opcode.IF_EQZ,
                change == Change.GATE_TESTS_ANOTHER_REGISTER && range ? 1 : 0,
                change == Change.GATE_SKIPS_TOO_FAR && range ? 6 : 4),
            new ImmutableInstruction11n(Opcode.CONST_4, 0, change == Change.GATE_RETURNS_ONE && range ? 1 : 0),
            new ImmutableInstruction11x(Opcode.RETURN_OBJECT, 0));
    }

    /**
     * The cosmos router service. Its constructor (4 registers, so this is v2 and the parameter v3) starts the
     * native router in v0 and H1 passes that router on; its shutdown (6 registers, so this is v5) loads the router
     * into v0 and stops it, and H1's second hook passes it on first. SHUTDOWN_IN_ANOTHER_METHOD and
     * BRIDGE_HOOK_IN_ANOTHER_CONSTRUCTOR move a hook into another method of the same class.
     */
    ImmutableClassDef service(String owner, Change change) {
        var methods = new ArrayList<ImmutableMethod>();
        methods.add(constructor(owner, change));
        methods.add(method(owner, "shutdown", List.of(), "V", 0x11, 6, stopBody(change, shutdownHooked(change))));
        if (change == Change.SHUTDOWN_IN_ANOTHER_METHOD) {
            methods.add(method(owner, "close", List.of(), "V", 0x11, 6, stopBody(Change.NONE, true)));
        }
        if (change == Change.BRIDGE_HOOK_IN_ANOTHER_CONSTRUCTOR) {
            methods.add(method(owner, "<init>", List.of("Lp/g0p;", "Z"), "V", 0x10001, 5,
                List.of(schedule(), bridgeHook(0), new ImmutableInstruction10x(Opcode.RETURN_VOID))));
        }
        return new ImmutableClassDef(owner, 1, OBJECT, List.of(), null, Set.of(), List.of(), methods);
    }

    ImmutableMethod constructor(String owner, Change change) {
        boolean withoutHook = unhooked(change) || change == Change.MISSING_HOOK || change == Change.WRONG_CALLER
            || change == Change.ONLY_FILTERS || change == Change.BRIDGE_HOOK_IN_ANOTHER_CONSTRUCTOR;
        List<Instruction> code = new ArrayList<>();
        if (change == Change.BEFORE_SCHEDULING) code.add(bridgeHook(0));
        code.add(schedule());
        if (change == Change.BRIDGE_AFTER_ANOTHER_CALL) code.add(stop(0, "destroy"));
        if (!withoutHook && change != Change.BEFORE_SCHEDULING) code.add(bridgeHook(change == Change.WRONG_REGISTER ? 2 : 0));
        code.add(new ImmutableInstruction10x(Opcode.RETURN_VOID));
        return method(owner, "<init>", List.of("Lp/g0p;"), "V", 0x10001, 4, code);
    }

    /** A class whose constructor starts a native router too, and has no hook. */
    ImmutableClassDef routerStarter(String owner) {
        return definition(owner, method(owner, "<init>", List.of(), "V", 0x10001, 4,
            List.of(schedule(), new ImmutableInstruction10x(Opcode.RETURN_VOID))));
    }

    boolean shutdownHooked(Change change) {
        return !unhooked(change) && change != Change.MISSING_SHUTDOWN_HOOK && change != Change.ONLY_FILTERS
            && change != Change.SHUTDOWN_IN_ANOTHER_METHOD;
    }

    /**
     * A shutdown's start: the router is loaded into v0, H1's second hook passes it on when {@code hooked}, and the
     * router's scheduling stops. Then Spotify destroys it, which the hook is there to get ahead of.
     */
    List<Instruction> stopBody(Change change, boolean hooked) {
        var load = new ImmutableInstruction22c(Opcode.IGET_OBJECT, 0, 5, change == Change.SHUTDOWN_LOADS_ANOTHER_FIELD
            ? new ImmutableFieldReference(SERVICE, "a", "Lp/bl71;") : new ImmutableFieldReference(SERVICE, "b", ROUTER));
        List<Instruction> code = new ArrayList<>();
        if (hooked && change == Change.SHUTDOWN_BEFORE_THE_LOAD) code.add(shutdownHook(0));
        code.add(load);
        if (hooked && change != Change.SHUTDOWN_BEFORE_THE_LOAD && change != Change.SHUTDOWN_AFTER_THE_STOP) {
            code.add(shutdownHook(change == Change.SHUTDOWN_PASSES_ANOTHER_REGISTER ? 5 : 0));
        }
        code.add(stop(change == Change.SHUTDOWN_STOPS_ANOTHER_ROUTER ? 1 : 0, "deinitializeScheduling"));
        if (hooked && change == Change.SHUTDOWN_AFTER_THE_STOP) code.add(shutdownHook(0));
        code.add(stop(0, "destroy"));
        code.add(new ImmutableInstruction10x(Opcode.RETURN_VOID));
        return code;
    }

    /** `invoke-virtual {v[receiver]}, NativeRouter;->[name]()V`. */
    ImmutableInstruction35c stop(int receiver, String name) {
        return new ImmutableInstruction35c(Opcode.INVOKE_VIRTUAL, 1, receiver, 0, 0, 0, 0,
            new ImmutableMethodReference(ROUTER, name, List.of(), "V"));
    }

    ImmutableInstruction35c shutdownHook(int register) {
        return new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 1, register, 0, 0, 0, 0,
            new ImmutableMethodReference(BRIDGE, "onShutdown", List.of(OBJECT), "V"));
    }

    /**
     * The track menu, Lp/mam1;->g, from the model's new-instance on: the model in v1, the header built into v2
     * by Lp/mam1;->h, T1, then the model's default mask in v3 and the constructor call, with the frozen list
     * in v0. T1 moves the track from v51, the third parameter of the 31, to v3, which the mask overwrites
     * right after. TRACK_IN_ANOTHER_CLASS gives the same code to another class.
     */
    ImmutableClassDef trackMenu(String owner, Change change) {
        boolean asArtist = change == Change.ARTIST_IN_TRACK_MENU;
        String name = asArtist ? "artist" : "track";
        var hook = new ArrayList<Instruction>();
        hook.add(new ImmutableInstruction22x(Opcode.MOVE_OBJECT_FROM16, 3, change == Change.TRACK_PASSES_ANOTHER_TRACK ? 52 : 51));
        hook.add(new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 2, change == Change.TRACK_LIST_NOT_PASSED ? 1 : 0,
            change == Change.TRACK_PASSES_ANOTHER_ROW ? 4 : 3, 0, 0, 0,
            new ImmutableMethodReference(MENUS, name, List.of("Ljava/util/List;", "Ljava/lang/Object;"), "Ljava/util/List;")));
        hook.add(new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, change == Change.TRACK_RESULT_DROPPED ? 2 : 0));
        var freeze = List.of(
            new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 1, 0, 0, 0, 0, 0, new ImmutableMethodReference(
                "Lp/jkn1;", "n", List.of("Ljava/util/List;"), "Lp/r3g0;")),
            new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0));
        var model = new ImmutableInstruction21c(Opcode.NEW_INSTANCE, 1, new ImmutableTypeReference(MODEL));
        var header = List.of(
            new ImmutableInstruction35c(Opcode.INVOKE_VIRTUAL, 5, 0, 2, 4, 5, 6, new ImmutableMethodReference(
                change == Change.TRACK_AFTER_ANOTHER_HEADER ? "Lp/other;" : TRACK_MENU, "h",
                List.of(COLLECTION_TRACK, "Lcom/spotify/cosmos/util/proto/AlbumMetadata;",
                    "Lcom/spotify/cosmos/util/proto/TrackArtistMetadata;", "Z"), "Lp/t4o;")),
            new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 2));
        var mask = new ImmutableInstruction11n(Opcode.CONST_4, 3, change == Change.TRACK_MASK_CHANGED ? 3 : 4);
        var build = new ImmutableInstruction35c(Opcode.INVOKE_DIRECT, 4, 1, 2, 0, 3, 0, new ImmutableMethodReference(
            change == Change.TRACK_BEFORE_ANOTHER_MODEL ? "Lp/other;" : MODEL, "<init>", List.of("Lp/t4o;", "Ljava/util/List;", "I"), "V"));
        boolean hooked = !unhooked(change) && change != Change.ONLY_FILTERS && change != Change.BRIDGE_ONLY
            && change != Change.MISSING_TRACK_HOOK;
        List<Instruction> code = new ArrayList<>(freeze);
        code.add(model);
        // The model must stay twelve instructions before the model constructor's mask.
        for (int i = 0; i < 9; i++) code.add(new ImmutableInstruction10x(Opcode.NOP));
        if (hooked && change == Change.TRACK_BEFORE_THE_HEADER) code.addAll(hook);
        code.addAll(header);
        if (hooked && change != Change.TRACK_BEFORE_THE_HEADER && change != Change.TRACK_AFTER_MODEL) code.addAll(hook);
        code.add(mask);
        code.add(build);
        if (hooked && change == Change.TRACK_AFTER_MODEL) code.addAll(hook);
        code.add(new ImmutableInstruction11x(Opcode.RETURN_OBJECT, 1));
        return new ImmutableClassDef(owner, 1, OBJECT, List.of(), null, Set.of(), List.of(), List.of(
            method(owner, "g", TRACK_MENU_PARAMETERS, MODEL, 0x11, 80, code)));
    }

    /**
     * The artist menu, Lp/xy6;->invokeSuspend, from its frozen item list on: the list in v0, T2, the model's
     * new-instance into v1, and the read of the artist that the model's code starts with, from v35. T2 moves that
     * artist to v1, which the new-instance overwrites right after.
     */
    ImmutableClassDef artistMenu(String owner, Change change) {
        var hook = new ArrayList<Instruction>();
        if (change != Change.ARTIST_WITHOUT_ITS_ROW) {
            hook.add(new ImmutableInstruction22x(Opcode.MOVE_OBJECT_FROM16, 1, change == Change.ARTIST_FROM_ANOTHER_ROW ? 34 : 35));
        }
        hook.add(new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 2, 0, 1, 0, 0, 0,
            new ImmutableMethodReference(MENUS, "artist", List.of("Ljava/util/List;", "Ljava/lang/Object;"), "Ljava/util/List;")));
        hook.add(new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, change == Change.ARTIST_RESULT_DROPPED ? 2 : 0));
        var freeze = List.of(
            new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 1, 3, 0, 0, 0, 0, new ImmutableMethodReference(
                change == Change.ARTIST_AFTER_ANOTHER_LIST ? "Lp/other;" : "Lp/jkn1;", "n",
                List.of("Ljava/util/List;"), "Lp/r3g0;")),
            new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0));
        var model = new ImmutableInstruction21c(Opcode.NEW_INSTANCE, 1, new ImmutableTypeReference(
            change == Change.ARTIST_BEFORE_ANOTHER_MODEL ? "Lp/other;" : MODEL));
        var read = new ImmutableInstruction3rc(Opcode.INVOKE_VIRTUAL_RANGE,
            change == Change.ARTIST_MODEL_READS_ANOTHER_REGISTER ? 36 : 35, 1,
            new ImmutableMethodReference(COLLECTION_ARTIST, "h", List.of(), ARTIST_METADATA));
        boolean hooked = !unhooked(change) && change != Change.ONLY_FILTERS && change != Change.BRIDGE_ONLY;
        List<Instruction> code = new ArrayList<>(freeze);
        if (hooked) code.addAll(hook);
        code.add(model);
        code.add(read);
        code.add(new ImmutableInstruction11x(Opcode.RETURN_OBJECT, 1));
        return new ImmutableClassDef(owner, 1, OBJECT, List.of(), null, Set.of(), List.of(), List.of(
            method(owner, "invokeSuspend", List.of(OBJECT), OBJECT, 0x11, 43, code)));
    }

    /** A build without the patch: no hooks, whatever its capability says. */
    static boolean unhooked(Change change) {
        return change == Change.NO_HOOKS || change == Change.CAPABILITY_ON;
    }

    /**
     * Home's feed mapping, Lp/ze50;->a (9 registers, so the chips are v5 and v7 is the copy):
     * Lp/va30;->a rewrites the fields, the chip bridge replaces the list in v5, and a new ArrayList in v7
     * copies it.
     */
    ImmutableMethod feeds(String owner, Change change) {
        var rewrite = List.of(
            new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 1, 7, 0, 0, 0, 0, new ImmutableMethodReference(
                change == Change.CHIPS_AFTER_ANOTHER_CALL ? "Lp/other;" : "Lp/va30;", "a", List.of("Ljava/util/List;"),
                "Ljava/util/ArrayList;")),
            new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 5));
        var hook = List.of(
            new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 1, change == Change.CHIPS_PASS_ANOTHER_REGISTER ? 4 : 5, 0, 0, 0, 0,
                new ImmutableMethodReference(CHIPS, "chips", List.of("Ljava/util/List;"), "Ljava/util/List;")),
            new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, change == Change.CHIPS_RESULT_DROPPED ? 0 : 5));
        var copy = new ImmutableInstruction21c(Opcode.NEW_INSTANCE, 7, new ImmutableTypeReference(
            change == Change.CHIPS_BEFORE_ANOTHER_COPY ? "Ljava/util/LinkedList;" : "Ljava/util/ArrayList;"));
        boolean hooked = !unhooked(change) && change != Change.BRIDGE_ONLY && change != Change.MISSING_CHIPS_HOOK;
        List<Instruction> code = new ArrayList<>();
        if (hooked && change == Change.CHIPS_BEFORE_THE_REWRITE) code.addAll(hook);
        code.addAll(rewrite);
        if (hooked && change != Change.CHIPS_BEFORE_THE_REWRITE && change != Change.CHIPS_AFTER_THE_COPY) code.addAll(hook);
        code.add(copy);
        if (hooked && change == Change.CHIPS_AFTER_THE_COPY) code.addAll(hook);
        code.add(new ImmutableInstruction11x(Opcode.RETURN_OBJECT, 5));
        return method(owner, "a", List.of("Lp/su60;", "Z", "Lp/zbo;"), OBJECT, 0x11, 9, code);
    }

    /**
     * Home's chip events, Lp/orw;->invoke: the tap's Lp/lp20; is built from the chip's id in v1 into v0,
     * the chip bridge takes the id and skips to the case's const/4 v9, 0; return-object v9 when it handled
     * the tap, and otherwise the event goes to Home's loop, Lp/zt60;->invoke.
     */
    ImmutableMethod chipEvents(String owner, Change change) {
        String type = change == Change.TAP_AFTER_ANOTHER_EVENT ? "Lp/other;" : "Lp/lp20;";
        var event = List.of(
            new ImmutableInstruction21c(Opcode.NEW_INSTANCE, 0, new ImmutableTypeReference(type)),
            new ImmutableInstruction35c(Opcode.INVOKE_DIRECT, 4, 0, 1, 2, 3, 0,
                new ImmutableMethodReference(type, "<init>", List.of("Ljava/lang/String;", "Lp/f3c0;", "I"), "V")));
        var send = new ImmutableInstruction35c(Opcode.INVOKE_VIRTUAL, 2, 3, 0, 0, 0, 0,
            new ImmutableMethodReference("Lp/zt60;", "invoke", List.of("Ljava/lang/Object;"), "Ljava/lang/Object;"));
        var done = List.of(new ImmutableInstruction11n(Opcode.CONST_4, 9, 0), new ImmutableInstruction11x(Opcode.RETURN_OBJECT, 9));
        boolean hooked = !unhooked(change) && change != Change.BRIDGE_ONLY && change != Change.MISSING_TAP_HOOK;
        boolean nop = change == Change.TAP_BEFORE_SOMETHING_ELSE;
        List<Instruction> code = new ArrayList<>();
        if (hooked && change == Change.TAP_BEFORE_THE_EVENT) {
            code.addAll(tapHook(change, 2 + 5 + 3));
            code.addAll(event);
            code.add(send);
        } else if (hooked && change == Change.TAP_AFTER_THE_SEND) {
            code.addAll(event);
            code.add(send);
            code.addAll(tapHook(change, 2));
        } else {
            code.addAll(event);
            if (hooked) {
                int offset = 2 + (nop ? 1 : 0) + 3;
                if (change == Change.TAP_SKIPS_ELSEWHERE) offset += 1;
                code.addAll(tapHook(change, offset));
            }
            if (nop) code.add(new ImmutableInstruction10x(Opcode.NOP));
            code.add(send);
        }
        code.addAll(done);
        return method(owner, "invoke", List.of("Ljava/lang/Object;", "Ljava/lang/Object;"), "Ljava/lang/Object;", 0x01, 16, code);
    }

    /** B: the chip's id in v1 goes to the chip bridge, whose answer, when true, branches {@code offset} code units on. */
    List<Instruction> tapHook(Change change, int offset) {
        return List.of(
            new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 1, change == Change.TAP_PASSES_ANOTHER_REGISTER ? 2 : 1, 0, 0, 0, 0,
                new ImmutableMethodReference(CHIPS, "onTap", List.of("Ljava/lang/String;"), "Z")),
            new ImmutableInstruction11x(Opcode.MOVE_RESULT, 1),
            new ImmutableInstruction21t(change == Change.TAP_ANSWER_IGNORED ? Opcode.IF_EQZ : Opcode.IF_NEZ,
                change == Change.TAP_BRANCHES_ON_ANOTHER_REGISTER ? 2 : 1, offset));
    }

    /**
     * Now Playing's shuffle button, Lp/zyu;: its constructor stores the button from v2 in field t, N1 hands v2 to
     * NowPlayingShuffle, and the constructor returns. 6 registers, so this is v4. SHUFFLE_IN_ANOTHER_METHOD
     * moves that ending, hook and all, into another method of the class with the same parameters, and
     * SHUFFLE_IN_ANOTHER_CLASS gives the same code, still storing into Lp/zyu;'s field, to another class.
     */
    ImmutableClassDef shuffleButton(String owner, Change change) {
        boolean hooked = !unhooked(change) && change != Change.BRIDGE_ONLY && change != Change.MISSING_SHUFFLE_HOOK;
        boolean moved = change == Change.SHUFFLE_IN_ANOTHER_METHOD;
        var methods = new ArrayList<ImmutableMethod>();
        methods.add(method(owner, "<init>", List.of("Landroid/content/Context;"), "V", 0x10001, 6,
            buttonEnd(change, hooked && !moved)));
        if (moved) {
            methods.add(method(owner, "a", List.of("Landroid/content/Context;"), "V", 0x11, 6, buttonEnd(Change.NONE, true)));
        }
        return new ImmutableClassDef(owner, 1, "Ljava/lang/Object;", List.of(), null, Set.of(), List.of(), methods);
    }

    /** The store of the button into Lp/zyu;'s field, N1 when {@code hooked}, and the return. */
    List<Instruction> buttonEnd(Change change, boolean hooked) {
        var store = new ImmutableInstruction22c(Opcode.IPUT_OBJECT,
            change == Change.SHUFFLE_AFTER_ANOTHER_REGISTERS_STORE ? 3 : 2, 4, new ImmutableFieldReference("Lp/zyu;",
                change == Change.SHUFFLE_AFTER_ANOTHER_FIELD ? "i" : "t", OBJECT));
        var hook = new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 1, change == Change.SHUFFLE_PASSES_ANOTHER_REGISTER ? 3 : 2,
            0, 0, 0, 0, new ImmutableMethodReference(SHUFFLE, "onButton", List.of("Landroid/view/View;"), "V"));
        List<Instruction> code = new ArrayList<>();
        if (hooked && change == Change.SHUFFLE_BEFORE_THE_STORE) code.add(hook);
        code.add(store);
        if (hooked && change != Change.SHUFFLE_BEFORE_THE_STORE) code.add(hook);
        if (change == Change.SHUFFLE_BEFORE_SOMETHING_ELSE) code.add(new ImmutableInstruction10x(Opcode.NOP));
        code.add(new ImmutableInstruction10x(Opcode.RETURN_VOID));
        return code;
    }

    /**
     * The list menu, Lp/wfg0;: its constructor (6 registers, so this is v0 and the item providers are v4) stores
     * another list in field c, M1 replaces the providers in v4, and the constructor stores them in field d.
     * PROVIDERS_IN_ANOTHER_METHOD moves that code, hook and all, into another method of the class with the same
     * parameters, and PROVIDERS_IN_ANOTHER_CLASS gives the same code, still storing into Lp/wfg0;'s fields, to
     * another class.
     */
    ImmutableClassDef listMenu(String owner, Change change) {
        boolean hooked = !unhooked(change) && change != Change.BRIDGE_ONLY && change != Change.MISSING_PROVIDERS_HOOK;
        boolean moved = change == Change.PROVIDERS_IN_ANOTHER_METHOD;
        var methods = new ArrayList<ImmutableMethod>();
        methods.add(method(owner, "<init>", LIST_MENU, "V", 0x10001, 6, providersStore(change, hooked && !moved)));
        if (moved) methods.add(method(owner, "e", LIST_MENU, "V", 0x11, 6, providersStore(Change.NONE, true)));
        return new ImmutableClassDef(owner, 1, "Ljava/lang/Object;", List.of(), null, Set.of(), List.of(), methods);
    }

    /** The stores of Lp/wfg0;'s fields c and d, with M1 before the store of d when {@code hooked}, and the return. */
    List<Instruction> providersStore(Change change, boolean hooked) {
        var hook = List.of(
            new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 1, change == Change.PROVIDERS_PASS_ANOTHER_REGISTER ? 3 : 4,
                0, 0, 0, 0, new ImmutableMethodReference(PROVIDER, "providers", List.of("Ljava/util/List;"), "Ljava/util/List;")),
            new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, change == Change.PROVIDERS_RESULT_DROPPED ? 5 : 4));
        var store = new ImmutableInstruction22c(Opcode.IPUT_OBJECT, 4, change == Change.PROVIDERS_STORED_ELSEWHERE ? 1 : 0,
            new ImmutableFieldReference("Lp/wfg0;", change == Change.PROVIDERS_BEFORE_ANOTHER_STORE ? "c" : "d", "Ljava/util/List;"));
        List<Instruction> code = new ArrayList<>();
        code.add(new ImmutableInstruction22c(Opcode.IPUT_OBJECT, 3, 0, new ImmutableFieldReference("Lp/wfg0;", "c", "Ljava/util/List;")));
        if (hooked && change != Change.PROVIDERS_AFTER_THE_STORE) code.addAll(hook);
        code.add(store);
        if (hooked && change == Change.PROVIDERS_AFTER_THE_STORE) code.addAll(hook);
        code.add(new ImmutableInstruction10x(Opcode.RETURN_VOID));
        return code;
    }

    /** `invoke-static {v[register]}, PlayerBridge;->onCosmos(Object)V`, the way the patch writes it. */
    ImmutableInstruction35c bridgeHook(int register) {
        return new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 1, register, 0, 0, 0, 0,
            new ImmutableMethodReference(BRIDGE, "onCosmos", List.of(OBJECT), "V"));
    }

    /** `invoke-virtual {v0, v2}, NativeRouter;->initializeScheduling(Scheduler)V`: the router in v0, the scheduler in v2. */
    ImmutableInstruction35c schedule() {
        return new ImmutableInstruction35c(Opcode.INVOKE_VIRTUAL, 2, 0, 2, 0, 0, 0,
            new ImmutableMethodReference(ROUTER, "initializeScheduling",
                List.of("Lcom/spotify/cosmos/cosmosimpl/Scheduler;"), "V"));
    }

    static List<String> trackMenuParameters() {
        var parameters = new ArrayList<String>(List.of("Ljava/lang/String;", "Lp/a2g0;", VerifyExtensionsDex.COLLECTION_TRACK));
        while (parameters.size() < 31) parameters.add("Ljava/lang/Object;");
        return List.copyOf(parameters);
    }

    ImmutableMethod target(String owner, String name, List<String> parameters, String result, int flags) {
        return method(owner, name, parameters, result, flags, 3, List.of(result.equals("V")
            ? new ImmutableInstruction10x(Opcode.RETURN_VOID) : new ImmutableInstruction11x(Opcode.RETURN_OBJECT, 0)));
    }

    ImmutableMethod method(String owner, String name, List<String> parameters, String result, int flags, int registers,
            List<? extends Instruction> code) {
        return new ImmutableMethod(owner, name, parameters.stream().map(p -> new ImmutableMethodParameter(p, Set.of(), null)).toList(),
            result, flags, Set.of(), Set.of(), new ImmutableMethodImplementation(registers, code, List.of(), List.of()));
    }

    ImmutableClassDef definition(String owner, ImmutableMethod method) {
        return new ImmutableClassDef(owner, 1, "Ljava/lang/Object;", List.of(), null, Set.of(), List.of(), List.of(method));
    }
}
