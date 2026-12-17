package ru.yasn198020.marfatv.discovery;

import org.w3c.dom.Document;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

public final class UpnpDeviceDescriptionParser {
    private static final int MAX_XML_BYTES = 65536;
    private UpnpDeviceDescriptionParser() { }

    public static DeviceDescription parse(InputStream input) throws Exception {
        if (input == null) throw new IllegalArgumentException("input");
        byte[] bytes = readBounded(input);
        DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
        f.setNamespaceAware(true);
        f.setXIncludeAware(false);
        f.setExpandEntityReferences(false);
        f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        f.setFeature("http://xml.org/sax/features/external-general-entities", false);
        f.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        // Use property names as strings: Android's XMLConstants may not expose
        // ACCESS_EXTERNAL_* even though newer desktop JDKs do.
        try { f.setAttribute("http://javax.xml.XMLConstants/property/accessExternalDTD", ""); } catch (Exception ignored) { }
        try { f.setAttribute("http://javax.xml.XMLConstants/property/accessExternalSchema", ""); } catch (Exception ignored) { }
        javax.xml.parsers.DocumentBuilder builder = f.newDocumentBuilder();
        builder.setEntityResolver((publicId, systemId) -> new InputSource(new java.io.StringReader("")));
        Document doc = builder.parse(new java.io.ByteArrayInputStream(bytes));
        NodeList devices = doc.getElementsByTagNameNS("*", "device");
        Node device = devices.getLength() > 0 ? devices.item(0) : doc.getDocumentElement();
        return new DeviceDescription(value(device, "friendlyName"), value(device, "manufacturer"),
                value(device, "modelName"), value(device, "modelNumber"),
                value(device, "modelDescription"), value(device, "UDN"), value(device, "deviceType"));
    }

    private static byte[] readBounded(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096]; int n;
        while ((n = in.read(buffer)) != -1) {
            if (out.size() + n > MAX_XML_BYTES) throw new IOException("UPnP description too large");
            out.write(buffer, 0, n);
        }
        return out.toByteArray();
    }
    private static String value(Node parent, String localName) {
        NodeList children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node n = children.item(i);
            String name = n.getLocalName() == null ? n.getNodeName() : n.getLocalName();
            if (localName.equalsIgnoreCase(name)) return n.getTextContent();
        }
        return null;
    }
}