package ch.lkm.soorsi;

import static org.junit.Assert.*;

import android.content.pm.ApplicationInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Path;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.VectorDrawable;
import java.io.File;
import java.io.FileOutputStream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

/** The launcher icon is an adaptive icon with the original mark, which no launcher mask or night mode changes. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LauncherIconTest {
    private static final String ANDROID = "http://schemas.android.com/apk/res/android";
    private static final String DAY = "w360dp-h800dp-mdpi", NIGHT = "w360dp-h800dp-night-mdpi";
    // Every launcher mask leaves a circle of 66 dp in the middle of the 108 dp layers visible.
    private static final int SIZE = 108, SAFE_RADIUS = 33;
    // The teal of the day palette, and the underline of the mark. The launcher keeps both when
    // the settings palette turns dark.
    private static final int TEAL = 0xff006A72, UNDERLINE = 0xff83EADF;

    private static Document xml(String path) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        return factory.newDocumentBuilder().parse(new File(path));
    }

    private static Bitmap render(Drawable layer) {
        layer.setBounds(0, 0, SIZE, SIZE);
        Bitmap bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        layer.draw(new Canvas(bitmap));
        return bitmap;
    }

    private static void assertInsideSafeZone(Bitmap layer, String name) {
        for (int y = 0; y < SIZE; y++) for (int x = 0; x < SIZE; x++) {
            if (Color.alpha(layer.getPixel(x, y)) == 0) continue;
            double dx = x + .5 - SIZE / 2d, dy = y + .5 - SIZE / 2d;
            assertTrue(name + " paints outside the safe circle at " + x + "," + y,
                    dx * dx + dy * dy <= SAFE_RADIUS * SAFE_RADIUS);
        }
    }

    /** The opaque pixels along a direction through a point that lies inside the paint. */
    private static int opaqueSpan(Bitmap bitmap, int x, int y, int dx, int dy) {
        if (Color.alpha(bitmap.getPixel(x, y)) < 250) return 0;
        int span = 1;
        for (int sign = -1; sign <= 1; sign += 2) {
            for (int i = 1; Color.alpha(bitmap.getPixel(x + sign * i * dx, y + sign * i * dy)) >= 250; i++) span++;
        }
        return span;
    }

    private static void assertColour(int expected, int actual) {
        // Anti-aliasing blends a pixel a little, so compare each channel within a small distance.
        assertTrue(String.format("#%08X vs #%08X", expected, actual), Math.abs(Color.red(expected) - Color.red(actual)) <= 8
                && Math.abs(Color.green(expected) - Color.green(actual)) <= 8
                && Math.abs(Color.blue(expected) - Color.blue(actual)) <= 8);
    }

    private static double luminance(int colour) {
        double r = channel(Color.red(colour)), g = channel(Color.green(colour)), b = channel(Color.blue(colour));
        return .2126 * r + .7152 * g + .0722 * b;
    }

    private static double channel(int c) {
        double s = c / 255d;
        return s <= .04045 ? s / 12.92 : Math.pow((s + .055) / 1.055, 2.4);
    }

    private static double contrast(int a, int b) {
        double x = luminance(a), y = luminance(b);
        return (Math.max(x, y) + .05) / (Math.min(x, y) + .05);
    }

    @Test @Config(sdk = 31, qualifiers = DAY)
    public void theAppIconAdaptsToTheLauncherMaskAndToTheTheme() throws Exception {
        ApplicationInfo app = RuntimeEnvironment.getApplication().getApplicationInfo();
        assertEquals(R.mipmap.ic_launcher, app.icon);
        Element application = (Element) xml("src/main/AndroidManifest.xml").getElementsByTagName("application").item(0);
        assertEquals("@mipmap/ic_launcher", application.getAttributeNS(ANDROID, "icon"));
        assertEquals("@mipmap/ic_launcher_round", application.getAttributeNS(ANDROID, "roundIcon"));
        Drawable icon = RuntimeEnvironment.getApplication().getDrawable(R.mipmap.ic_launcher);
        assertTrue(String.valueOf(icon.getClass()), icon instanceof AdaptiveIconDrawable);
        AdaptiveIconDrawable adaptive = (AdaptiveIconDrawable) icon;
        assertTrue(adaptive.getBackground() instanceof ColorDrawable);
        assertEquals(TEAL, ((ColorDrawable) adaptive.getBackground()).getColor());
        assertTrue(adaptive.getForeground() instanceof VectorDrawable);
        assertTrue(RuntimeEnvironment.getApplication().getDrawable(R.mipmap.ic_launcher_round) instanceof AdaptiveIconDrawable);
        // The background has a colour of its own, not one of the settings palette.
        assertNotEquals(R.color.lake, R.color.launcher);
        for (String name : new String[]{"ic_launcher", "ic_launcher_round"}) {
            Document iconXml = xml("src/main/res/mipmap-anydpi-v26/" + name + ".xml");
            for (String layer : new String[]{"background", "foreground", "monochrome"}) {
                assertEquals(name + " needs a " + layer + " layer", 1,
                        iconXml.getElementsByTagName(layer).getLength());
            }
            assertEquals("@color/launcher", ((Element) iconXml.getElementsByTagName("background").item(0))
                    .getAttributeNS(ANDROID, "drawable"));
            Element monochrome = (Element) iconXml.getElementsByTagName("monochrome").item(0);
            assertEquals("@drawable/ic_launcher_monochrome", monochrome.getAttributeNS(ANDROID, "drawable"));
        }
    }

    @Test @Config(sdk = 31, qualifiers = DAY)
    public void theMarkKeepsItsWeightInsideTheSafeCircleOnBothLayers() throws Exception {
        Bitmap foreground = render(RuntimeEnvironment.getApplication().getDrawable(R.drawable.ic_launcher_foreground));
        Bitmap monochrome = render(RuntimeEnvironment.getApplication().getDrawable(R.drawable.ic_launcher_monochrome));
        assertInsideSafeZone(foreground, "foreground");
        assertInsideSafeZone(monochrome, "monochrome");
        // Both layers draw the same mark; only the colours differ.
        int painted = 0;
        for (int y = 0; y < SIZE; y++) for (int x = 0; x < SIZE; x++) {
            assertEquals(x + "," + y, Color.alpha(foreground.getPixel(x, y)), Color.alpha(monochrome.getPixel(x, y)));
            painted += Color.alpha(foreground.getPixel(x, y)) > 0 ? 1 : 0;
        }
        assertTrue("the mark must be visible", painted > SIZE);
        // The circles keep their stroke of 7 units, scaled by 0.9, and the underline its 5.
        for (Bitmap layer : new Bitmap[]{foreground, monochrome}) {
            int circle = opaqueSpan(layer, 27, 50, 1, 0);
            int underline = opaqueSpan(layer, 54, 72, 0, 1);
            assertTrue("circle stroke " + circle + " px", circle >= 5 && circle <= 7);
            assertTrue("underline " + underline + " px thick", underline >= 4 && underline <= 5);
        }
        assertEquals(Color.WHITE, foreground.getPixel(27, 50) | 0xff000000);
        assertEquals(Color.WHITE, monochrome.getPixel(27, 50) | 0xff000000);
        assertEquals(UNDERLINE, foreground.getPixel(54, 72) | 0xff000000);
        assertEquals(Color.WHITE, monochrome.getPixel(54, 72) | 0xff000000);
    }

    @Test @Config(sdk = 31, qualifiers = DAY)
    public void theLauncherIconKeepsItsTealByDay() throws Exception {
        checkRenderedIcon("launcher.png");
    }

    @Test @Config(sdk = 31, qualifiers = NIGHT)
    public void theLauncherIconKeepsItsTealAtNight() throws Exception {
        // The settings palette turns dark with the system. The launcher icon does not follow it
        // to the light lake, where white circles and the cyan underline would nearly vanish.
        int lake = RuntimeEnvironment.getApplication().getColor(R.color.lake);
        assertNotEquals(TEAL, lake);
        assertTrue(contrast(Color.WHITE, lake) < 2);
        checkRenderedIcon("launcher-night.png");
    }

    // The icon as a launcher shows it: the layers under the round mask, which is the smallest mask.
    private void checkRenderedIcon(String preview) throws Exception {
        Drawable icon = RuntimeEnvironment.getApplication().getDrawable(R.mipmap.ic_launcher);
        assertTrue(String.valueOf(icon.getClass()), icon instanceof AdaptiveIconDrawable);
        int background = ((ColorDrawable) ((AdaptiveIconDrawable) icon).getBackground()).getColor();
        assertEquals(TEAL, background);
        assertTrue("white on the background " + contrast(Color.WHITE, background), contrast(Color.WHITE, background) >= 4.5);
        assertTrue("underline on the background " + contrast(UNDERLINE, background), contrast(UNDERLINE, background) >= 3);
        Bitmap bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Path mask = new Path();
        mask.addCircle(SIZE / 2f, SIZE / 2f, 36, Path.Direction.CW);
        canvas.clipPath(mask);
        canvas.drawColor(background);
        Drawable layer = RuntimeEnvironment.getApplication().getDrawable(R.drawable.ic_launcher_foreground);
        layer.setBounds(0, 0, SIZE, SIZE);
        layer.draw(canvas);
        assertEquals(TEAL, bitmap.getPixel(54, 20) | 0xff000000);
        assertEquals(Color.WHITE, bitmap.getPixel(27, 50) | 0xff000000);
        assertColour(UNDERLINE, bitmap.getPixel(54, 72) | 0xff000000);
        // The underline is solid here, not a hairline: the pixel is fully painted.
        assertEquals(255, Color.alpha(bitmap.getPixel(54, 72)));
        // Outside the round mask nothing is painted, so a launcher sees no square corners.
        assertEquals(0, Color.alpha(bitmap.getPixel(2, 2)));
        File folder = new File("build/previews");
        folder.mkdirs();
        try (var out = new FileOutputStream(new File(folder, preview))) {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out));
        }
    }
}
