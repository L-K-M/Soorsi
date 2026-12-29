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

    @Test public void keyboardRequestsOnlyInternetAndStaysOutOfBackups() throws Exception {
        Document manifest = xml(Path.of("src/main/AndroidManifest.xml"));
        NodeList permissions = manifest.getElementsByTagName("uses-permission");
        assertEquals("one permission, for the user's own Copywraith server", 1, permissions.getLength());
        assertEquals("android.permission.INTERNET",
                ((Element) permissions.item(0)).getAttributeNS(ANDROID, "name"));
        NodeList applications = manifest.getElementsByTagName("application");
        assertEquals(1, applications.getLength());
        Element application = (Element) applications.item(0);
        assertEquals("false", application.getAttributeNS(ANDROID, "allowBackup"));
        assertEquals("false", application.getAttributeNS(ANDROID, "fullBackupContent"));
        assertEquals("@xml/extraction", application.getAttributeNS(ANDROID, "dataExtractionRules"));
    }

    // CopywraithTest checks that this class stays silent until the user connects a server.
    @Test public void onlyTheCopywraithClassTouchesTheNetwork() throws Exception {
        try (var files = java.nio.file.Files.walk(Path.of("src/main/java"))) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                boolean network = new String(java.nio.file.Files.readAllBytes(file))
                        .matches("(?s).*(java\\.net\\.|javax\\.net|android\\.net\\.(?!Uri)|android\\.webkit|DownloadManager).*");
                assertEquals(file.toString(), file.endsWith("Copywraith.java"), network);
            }
        }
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
