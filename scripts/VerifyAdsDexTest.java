import java.util.*;
import com.android.tools.smali.dexlib2.Opcode;
import com.android.tools.smali.dexlib2.iface.instruction.Instruction;
import com.android.tools.smali.dexlib2.immutable.*;
import com.android.tools.smali.dexlib2.immutable.instruction.*;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableFieldReference;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference;
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableTypeReference;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class VerifyAdsDexTest {
    enum Change { NONE, ARGUMENT, RESULT, GETTER, FILTER, ITERATOR, CALLER, MISSING, DUPLICATE, CAPABILITY }
    enum PlayerChange { NONE, OPCODE, ARGUMENT, RESULT, BRANCH, GETTER, CASE, CAPABILITY, CAPABILITY_ACCESS,
        EMBEDDED_MISSING, EMBEDDED_OWNER, EMBEDDED_LITERAL, EMBEDDED_BRANCH, EMBEDDED_ORIGINAL,
        EMBEDDED_REGISTER, EMBEDDED_ARGUMENT, EMBEDDED_DUPLICATE, EMBEDDED_RETURN, EMBEDDED_PARAM }
    enum PlaybackChange { NONE, VIDEO_MISSING, VIDEO_DUPLICATE, VIDEO_OPCODE, VIDEO_RESULT, VIDEO_CAST, VIDEO_CAST_REGISTER, VIDEO_RETURN, VIDEO_OWNER,
        GETADS_MISSING, GETADS_DUPLICATE, GETADS_RESULT, GETADS_RETURN, STREAM_MISSING, STREAM_BRANCH, STREAM_UNIT,
        STREAM_OWNER, INTERRUPTING_MISSING, INTERRUPTING_DUPLICATE, INTERRUPTING_RETURN,
        INSTREAM_MISSING, INSTREAM_DUPLICATE, INSTREAM_BRANCH, INSTREAM_RETURN, INSTREAM_OWNER }

    @Test void acceptsExpectedHooks() { VerifyAdsDex.verifyHooks(fixture(Change.NONE), true); }

    @Test void rejectsBrokenHooks() {
        for (var change : Change.values()) if (change != Change.NONE) {
            assertThrows(AssertionError.class, () -> VerifyAdsDex.verifyHooks(fixture(change), true), change.name());
        }
    }

    @Test void rejectsHooksWhenPatchIsNotSelected() {
        assertThrows(AssertionError.class, () -> VerifyAdsDex.verifyHooks(fixture(Change.NONE), false));
    }

    @Test void acceptsNoExtensionWhenNotSelected() { VerifyAdsDex.verifyHooks(List.of(), false); }

    @Test void acceptsExpectedPlayerHook() { VerifyAdsDex.verifyPlayerHooks(playerFixture(PlayerChange.NONE), true); }

    @Test void rejectsBrokenPlayerHooks() {
        for (var change : PlayerChange.values()) if (change != PlayerChange.NONE) {
            assertThrows(AssertionError.class, () -> VerifyAdsDex.verifyPlayerHooks(playerFixture(change), true), change.name());
        }
    }

    @Test void rejectsPlayerHookWhenPatchIsNotSelected() {
        assertThrows(AssertionError.class, () -> VerifyAdsDex.verifyPlayerHooks(playerFixture(PlayerChange.NONE), false));
    }

    @Test void rejectsEmbeddedHookWhenPatchIsNotSelected() {
        assertThrows(AssertionError.class, () -> VerifyAdsDex.verifyPlayerHooks(List.of(embeddedFixture(PlayerChange.NONE)), false));
    }

    @Test void acceptsNoPlayerHookWhenNotSelected() { VerifyAdsDex.verifyPlayerHooks(List.of(), false); }

    @Test void acceptsExpectedPlaybackHooks() { VerifyAdsDex.verifyPlaybackHooks(playbackFixture(PlaybackChange.NONE), true); }

    @Test void rejectsBrokenPlaybackHooks() {
        for (var change : PlaybackChange.values()) if (change != PlaybackChange.NONE) {
            assertThrows(AssertionError.class, () -> VerifyAdsDex.verifyPlaybackHooks(playbackFixture(change), true), change.name());
        }
    }

    @Test void rejectsPlaybackHooksWhenPatchIsNotSelected() {
        assertThrows(AssertionError.class, () -> VerifyAdsDex.verifyPlaybackHooks(playbackFixture(PlaybackChange.NONE), false));
    }

    @Test void acceptsNoPlaybackHooksWhenNotSelected() { VerifyAdsDex.verifyPlaybackHooks(List.of(), false); }

    List<ImmutableClassDef> playbackFixture(PlaybackChange change) {
        var classes = new ArrayList<ImmutableClassDef>();
        var video = new ArrayList<Instruction>();
        if (change != PlaybackChange.VIDEO_MISSING) {
            video.add(new ImmutableInstruction35c(change == PlaybackChange.VIDEO_OPCODE ? Opcode.INVOKE_VIRTUAL : Opcode.INVOKE_STATIC,
                    1, 0, 0, 0, 0, 0, new ImmutableMethodReference(VerifyAdsDex.PLAYER_HELPER, "filterVideoAd",
                    List.of("Ljava/lang/Object;"), "Ljava/lang/Object;")));
            video.add(new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, change == PlaybackChange.VIDEO_RESULT ? 1 : 0));
            video.add(new ImmutableInstruction21c(Opcode.CHECK_CAST, change == PlaybackChange.VIDEO_CAST_REGISTER ? 1 : 0,
                    new ImmutableTypeReference(change == PlaybackChange.VIDEO_CAST ? "Ljava/lang/Object;" : "Lp/h2z0;")));
            video.add(new ImmutableInstruction11x(Opcode.RETURN_OBJECT, change == PlaybackChange.VIDEO_RETURN ? 1 : 0));
            if (change == PlaybackChange.VIDEO_DUPLICATE) video.addAll(0, List.of(
                    new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 1, 0, 0, 0, 0, 0,
                            new ImmutableMethodReference(VerifyAdsDex.PLAYER_HELPER, "filterVideoAd",
                                    List.of("Ljava/lang/Object;"), "Ljava/lang/Object;")),
                    new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 0)));
        } else {
            video.add(new ImmutableInstruction11x(Opcode.RETURN_OBJECT, 0));
        }
        classes.add(playbackClass(change == PlaybackChange.VIDEO_OWNER ? "Lp/other;" : "Lp/pu0;", "b",
                List.of("Lp/np0;", "Ljava/util/List;"), "Lp/h2z0;", video));

        var getAds = new ArrayList<Instruction>();
        if (change != PlaybackChange.GETADS_MISSING) {
            int pairs = change == PlaybackChange.GETADS_DUPLICATE ? 3 : 2;
            for (int pair = 0; pair < pairs; pair++) {
                boolean last = pair == pairs - 1;
                getAds.add(new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 1, 0, 0, 0, 0, 0,
                        new ImmutableMethodReference(VerifyAdsDex.PLAYER_HELPER, "filterGetAds",
                                List.of("Ljava/lang/Object;"), "Ljava/lang/Object;")));
                getAds.add(new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT,
                        change == PlaybackChange.GETADS_RESULT && last ? 1 : 0));
                getAds.add(new ImmutableInstruction11x(Opcode.RETURN_OBJECT,
                        change == PlaybackChange.GETADS_RETURN && last ? 1 : 0));
            }
        }
        classes.add(playbackClass("Lp/ux0;", "c", List.of("Lp/ux0;", "Ljava/util/Map;", "Lp/zbo;"),
                "Ljava/lang/Object;", getAds));

        if (change != PlaybackChange.STREAM_MISSING) {
            classes.add(playbackClass(change == PlaybackChange.STREAM_OWNER ? "Lp/other;" : "Lp/iee1;", "collect",
                    List.of("Lp/ep50;", "Lp/wbo;"), "Ljava/lang/Object;",
                    gateCode(change == PlaybackChange.STREAM_BRANCH, change == PlaybackChange.STREAM_UNIT)));
        }
        if (change != PlaybackChange.INTERRUPTING_MISSING) {
            var code = gateCode(false, false);
            if (change == PlaybackChange.INTERRUPTING_RETURN) {
                code.set(4, new ImmutableInstruction11x(Opcode.RETURN_OBJECT, 1));
            }
            classes.add(playbackClass("Lp/fhc0;", "f", List.of("Lp/wgc0;", "Lp/wbo;"), "Ljava/lang/Object;", code));
            if (change == PlaybackChange.INTERRUPTING_DUPLICATE) {
                classes.add(playbackClass("Lp/fhc0;", "g", List.of("Lp/wgc0;", "Lp/wbo;"),
                        "Ljava/lang/Object;", gateCode(false, false)));
            }
        }
        if (change != PlaybackChange.INSTREAM_MISSING) {
            classes.add(playbackVoidClass(change == PlaybackChange.INSTREAM_OWNER ? "Lp/other;" : "Lp/aq0;", "start",
                    voidGateCode(change == PlaybackChange.INSTREAM_BRANCH, change == PlaybackChange.INSTREAM_RETURN)));
            if (change == PlaybackChange.INSTREAM_DUPLICATE) {
                classes.add(playbackVoidClass("Lp/aq0;", "stop", voidGateCode(false, false)));
            }
        }
        return classes;
    }

    List<Instruction> voidGateCode(boolean wrongBranch, boolean badReturn) {
        return new ArrayList<>(List.of(
                new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 0, 0, 0, 0, 0, 0,
                        new ImmutableMethodReference(VerifyAdsDex.PLAYER_HELPER, "hidePlaybackAds", List.of(), "Z")),
                new ImmutableInstruction11x(Opcode.MOVE_RESULT, 0),
                new ImmutableInstruction21t(Opcode.IF_EQZ, 0, wrongBranch ? 4 : 3),
                new ImmutableInstruction10x(badReturn ? Opcode.NOP : Opcode.RETURN_VOID)));
    }

    ImmutableClassDef playbackVoidClass(String owner, String name, List<Instruction> code) {
        var method = new ImmutableMethod(owner, name, List.of(), "V", 9, Set.of(), Set.of(),
                new ImmutableMethodImplementation(1, code, List.of(), List.of()));
        return new ImmutableClassDef(owner, 1, "Ljava/lang/Object;", List.of(), null, Set.of(), List.of(), List.of(method));
    }

    List<Instruction> gateCode(boolean wrongBranch, boolean wrongUnit) {
        return new ArrayList<>(List.of(
                new ImmutableInstruction35c(Opcode.INVOKE_STATIC, 0, 0, 0, 0, 0, 0,
                        new ImmutableMethodReference(VerifyAdsDex.PLAYER_HELPER, "hidePlaybackAds", List.of(), "Z")),
                new ImmutableInstruction11x(Opcode.MOVE_RESULT, 0),
                new ImmutableInstruction21t(Opcode.IF_EQZ, 0, wrongBranch ? 4 : 5),
                new ImmutableInstruction21c(Opcode.SGET_OBJECT, 0, new ImmutableFieldReference("Lp/n5o1;",
                        wrongUnit ? "b" : "a", "Lp/n5o1;")),
                new ImmutableInstruction11x(Opcode.RETURN_OBJECT, 0),
                new ImmutableInstruction10x(Opcode.NOP)));
    }

    ImmutableClassDef playbackClass(String owner, String name, List<String> parameters, String result, List<Instruction> code) {
        var params = new ArrayList<ImmutableMethodParameter>();
        for (var parameter : parameters) params.add(new ImmutableMethodParameter(parameter, Set.of(), null));
        var method = new ImmutableMethod(owner, name, params, result, 9, Set.of(), Set.of(),
                new ImmutableMethodImplementation(4, code, List.of(), List.of()));
        return new ImmutableClassDef(owner, 1, "Ljava/lang/Object;", List.of(), null, Set.of(), List.of(), List.of(method));
    }

    List<ImmutableClassDef> playerFixture(PlayerChange change) {
        var code = List.<Instruction>of(
                new ImmutableInstruction22c(Opcode.IGET, 4, 0, new ImmutableFieldReference(
                        "Lcom/spotify/scrollsita/v1/Section;", change == PlayerChange.GETTER ? "c" : "b", "I")),
                new ImmutableInstruction21s(Opcode.CONST_16, 5, change == PlayerChange.CASE ? 31 : 30),
                new ImmutableInstruction3rc(change == PlayerChange.OPCODE ? Opcode.INVOKE_VIRTUAL_RANGE : Opcode.INVOKE_STATIC_RANGE,
                        change == PlayerChange.ARGUMENT ? 6 : 4, 1,
                        new ImmutableMethodReference(VerifyAdsDex.PLAYER_HELPER, "showImageBrandAdSection", List.of("I"), "I")),
                new ImmutableInstruction11x(Opcode.MOVE_RESULT, change == PlayerChange.RESULT ? 6 : 4),
                new ImmutableInstruction22t(change == PlayerChange.BRANCH ? Opcode.IF_EQ : Opcode.IF_NE, 4, 5, 2),
                new ImmutableInstruction11x(Opcode.RETURN_OBJECT, 4));
        var caller = new ImmutableMethod(VerifyAdsDex.IMAGE_AD_CALLER, "invoke",
                List.of(new ImmutableMethodParameter("Ljava/lang/Object;", Set.of(), null)),
                "Ljava/lang/Object;", 1, Set.of(), Set.of(),
                new ImmutableMethodImplementation(7, code, List.of(), List.of()));
        var capabilityMethod = new ImmutableMethod(VerifyAdsDex.INSTALLED, "hidePlayerAdCards", List.of(), "Z",
                change == PlayerChange.CAPABILITY_ACCESS ? 1 : 9, Set.of(), Set.of(),
                new ImmutableMethodImplementation(1, List.of(
                        new ImmutableInstruction11n(Opcode.CONST_4, 0, change == PlayerChange.CAPABILITY ? 0 : 1),
                        new ImmutableInstruction11x(Opcode.RETURN, 0)), List.of(), List.of()));
        var capability = new ImmutableClassDef(VerifyAdsDex.INSTALLED, 1, "Ljava/lang/Object;", List.of(), null,
                Set.of(), List.of(), List.of(capabilityMethod));
        var classes = new ArrayList<>(List.of(new ImmutableClassDef(VerifyAdsDex.IMAGE_AD_CALLER, 1, "Ljava/lang/Object;", List.of(), null,
                Set.of(), List.of(), List.of(caller)), capability));
        if (change != PlayerChange.EMBEDDED_MISSING) classes.add(embeddedFixture(change));
        if (change == PlayerChange.EMBEDDED_DUPLICATE) classes.add(embeddedFixture(change));
        return classes;
    }

    ImmutableClassDef embeddedFixture(PlayerChange change) {
        String owner = change == PlayerChange.EMBEDDED_OWNER ? "Lp/other;" : VerifyAdsDex.EMBEDDED_AD_OWNER;
        int guard = change == PlayerChange.EMBEDDED_PARAM ? 4 : 0;
        var code = List.<Instruction>of(
                new ImmutableInstruction35c(Opcode.INVOKE_STATIC, change == PlayerChange.EMBEDDED_ARGUMENT ? 1 : 0, 0, 0, 0, 0, 0,
                        new ImmutableMethodReference(VerifyAdsDex.PLAYER_HELPER, "showEmbeddedAd", List.of(), "Z")),
                new ImmutableInstruction11x(Opcode.MOVE_RESULT, change == PlayerChange.EMBEDDED_REGISTER ? 1 : guard),
                new ImmutableInstruction21t(Opcode.IF_NEZ, guard, change == PlayerChange.EMBEDDED_BRANCH ? 3 : 4),
                new ImmutableInstruction11n(Opcode.CONST_4, guard, change == PlayerChange.EMBEDDED_LITERAL ? 1 : 0),
                new ImmutableInstruction11x(change == PlayerChange.EMBEDDED_RETURN ? Opcode.RETURN_OBJECT : Opcode.RETURN, guard),
                new ImmutableInstruction22c(Opcode.IGET_OBJECT, guard, 4, new ImmutableFieldReference(VerifyAdsDex.EMBEDDED_AD_OWNER,
                        change == PlayerChange.EMBEDDED_ORIGINAL ? "c" : "b", "Ljava/lang/Object;")),
                new ImmutableInstruction11n(Opcode.CONST_4, 0, 0),
                new ImmutableInstruction11x(Opcode.RETURN, 0));
        var method = new ImmutableMethod(owner, VerifyAdsDex.EMBEDDED_AD_METHOD,
                List.of(new ImmutableMethodParameter("Lcom/spotify/player/model/ContextTrack;", Set.of(), null)),
                "Z", 1, Set.of(), Set.of(), new ImmutableMethodImplementation(6, code, List.of(), List.of()));
        return new ImmutableClassDef(owner, 1, "Ljava/lang/Object;", List.of(), null, Set.of(), List.of(), List.of(method));
    }

    List<ImmutableClassDef> fixture(Change change) {
        var classes = new ArrayList<ImmutableClassDef>();
        for (var owner : List.of("Lp/wt90;", "Lp/w2s;", VerifyAdsDex.BROWSE_CALLER)) {
            if (change == Change.MISSING && owner.equals("Lp/wt90;")) continue;
            boolean browse = owner.equals(VerifyAdsDex.BROWSE_CALLER);
            String structure = browse ? "Lcom/spotify/browsita/v1/resolved/BrowseStructure;"
                    : "Lcom/spotify/casita/v1/resolved/HomeStructure;";
            var code = new ArrayList<Instruction>(List.of(
                new ImmutableInstruction22c(Opcode.IGET_OBJECT, 4, 0,
                    new ImmutableFieldReference(structure, change == Change.GETTER ? "b" : "a", "Lp/ebc0;")),
                new ImmutableInstruction3rc(Opcode.INVOKE_STATIC_RANGE, change == Change.ARGUMENT ? 5 : 4, 1,
                    new ImmutableMethodReference(VerifyAdsDex.HELPER, change == Change.FILTER ? "filter" : browse ? "browse" : "home",
                        List.of("Ljava/util/List;"), "Ljava/util/List;")),
                new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, change == Change.RESULT ? 5 : 4),
                new ImmutableInstruction10x(Opcode.NOP), new ImmutableInstruction10x(Opcode.NOP)));
            code.add(new ImmutableInstruction35c(Opcode.INVOKE_INTERFACE, 1, change == Change.ITERATOR ? 5 : 4, 0, 0, 0, 0,
                    new ImmutableMethodReference("Ljava/lang/Iterable;", "iterator", List.of(), "Ljava/util/Iterator;")));
            code.add(new ImmutableInstruction11x(Opcode.MOVE_RESULT_OBJECT, 4));
            code.add(new ImmutableInstruction11x(Opcode.RETURN_OBJECT, 4));
            String actualOwner = change == Change.CALLER && owner.equals("Lp/wt90;") ? "Ltest/Other;" : owner;
            var definition = definition(actualOwner, VerifyAdsDex.CALLERS.get(owner), "Ljava/lang/Object;", code);
            classes.add(definition);
            if (change == Change.DUPLICATE && owner.equals("Lp/wt90;")) classes.add(definition);
        }
        classes.add(definition(VerifyAdsDex.INSTALLED, "hideBrandAds", "Z", List.of(
                new ImmutableInstruction11n(Opcode.CONST_4, 0, change == Change.CAPABILITY ? 0 : 1),
                new ImmutableInstruction11x(Opcode.RETURN, 0))));
        return classes;
    }

    ImmutableClassDef definition(String owner, String name, String result, List<? extends Instruction> code) {
        var method = new ImmutableMethod(owner, name, List.of(), result, 9, Set.of(), Set.of(),
                new ImmutableMethodImplementation(7, code, List.of(), List.of()));
        return new ImmutableClassDef(owner, 1, "Ljava/lang/Object;", List.of(), null, Set.of(), List.of(), List.of(method));
    }
}
