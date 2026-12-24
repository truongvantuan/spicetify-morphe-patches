package app.spicetify.extension.spotify.ads;

import app.spicetify.extension.spotify.settings.PatchSettings;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.Collections;
import java.util.List;

public final class PlayerAdCards {
    private PlayerAdCards() {}

    public static boolean showImageBrandAd(boolean present) {
        return present && !PatchSettings.hidePlayerAdCardsEnabled();
    }

    public static int showImageBrandAdSection(int sectionType) {
        return PatchSettings.hidePlayerAdCardsEnabled() ? 0 : sectionType;
    }

    public static boolean showEmbeddedAd() {
        return !PatchSettings.hidePlayerAdCardsEnabled();
    }

    /** Whether the interrupted-video-ad controller and slide-up slot stream may run. */
    public static boolean hidePlaybackAds() {
        return PatchSettings.hidePlayerAdCardsEnabled();
    }

    /** Drops the selected video-ad media format before any video ad UI prepares or renders it. */
    public static Object filterVideoAd(Object format) {
        return hidePlaybackAds() ? null : format;
    }

    /**
     * Empties a successful GetAds response before callers see its ad queue. The ad classes are
     * obfuscated app classes the extension does not compile against, so this keeps the original
     * wrapper and replaces only its public list through its public constructor.
     */
    public static Object filterGetAds(Object result) {
        if (result == null || !hidePlaybackAds() || !result.getClass().getName().equals("p.ggf1")) {
            return result;
        }
        try {
            Class<?> type = result.getClass();
            Field idField = type.getField("a");
            Object id = idField.get(result);
            Constructor<?> constructor = type.getConstructor(String.class, List.class);
            return constructor.newInstance(id, Collections.emptyList());
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unexpected) {
            // Keep the response intact if the app's wrapper shape differs; the caller still runs.
            return result;
        }
    }
}
