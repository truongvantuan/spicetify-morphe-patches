import java.io.File;
import java.nio.ByteBuffer;
import java.util.*;
import java.util.zip.ZipFile;
import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;
import com.android.tools.smali.dexlib2.iface.reference.MethodReference;
import com.android.tools.smali.dexlib2.writer.io.MemoryDataStore;
import com.android.tools.smali.dexlib2.writer.pool.DexPool;

class VerifyAdsDex {
    static final String HELPER = "Lapp/spicetify/extension/spotify/ads/BrandAds;";
    static final String PLAYER_HELPER = "Lapp/spicetify/extension/spotify/ads/PlayerAdCards;";
    static final String INSTALLED = "Lapp/spicetify/extension/spotify/settings/InstalledPatches;";
    static final Map<String, String> CALLERS = Map.of("Lp/wt90;", "invoke", "Lp/w2s;", "o", "Lp/ad81;", "a");
    static final String BROWSE_CALLER = "Lp/ad81;";
    static final String IMAGE_AD_CALLER = "Lp/lqi1;";
    static final String EMBEDDED_AD_OWNER = "Lp/zdw;";
    static final String EMBEDDED_AD_METHOD = "i";
    static final List<String> MODELS = List.of("Lp/ebc0;",
            "Lcom/spotify/casita/v1/resolved/Section;", "Lcom/spotify/browsita/v1/resolved/Section;",
            "Lcom/spotify/casita/v1/resolved/HomeStructure;", "Lcom/spotify/browsita/v1/resolved/BrowseStructure;");
    static final List<String> PLAYER_MODELS = List.of("Lcom/spotify/scrollsita/v1/Section;", "Lp/lgt0;", "Lp/fsw;", "Lp/fni;", "Lp/ggf1;");
    static final Set<String> PLAYBACK_REF = Set.of("filterVideoAd", "filterGetAds", "hidePlaybackAds");

    static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    static Map<String, ClassDef> load(String path) throws Exception {
        var classes = new HashMap<String, ClassDef>();
        var dex = DexFileFactory.loadDexContainer(new File(path), Opcodes.forApi(35));
        for (var entry : dex.getDexEntryNames()) for (var cls : dex.getEntry(entry).getDexFile().getClasses()) {
            require(classes.put(cls.getType(), cls) == null, "Duplicate class: " + cls.getType());
        }
        return classes;
    }

    static byte[] canonical(ClassDef definition) throws Exception {
        require(definition != null, "Missing expected class");
        var pool = new DexPool(Opcodes.forApi(35));
        pool.internClass(definition);
        var output = new MemoryDataStore();
        try {
            pool.writeTo(output);
            return output.getData();
        } finally {
            output.close();
        }
    }

    static String reference(Instruction instruction) {
        return instruction instanceof ReferenceInstruction ref ? ref.getReference().toString() : "";
    }

    static void verifyHooks(Collection<? extends ClassDef> classes, boolean enabled) {
        var seen = new HashSet<String>();
        int capabilities = 0;
        for (var cls : classes) for (var method : cls.getMethods()) {
            if (method.getImplementation() == null) continue;
            var code = new ArrayList<Instruction>();
            method.getImplementation().getInstructions().forEach(code::add);
            if (cls.getType().equals(INSTALLED) && method.getName().equals("hideBrandAds")) {
                capabilities++;
                require(method.getParameterTypes().isEmpty() && method.getReturnType().equals("Z")
                        && AccessFlags.PUBLIC.isSet(method.getAccessFlags()) && AccessFlags.STATIC.isSet(method.getAccessFlags())
                        && code.size() == 2 && code.get(0).getOpcode() == Opcode.CONST_4
                        && ((NarrowLiteralInstruction) code.get(0)).getNarrowLiteral() == (enabled ? 1 : 0)
                        && code.get(1).getOpcode() == Opcode.RETURN
                        && ((OneRegisterInstruction) code.get(0)).getRegisterA() == ((OneRegisterInstruction) code.get(1)).getRegisterA(),
                        "Brand-ad capability differs from patch selection");
            }
            for (int index = 0; index < code.size(); index++) {
                if (!(code.get(index) instanceof ReferenceInstruction ref)
                        || !(ref.getReference() instanceof MethodReference target)
                        || !target.getDefiningClass().equals(HELPER) || cls.getType().equals(HELPER)) continue;
                require(enabled && method.getName().equals(CALLERS.get(cls.getType())) && seen.add(cls.getType()),
                        "Unexpected or duplicate brand-ad caller");
                boolean browse = cls.getType().equals(BROWSE_CALLER);
                String field = browse ? "Lcom/spotify/browsita/v1/resolved/BrowseStructure;->a:Lp/ebc0;"
                        : "Lcom/spotify/casita/v1/resolved/HomeStructure;->a:Lp/ebc0;";
                require(index >= 1 && index + 1 < code.size()
                        && code.get(index - 1).getOpcode() == Opcode.IGET_OBJECT
                        && reference(code.get(index - 1)).equals(field),
                        "Brand-ad hook must follow the native section field");
                int register = ((OneRegisterInstruction) code.get(index - 1)).getRegisterA();
                require(target.getName().equals(browse ? "browse" : "home")
                        && target.getParameterTypes().equals(List.of("Ljava/util/List;"))
                        && target.getReturnType().equals("Ljava/util/List;")
                        && code.get(index).getOpcode() == Opcode.INVOKE_STATIC_RANGE
                        && code.get(index) instanceof RegisterRangeInstruction call
                        && call.getRegisterCount() == 1 && call.getStartRegister() == register
                        && code.get(index + 1).getOpcode() == Opcode.MOVE_RESULT_OBJECT
                        && ((OneRegisterInstruction) code.get(index + 1)).getRegisterA() == register,
                        "Brand-ad hook must preserve the section list register and filter type");
                int iterator = index + 4;
                require(iterator < code.size() && code.get(iterator).getOpcode() == Opcode.INVOKE_INTERFACE
                        && reference(code.get(iterator)).equals("Ljava/lang/Iterable;->iterator()Ljava/util/Iterator;")
                        && code.get(iterator) instanceof FiveRegisterInstruction call
                        && call.getRegisterCount() == 1 && call.getRegisterC() == register,
                        "Filtered list must reach the native iterator");
            }
        }
        require(seen.equals(enabled ? CALLERS.keySet() : Set.of()), "Missing brand-ad hooks");
        require(enabled ? capabilities == 1 : capabilities <= 1, "Missing or duplicate brand-ad capability");
    }

    static void verifyPlayerHooks(Collection<? extends ClassDef> classes, boolean enabled) {
        int hooks = 0;
        int embeddedHooks = 0;
        int capabilities = 0;
        for (var cls : classes) for (var method : cls.getMethods()) {
            if (method.getImplementation() == null) continue;
            var code = new ArrayList<Instruction>();
            method.getImplementation().getInstructions().forEach(code::add);
            if (cls.getType().equals(INSTALLED) && method.getName().equals("hidePlayerAdCards")) {
                capabilities++;
                require(method.getParameterTypes().isEmpty() && method.getReturnType().equals("Z")
                        && AccessFlags.PUBLIC.isSet(method.getAccessFlags()) && AccessFlags.STATIC.isSet(method.getAccessFlags())
                        && code.size() == 2 && code.get(0).getOpcode() == Opcode.CONST_4
                        && ((NarrowLiteralInstruction) code.get(0)).getNarrowLiteral() == (enabled ? 1 : 0)
                        && code.get(1).getOpcode() == Opcode.RETURN
                        && ((OneRegisterInstruction) code.get(0)).getRegisterA() == ((OneRegisterInstruction) code.get(1)).getRegisterA(),
                        "Player-ad capability differs from patch selection");
            }
            for (int index = 0; index < code.size(); index++) {
                if (!(code.get(index) instanceof ReferenceInstruction ref)
                        || !(ref.getReference() instanceof MethodReference target)
                        || !target.getDefiningClass().equals(PLAYER_HELPER) || cls.getType().equals(PLAYER_HELPER)) continue;
                if (target.getName().equals("showEmbeddedAd")) {
                    embeddedHooks++;
                    require(enabled && isEmbeddedAdGuard(cls, method, code, index), "Embedded-ad hook must guard the Now Playing embedded-ad predicate");
                    continue;
                }
                if (PLAYBACK_REF.contains(target.getName())) continue;
                hooks++;
                require(enabled && cls.getType().equals(IMAGE_AD_CALLER) && method.getName().equals("invoke")
                        && method.getParameterTypes().equals(List.of("Ljava/lang/Object;"))
                        && reference(code.get(index)).equals(PLAYER_HELPER + "->showImageBrandAdSection(I)I")
                        && index >= 2 && index + 2 < code.size()
                        && code.get(index - 2).getOpcode() == Opcode.IGET
                        && reference(code.get(index - 2)).equals("Lcom/spotify/scrollsita/v1/Section;->b:I")
                        && code.get(index - 1).getOpcode() == Opcode.CONST_16
                        && ((NarrowLiteralInstruction) code.get(index - 1)).getNarrowLiteral() == 30
                        && code.get(index).getOpcode() == Opcode.INVOKE_STATIC_RANGE
                        && code.get(index) instanceof RegisterRangeInstruction call
                        && call.getRegisterCount() == 1
                        && call.getStartRegister() == ((OneRegisterInstruction) code.get(index - 2)).getRegisterA()
                        && code.get(index + 1).getOpcode() == Opcode.MOVE_RESULT
                        && ((OneRegisterInstruction) code.get(index + 1)).getRegisterA() == call.getStartRegister()
                        && code.get(index + 2).getOpcode() == Opcode.IF_NE
                        && code.get(index + 2) instanceof TwoRegisterInstruction branch
                        && branch.getRegisterA() == call.getStartRegister()
                        && branch.getRegisterB() == ((OneRegisterInstruction) code.get(index - 1)).getRegisterA(),
                        "Player-ad hook must feed the image-brand-ad section case branch");
            }
        }
        require(hooks == (enabled ? 1 : 0), "Missing or duplicate player-ad hook");
        require(embeddedHooks == (enabled ? 1 : 0), "Missing or duplicate embedded-ad hook");
        require(enabled ? capabilities == 1 : capabilities <= 1, "Missing or duplicate player-ad capability");
    }

    static void verifyPlaybackHooks(Collection<? extends ClassDef> classes, boolean enabled) {
        int videoHooks = 0;
        int getAdsHooks = 0;
        int streamHooks = 0;
        int interruptingHooks = 0;
        int inStreamHooks = 0;
        for (var cls : classes) for (var method : cls.getMethods()) {
            if (method.getImplementation() == null) continue;
            var code = new ArrayList<Instruction>();
            method.getImplementation().getInstructions().forEach(code::add);
            for (int index = 0; index < code.size(); index++) {
                if (!(code.get(index) instanceof ReferenceInstruction ref)
                        || !(ref.getReference() instanceof MethodReference target)
                        || !target.getDefiningClass().equals(PLAYER_HELPER) || cls.getType().equals(PLAYER_HELPER)
                        || !PLAYBACK_REF.contains(target.getName())) continue;
                switch (target.getName()) {
                    case "filterVideoAd" -> {
                        videoHooks++;
                        require(enabled && isVideoAdHook(cls, method, code, index),
                                "Video-ad hook must drop the selected video format before return");
                    }
                    case "filterGetAds" -> {
                        getAdsHooks++;
                        require(enabled && isGetAdsHook(cls, method, code, index),
                                "GetAds hook must wrap every completed ad-list return");
                    }
                    case "hidePlaybackAds" -> {
                        if (cls.getType().equals("Lp/iee1;") && method.getName().equals("collect")) streamHooks++;
                        else if (cls.getType().equals("Lp/fhc0;") && method.getName().equals("f")) interruptingHooks++;
                        else if (cls.getType().equals("Lp/aq0;") && method.getName().equals("start")) inStreamHooks++;
                        else throw new AssertionError("Playback ad gate is in an unexpected method");
                        require(enabled && isPlaybackGate(cls, method, code, index),
                                "Playback ad gate must complete early when hidden");
                    }
                    default -> throw new AssertionError("Unexpected playback-ad helper: " + target.getName());
                }
            }
        }
        require(videoHooks == (enabled ? 1 : 0), "Missing or duplicate video-ad hook");
        require(getAdsHooks == (enabled ? 2 : 0), "Missing or duplicate GetAds hooks");
        require(streamHooks == (enabled ? 1 : 0), "Missing or duplicate ad-stream hook");
        require(interruptingHooks == (enabled ? 1 : 0), "Missing or duplicate interrupting-ad hook");
        require(inStreamHooks == (enabled ? 1 : 0), "Missing or duplicate InStream ad-subscription hook");
    }

    static boolean isVideoAdHook(ClassDef cls, Method method, List<Instruction> code, int index) {
        if (!cls.getType().equals("Lp/pu0;") || !method.getName().equals("b")
                || !method.getParameterTypes().equals(List.of("Lp/np0;", "Ljava/util/List;"))
                || !method.getReturnType().equals("Lp/h2z0;") || index != code.size() - 4
                || !reference(code.get(index)).equals(PLAYER_HELPER + "->filterVideoAd(Ljava/lang/Object;)Ljava/lang/Object;")) return false;
        return isForwardedResult(code, index, "Lp/h2z0;");
    }

    static boolean isGetAdsHook(ClassDef cls, Method method, List<Instruction> code, int index) {
        if (!cls.getType().equals("Lp/ux0;") || !method.getName().equals("c")
                || !method.getParameterTypes().equals(List.of("Lp/ux0;", "Ljava/util/Map;", "Lp/zbo;"))
                || !method.getReturnType().equals("Ljava/lang/Object;")
                || index + 2 >= code.size()
                || !reference(code.get(index)).equals(PLAYER_HELPER + "->filterGetAds(Ljava/lang/Object;)Ljava/lang/Object;")) return false;
        return isForwardedResult(code, index);
    }

    /** invoke-static {vR}, helper(Object)Object; move-result-object vR; [check-cast vR, T;] return-object vR */
    static boolean isForwardedResult(List<Instruction> code, int index) {
        return isForwardedResult(code, index, null);
    }

    static boolean isForwardedResult(List<Instruction> code, int index, String castType) {
        if (code.get(index).getOpcode() != Opcode.INVOKE_STATIC
                || !(code.get(index) instanceof FiveRegisterInstruction call) || call.getRegisterCount() != 1) return false;
        int register = call.getRegisterC();
        int next = index + 1;
        if (next >= code.size() || code.get(next).getOpcode() != Opcode.MOVE_RESULT_OBJECT
                || ((OneRegisterInstruction) code.get(next)).getRegisterA() != register) return false;
        if (castType != null) {
            next++;
            if (next >= code.size() || code.get(next).getOpcode() != Opcode.CHECK_CAST
                    || ((OneRegisterInstruction) code.get(next)).getRegisterA() != register
                    || !reference(code.get(next)).equals(castType)) return false;
        }
        next++;
        return next < code.size() && code.get(next).getOpcode() == Opcode.RETURN_OBJECT
                && ((OneRegisterInstruction) code.get(next)).getRegisterA() == register;
    }

    static boolean isPlaybackGate(ClassDef cls, Method method, List<Instruction> code, int index) {
        boolean stream = cls.getType().equals("Lp/iee1;") && method.getName().equals("collect")
                && method.getParameterTypes().equals(List.of("Lp/ep50;", "Lp/wbo;"));
        boolean interrupting = cls.getType().equals("Lp/fhc0;") && method.getName().equals("f")
                && method.getParameterTypes().equals(List.of("Lp/wgc0;", "Lp/wbo;"));
        boolean inStream = cls.getType().equals("Lp/aq0;") && method.getName().equals("start")
                && method.getParameterTypes().isEmpty();
        if (inStream) {
            if (!method.getReturnType().equals("V") || index != 0 || code.size() < 4) return false;
            if (!isPlaybackGatePrefix(code)) return false;
            return !(code.get(2) instanceof OffsetInstruction branch)
                    || (branch.getCodeOffset() == 3 && code.get(3).getOpcode() == Opcode.RETURN_VOID);
        }
        if ((!stream && !interrupting) || !method.getReturnType().equals("Ljava/lang/Object;")
                || index != 0 || code.size() < 5) return false;
        if (!isPlaybackGatePrefix(code)) return false;
        if (!(code.get(2) instanceof OffsetInstruction branch) || branch.getCodeOffset() != 5) return false;
        if (code.get(3).getOpcode() != Opcode.SGET_OBJECT
                || ((OneRegisterInstruction) code.get(3)).getRegisterA() != 0
                || !reference(code.get(3)).equals("Lp/n5o1;->a:Lp/n5o1;")
                || code.get(4).getOpcode() != Opcode.RETURN_OBJECT
                || ((OneRegisterInstruction) code.get(4)).getRegisterA() != 0) return false;
        return true;
    }

    static boolean isPlaybackGatePrefix(List<Instruction> code) {
        return code.get(0).getOpcode() == Opcode.INVOKE_STATIC
                && code.get(0) instanceof FiveRegisterInstruction call && call.getRegisterCount() == 0
                && reference(code.get(0)).equals(PLAYER_HELPER + "->hidePlaybackAds()Z")
                && code.get(1).getOpcode() == Opcode.MOVE_RESULT
                && ((OneRegisterInstruction) code.get(1)).getRegisterA() == 0
                && code.get(2).getOpcode() == Opcode.IF_EQZ
                && ((OneRegisterInstruction) code.get(2)).getRegisterA() == 0;
    }

    static List<Instruction> codeOf(ClassDef definition, String name, List<String> parameters) {
        require(definition != null, "Missing method owner for " + name);
        for (var method : definition.getMethods()) {
            if (method.getName().equals(name) && method.getParameterTypes().equals(parameters)
                    && method.getImplementation() != null) {
                var code = new ArrayList<Instruction>();
                method.getImplementation().getInstructions().forEach(code::add);
                return code;
            }
        }
        throw new AssertionError("Missing method " + name + parameters);
    }

    static List<Instruction> withoutHookPairs(List<Instruction> code, String helperName) {
        var out = new ArrayList<Instruction>();
        for (int index = 0; index < code.size(); index++) {
            var instruction = code.get(index);
            if (instruction instanceof ReferenceInstruction ref && ref.getReference() instanceof MethodReference target
                    && target.getDefiningClass().equals(PLAYER_HELPER) && target.getName().equals(helperName)) {
                require(index + 1 < code.size() && code.get(index + 1).getOpcode() == Opcode.MOVE_RESULT_OBJECT,
                        "Ad hook is not followed by its result move");
                index++;
                if (helperName.equals("filterVideoAd")) {
                    require(index + 1 < code.size()
                            && code.get(index + 1).getOpcode() == Opcode.CHECK_CAST
                            && reference(code.get(index + 1)).equals("Lp/h2z0;"),
                            "Video-ad hook is not followed by its return-type cast");
                    index++;
                }
                continue;
            }
            out.add(instruction);
        }
        return out;
    }

    /** Body comparison ignores branch offsets and alignment nops added after an inserted hook pair. */
    static List<String> bodyDescribe(Iterable<? extends Instruction> instructions) {
        var lines = new ArrayList<String>();
        for (var instruction : instructions) {
            if (instruction.getOpcode() == Opcode.NOP) continue;
            lines.add(describe(List.of(instruction)).get(0).replaceAll(" offset=-?\\d+", ""));
        }
        return lines;
    }

    static void verifyPlaybackBodies(Map<String, ClassDef> stock, Map<String, ClassDef> patched, boolean enabled) {
        var pu0 = List.of("Lp/np0;", "Ljava/util/List;");
        require(bodyDescribe(withoutHookPairs(codeOf(patched.get("Lp/pu0;"), "b", pu0), "filterVideoAd"))
                        .equals(bodyDescribe(codeOf(stock.get("Lp/pu0;"), "b", pu0))),
                "Video-ad format selector body changed");
        var ux0 = List.of("Lp/ux0;", "Ljava/util/Map;", "Lp/zbo;");
        require(bodyDescribe(withoutHookPairs(codeOf(patched.get("Lp/ux0;"), "c", ux0), "filterGetAds"))
                        .equals(bodyDescribe(codeOf(stock.get("Lp/ux0;"), "c", ux0))),
                "GetAds fetch body changed");
        var stream = List.of("Lp/ep50;", "Lp/wbo;");
        var streamPatched = codeOf(patched.get("Lp/iee1;"), "collect", stream);
        var streamExpected = disabledOrTail(streamPatched, enabled, 5);
        require(bodyDescribe(streamExpected).equals(bodyDescribe(codeOf(stock.get("Lp/iee1;"), "collect", stream))),
                "Ad stream collector body changed");
        var interrupting = List.of("Lp/wgc0;", "Lp/wbo;");
        var interruptingPatched = codeOf(patched.get("Lp/fhc0;"), "f", interrupting);
        var interruptingExpected = disabledOrTail(interruptingPatched, enabled, 5);
        require(bodyDescribe(interruptingExpected).equals(bodyDescribe(codeOf(stock.get("Lp/fhc0;"), "f", interrupting))),
                "Interrupting-ad handler body changed");
        var inStreamPatched = codeOf(patched.get("Lp/aq0;"), "start", List.of());
        var inStreamExpected = disabledOrTail(inStreamPatched, enabled, 4);
        require(bodyDescribe(inStreamExpected).equals(bodyDescribe(codeOf(stock.get("Lp/aq0;"), "start", List.of()))),
                "InStream ad subscription body changed");
    }

    static List<Instruction> disabledOrTail(List<Instruction> code, boolean enabled, int prefix) {
        return enabled ? code.subList(prefix, code.size()) : code;
    }

    static boolean isEmbeddedAdGuard(ClassDef cls, Method method, List<Instruction> code, int index) {
        if (!cls.getType().equals(EMBEDDED_AD_OWNER) || !method.getName().equals(EMBEDDED_AD_METHOD)
                || !method.getReturnType().equals("Z")
                || !method.getParameterTypes().equals(List.of("Lcom/spotify/player/model/ContextTrack;"))
                || index != 0 || code.size() < 6) return false;
        if (code.get(0).getOpcode() != Opcode.INVOKE_STATIC || ((FiveRegisterInstruction) code.get(0)).getRegisterCount() != 0
                || !reference(code.get(0)).equals(PLAYER_HELPER + "->showEmbeddedAd()Z")) return false;
        if (code.get(1).getOpcode() != Opcode.MOVE_RESULT || code.get(2).getOpcode() != Opcode.IF_NEZ
                || code.get(3).getOpcode() != Opcode.CONST_4 || code.get(4).getOpcode() != Opcode.RETURN) return false;
        int register = ((OneRegisterInstruction) code.get(1)).getRegisterA();
        for (int i = 2; i <= 4; i++) if (((OneRegisterInstruction) code.get(i)).getRegisterA() != register) return false;
        if (((NarrowLiteralInstruction) code.get(3)).getNarrowLiteral() != 0) return false;
        int guardUnits = 0;
        for (int i = 2; i < 5; i++) guardUnits += code.get(i).getCodeUnits();
        int parameters = AccessFlags.STATIC.isSet(method.getAccessFlags()) ? 0 : 1;
        for (var type : method.getParameterTypes()) parameters += type.equals("J") || type.equals("D") ? 2 : 1;
        return register < method.getImplementation().getRegisterCount() - parameters
                && ((OffsetInstruction) code.get(2)).getCodeOffset() == guardUnits
                && code.get(5).getOpcode() == Opcode.IGET_OBJECT
                && reference(code.get(5)).equals(EMBEDDED_AD_OWNER + "->b:Ljava/lang/Object;");
    }

    static Method embeddedAdPredicate(ClassDef definition) {
        require(definition != null, "Missing " + EMBEDDED_AD_OWNER);
        for (var method : definition.getMethods()) {
            if (method.getName().equals(EMBEDDED_AD_METHOD) && method.getReturnType().equals("Z")
                    && method.getParameterTypes().equals(List.of("Lcom/spotify/player/model/ContextTrack;"))) return method;
        }
        throw new AssertionError("Missing embedded-ad predicate");
    }

    static List<String> describe(Iterable<? extends Instruction> instructions) {
        var lines = new ArrayList<String>();
        for (var instruction : instructions) {
            var line = new StringBuilder(instruction.getOpcode().name);
            if (instruction instanceof OneRegisterInstruction i) line.append(" a=").append(i.getRegisterA());
            if (instruction instanceof TwoRegisterInstruction i) line.append(" b=").append(i.getRegisterB());
            if (instruction instanceof ThreeRegisterInstruction i) line.append(" c=").append(i.getRegisterC());
            if (instruction instanceof FiveRegisterInstruction i) line.append(" regs=").append(List.of(i.getRegisterCount(),
                    i.getRegisterC(), i.getRegisterD(), i.getRegisterE(), i.getRegisterF(), i.getRegisterG()));
            if (instruction instanceof RegisterRangeInstruction i) line.append(" range=").append(i.getStartRegister()).append('+').append(i.getRegisterCount());
            if (instruction instanceof WideLiteralInstruction i) line.append(" literal=").append(i.getWideLiteral());
            if (instruction instanceof OffsetInstruction i) line.append(" offset=").append(i.getCodeOffset());
            line.append(' ').append(reference(instruction));
            lines.add(line.toString());
        }
        return lines;
    }

    static void verifyEmbeddedAdBody(Map<String, ClassDef> stock, Map<String, ClassDef> patched, boolean enabled) {
        var original = describe(embeddedAdPredicate(stock.get(EMBEDDED_AD_OWNER)).getImplementation().getInstructions());
        var current = describe(embeddedAdPredicate(patched.get(EMBEDDED_AD_OWNER)).getImplementation().getInstructions());
        require(current.subList(enabled ? 5 : 0, current.size()).equals(original), "Embedded-ad predicate body changed");
    }

    static void verifyHelper(Map<String, ClassDef> patched, ZipFile bundle, String type, boolean enabled) throws Exception {
        if (!patched.containsKey(type)) {
            require(!enabled, "Missing ad helper: " + type);
            return;
        }
        var entry = bundle.getEntry("extensions/spotify.mpe");
        require(entry != null, "Bundle lacks the extension");
        try (var input = bundle.getInputStream(entry)) {
            var dex = new DexBackedDexFile(Opcodes.forApi(35), ByteBuffer.wrap(input.readAllBytes()));
            var expected = dex.getClasses().stream().filter(c -> c.getType().equals(type)).findFirst().orElseThrow();
            require(Arrays.equals(canonical(expected), canonical(patched.get(type))), "Ad helper differs from bundle: " + type);
        }
    }

    public static void main(String[] args) throws Exception {
        require(args.length == 5 && Set.of("0", "1").contains(args[3]) && Set.of("0", "1").contains(args[4]),
                "Usage: VerifyAdsDex.java STOCK PATCHED BUNDLE BRAND_ADS_ENABLED PLAYER_ADS_ENABLED");
        var stock = load(args[0]);
        var patched = load(args[1]);
        boolean enabled = args[3].equals("1");
        boolean playerEnabled = args[4].equals("1");
        verifyHooks(patched.values(), enabled);
        verifyPlayerHooks(patched.values(), playerEnabled);
        verifyPlaybackHooks(patched.values(), playerEnabled);
        for (var type : MODELS) require(Arrays.equals(canonical(stock.get(type)), canonical(patched.get(type))),
                "Brand-ad model or protobuf list changed: " + type);
        verifyEmbeddedAdBody(stock, patched, playerEnabled);
        verifyPlaybackBodies(stock, patched, playerEnabled);
        for (var type : PLAYER_MODELS) require(Arrays.equals(canonical(stock.get(type)), canonical(patched.get(type))),
                "Player-ad model changed: " + type);
        try (var bundle = new ZipFile(args[2])) {
            verifyHelper(patched, bundle, HELPER, enabled);
            verifyHelper(patched, bundle, PLAYER_HELPER, playerEnabled);
        }
        System.out.println("Brand ads verified: selected=" + enabled + ", player ads=" + playerEnabled
                + ", native models unchanged");
    }
}
