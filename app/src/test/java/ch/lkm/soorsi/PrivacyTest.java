package ch.lkm.soorsi;

import static org.junit.Assert.*;

import java.nio.file.Path;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

public class PrivacyTest {
    private static final String ANDROID = "http://schemas.android.com/apk/res/android";

    private static Document xml(Path path) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        return factory.newDocumentBuilder().parse(path.toFile());
    }

    @Test public void keyboardRequestsNoPermissionsAndStaysOutOfBackups() throws Exception {
        Document manifest = xml(Path.of("src/main/AndroidManifest.xml"));
        assertEquals("the offline keyboard must not request permissions",
                0, manifest.getElementsByTagName("uses-permission").getLength());
        NodeList applications = manifest.getElementsByTagName("application");
        assertEquals(1, applications.getLength());
        Element application = (Element) applications.item(0);
        assertEquals("false", application.getAttributeNS(ANDROID, "allowBackup"));
        assertEquals("false", application.getAttributeNS(ANDROID, "fullBackupContent"));
        assertEquals("@xml/extraction", application.getAttributeNS(ANDROID, "dataExtractionRules"));
    }

    @Test public void extractionRulesExcludeLocalApplicationData() throws Exception {
        Document rules = xml(Path.of("src/main/res/xml/extraction.xml"));
        assertEquals("backup extraction must not include local vocabulary or settings",
                0, rules.getElementsByTagName("include").getLength());
        for (String section : new String[]{"cloud-backup", "device-transfer"}) {
            NodeList parents = rules.getElementsByTagName(section);
            assertEquals(section, 1, parents.getLength());
            Element parent = (Element) parents.item(0);
            assertTrue(section + " root", excludes(parent, "root"));
            assertTrue(section + " shared preferences", excludes(parent, "sharedpref"));
        }
    }

    private static boolean excludes(Element parent, String domain) {
        NodeList excludes = parent.getElementsByTagName("exclude");
        for (int i = 0; i < excludes.getLength(); i++) {
            Element exclude = (Element) excludes.item(i);
            if (domain.equals(exclude.getAttribute("domain")) && ".".equals(exclude.getAttribute("path"))) return true;
        }
        return false;
    }
}
