package ru.yasn198020.marfatv.discovery;

import org.w3c.dom.Document;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashSet;
import java.util.Set;
import javax.xml.parsers.DocumentBuilderFactory;

public final class UpnpServiceDescriptionParser {
    private static final int MAX_BYTES=65536;
    private UpnpServiceDescriptionParser() { }
    public static UpnpServiceDescription parse(InputStream input) throws Exception {
        if(input==null) throw new IllegalArgumentException("input");
        byte[] bytes=readBounded(input);
        DocumentBuilderFactory f=DocumentBuilderFactory.newInstance();
        f.setNamespaceAware(true); f.setXIncludeAware(false); f.setExpandEntityReferences(false);
        f.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);
        f.setFeature("http://xml.org/sax/features/external-general-entities",false);
        f.setFeature("http://xml.org/sax/features/external-parameter-entities",false);
        try { f.setAttribute("http://javax.xml.XMLConstants/property/accessExternalDTD",""); } catch(Exception ignored) { }
        try { f.setAttribute("http://javax.xml.XMLConstants/property/accessExternalSchema",""); } catch(Exception ignored) { }
        Document doc=f.newDocumentBuilder().parse(new java.io.ByteArrayInputStream(bytes));
        NodeList nodes=doc.getElementsByTagNameNS("*","action");
        Set<String> actions=new LinkedHashSet<>();
        for(int i=0;i<nodes.getLength();i++) {
            Node action=nodes.item(i); NodeList children=action.getChildNodes();
            for(int j=0;j<children.getLength();j++) {
                Node child=children.item(j); String name=child.getLocalName()==null?child.getNodeName():child.getLocalName();
                if("name".equalsIgnoreCase(name) && child.getTextContent()!=null && !child.getTextContent().trim().isEmpty()) actions.add(child.getTextContent().trim());
            }
        }
        return new UpnpServiceDescription(actions);
    }
    private static byte[] readBounded(InputStream in) throws IOException {
        ByteArrayOutputStream out=new ByteArrayOutputStream(); byte[] buffer=new byte[4096]; int n;
        while((n=in.read(buffer))!=-1) { if(out.size()+n>MAX_BYTES) throw new IOException("UPnP SCPD too large"); out.write(buffer,0,n); }
        return out.toByteArray();
    }
}