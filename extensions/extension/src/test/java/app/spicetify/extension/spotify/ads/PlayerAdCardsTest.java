package app.spicetify.extension.spotify.ads;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Switch;
import app.spicetify.extension.spotify.settings.InstalledPatches;
import app.spicetify.extension.spotify.settings.PatchSettings;
import app.spicetify.extension.spotify.settings.SpicetifySettingsScreen;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowDialog;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE)
public class PlayerAdCardsTest {
    @Implements(value = InstalledPatches.class, isInAndroidSdk = false)
    public static class Capabilities {
        @Implementation public static boolean hidePlayerAdCards() { return true; }
    }

    @Before public void initialize() {
        var app = RuntimeEnvironment.getApplication();
        app.deleteSharedPreferences("spicetify_patch_settings");
        PatchSettings.initialize(app);
    }

    @Test public void suppressesOnlyPresentImageAdWhenEnabled() {
        assertFalse(PlayerAdCards.showImageBrandAd(true));
        assertFalse(PlayerAdCards.showImageBrandAd(false));
        PatchSettings.setHidePlayerAdCardsEnabled(false);
        assertTrue(PlayerAdCards.showImageBrandAd(true));
        assertFalse(PlayerAdCards.showImageBrandAd(false));
    }

    @Test public void suppressesEmbeddedAdWhenEnabled() {
        assertFalse(PlayerAdCards.showEmbeddedAd());
        PatchSettings.setHidePlayerAdCardsEnabled(false);
        assertTrue(PlayerAdCards.showEmbeddedAd());
    }

    @Test public void dropsVideoAdFormatWhenEnabled() {
        Object format = new Object();
        assertNull(PlayerAdCards.filterVideoAd(format));
        PatchSettings.setHidePlayerAdCardsEnabled(false);
        assertSame(format, PlayerAdCards.filterVideoAd(format));
        assertNull(PlayerAdCards.filterVideoAd(null));
    }

    @Test public void emptiesGetAdsResponseWhenEnabled() {
        var original = new p.ggf1("preroll", java.util.List.of("ad"));
        Object filtered = PlayerAdCards.filterGetAds(original);
        assertNotSame(original, filtered);
        assertEquals("preroll", ((p.ggf1) filtered).a);
        assertTrue(((p.ggf1) filtered).b.isEmpty());
        assertEquals(java.util.List.of("ad"), original.b);
        Object error = new Object();
        assertSame(error, PlayerAdCards.filterGetAds(error));
        assertNull(PlayerAdCards.filterGetAds(null));
        PatchSettings.setHidePlayerAdCardsEnabled(false);
        assertSame(original, PlayerAdCards.filterGetAds(original));
        assertSame(original, PlayerAdCards.filterVideoAd(original));
    }

    @Test public void playbackGateFollowsTheSetting() {
        assertTrue(PlayerAdCards.hidePlaybackAds());
        PatchSettings.setHidePlayerAdCardsEnabled(false);
        assertFalse(PlayerAdCards.hidePlaybackAds());
        PatchSettings.setHidePlayerAdCardsEnabled(true);
        assertTrue(PlayerAdCards.hidePlaybackAds());
    }

    @Test
    @Config(shadows = Capabilities.class)
    public void controlPersistsAcrossActivityRecreation() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup()) {
            Switch toggle = toggle(adsPage(controller.get()));
            assertNotNull(toggle);
            assertTrue(toggle.isChecked());
            toggle.performClick();
            assertFalse(PatchSettings.hidePlayerAdCardsEnabled());
        }
        try (var controller = Robolectric.buildActivity(Activity.class).setup()) {
            Switch toggle = toggle(adsPage(controller.get()));
            assertNotNull(toggle);
            assertFalse(toggle.isChecked());
        }
    }

    @Test public void uninstalledPatchHasNoControl() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup()) {
            assertNull(toggle(adsPage(controller.get())));
        }
    }

    private View adsPage(Activity activity) {
        SpicetifySettingsScreen.open(activity, SpicetifySettingsScreen.PAGE_ADS);
        return ShadowDialog.getLatestDialog().getWindow().getDecorView();
    }

    private Switch toggle(View view) {
        if (view instanceof Switch && view.getContentDescription() != null && view.getContentDescription().toString().startsWith("Hide player and playback ads. ")) return (Switch) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int index = 0; index < group.getChildCount(); index++) {
                Switch found = toggle(group.getChildAt(index));
                if (found != null) return found;
            }
        }
        return null;
    }
}
