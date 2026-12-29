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
import org.w3c.dom.NodeList;

/** The launcher icon is an adaptive icon whose mark no launcher mask can cut off. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 31, qualifiers = "w360dp-h800dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LauncherIconTest {
    private static final String ANDROID = "http://schemas.android.com/apk/res/android";
    // Every launcher mask leaves a circle of 66 dp in the middle of the 108 dp layers visible.
    private static final int SIZE = 108, SAFE_RADIUS = 33;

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

    @Test public void theAppIconAdaptsToTheLauncherMaskAndToTheTheme() throws Exception {
        ApplicationInfo app = RuntimeEnvironment.getApplication().getApplicationInfo();
        assertEquals(R.mipmap.ic_launcher, app.icon);
        Element application = (Element) xml("src/main/AndroidManifest.xml").getElementsByTagName("application").item(0);
        assertEquals("@mipmap/ic_launcher", application.getAttributeNS(ANDROID, "icon"));
        assertEquals("@mipmap/ic_launcher_round", application.getAttributeNS(ANDROID, "roundIcon"));
        Drawable icon = RuntimeEnvironment.getApplication().getDrawable(R.mipmap.ic_launcher);
        assertTrue(String.valueOf(icon.getClass()), icon instanceof AdaptiveIconDrawable);
        AdaptiveIconDrawable adaptive = (AdaptiveIconDrawable) icon;
        // The lake is the app's own colour, also behind the settings screens.
        ColorDrawable background = (ColorDrawable) adaptive.getBackground();
        assertEquals(RuntimeEnvironment.getApplication().getColor(R.color.lake), background.getColor());
        assertTrue(adaptive.getForeground() instanceof VectorDrawable);
        assertTrue(RuntimeEnvironment.getApplication().getDrawable(R.mipmap.ic_launcher_round) instanceof AdaptiveIconDrawable);
        for (String name : new String[]{"ic_launcher", "ic_launcher_round"}) {
            Document iconXml = xml("src/main/res/mipmap-anydpi-v26/" + name + ".xml");
            for (String layer : new String[]{"background", "foreground", "monochrome"}) {
                assertEquals(name + " needs a " + layer + " layer", 1,
                        iconXml.getElementsByTagName(layer).getLength());
            }
            Element monochrome = (Element) iconXml.getElementsByTagName("monochrome").item(0);
            assertEquals("@drawable/ic_launcher_monochrome", monochrome.getAttributeNS(ANDROID, "drawable"));
        }
    }

    @Test public void theMarkStaysInsideTheSafeCircleOnBothLayers() throws Exception {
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
        // The circles stay white and the hairline underline keeps its colour. Anti-aliasing
        // blends a pixel a little, so compare each channel within a small distance and
        // take the strongest pixel of the hairline.
        assertEquals(Color.WHITE, foreground.getPixel(27, 50) | 0xff000000);
        assertEquals(Color.WHITE, monochrome.getPixel(27, 50) | 0xff000000);
        int underline = strongest(foreground, 45, 70, 63, 74);
        assertTrue("the underline is drawn", Color.alpha(underline) >= 0x80);
        assertColour(0xff83EADF, underline);
        assertColour(Color.WHITE, strongest(monochrome, 45, 70, 63, 74));

        // A preview under the round mask, which is the smallest mask a launcher uses.
        Bitmap preview = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(preview);
        Path mask = new Path();
        mask.addCircle(SIZE / 2f, SIZE / 2f, 36, Path.Direction.CW);
        canvas.clipPath(mask);
        canvas.drawColor(RuntimeEnvironment.getApplication().getColor(R.color.lake));
        Drawable layer = RuntimeEnvironment.getApplication().getDrawable(R.drawable.ic_launcher_foreground);
        layer.setBounds(0, 0, SIZE, SIZE);
        layer.draw(canvas);
        File folder = new File("build/previews");
        folder.mkdirs();
        try (var out = new FileOutputStream(new File(folder, "launcher.png"))) {
            assertTrue(preview.compress(Bitmap.CompressFormat.PNG, 100, out));
        }
        assertEquals(RuntimeEnvironment.getApplication().getColor(R.color.lake), preview.getPixel(54, 20) | 0xff000000);
        // Outside the round mask nothing is painted, so a launcher sees no square corners.
        assertEquals(0, Color.alpha(preview.getPixel(2, 2)));
    }

    // The pixel with the most paint inside a rectangle.
    private static int strongest(Bitmap bitmap, int x0, int y0, int x1, int y1) {
        int best = 0;
        for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x++) {
            if (Color.alpha(bitmap.getPixel(x, y)) > Color.alpha(best)) best = bitmap.getPixel(x, y);
        }
        return best;
    }

    private static void assertColour(int expected, int actual) {
        // Coverage is checked separately; a hairline between two pixel rows only half covers each.
        assertTrue(String.format("#%08X vs #%08X", expected, actual), Math.abs(Color.red(expected) - Color.red(actual)) <= 8
                && Math.abs(Color.green(expected) - Color.green(actual)) <= 8
                && Math.abs(Color.blue(expected) - Color.blue(actual)) <= 8);
    }
}
