package ru.yasn198020.marfatv.discovery;
import org.w3c.dom.*;import java.io.*;import java.util.*;import javax.xml.parsers.*;
public final class UpnpServiceDescriptionParser {
 private static final int MAX=65536; private UpnpServiceDescriptionParser(){}
 public static UpnpServiceDescription parse(InputStream in)throws Exception{
  if(in==null)throw new IllegalArgumentException("input"); ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[4096];int n;
  while((n=in.read(b))!=-1){if(out.size()+n>MAX)throw new IOException("UPnP SCPD too large");out.write(b,0,n);}
  DocumentBuilderFactory f=DocumentBuilderFactory.newInstance();f.setNamespaceAware(true);/* Android's parser does not implement XInclude; it is disabled by default, so do not call setXIncludeAware(false). */f.setExpandEntityReferences(false);
  f.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);f.setFeature("http://xml.org/sax/features/external-general-entities",false);f.setFeature("http://xml.org/sax/features/external-parameter-entities",false);
  try{f.setAttribute("http://javax.xml.XMLConstants/property/accessExternalDTD","");}catch(Exception ignored){}
  try{f.setAttribute("http://javax.xml.XMLConstants/property/accessExternalSchema","");}catch(Exception ignored){}
  Document d=f.newDocumentBuilder().parse(new ByteArrayInputStream(out.toByteArray()));NodeList nodes=d.getElementsByTagNameNS("*","action");Set<String> actions=new LinkedHashSet<>();
  for(int i=0;i<nodes.getLength();i++){NodeList c=nodes.item(i).getChildNodes();for(int j=0;j<c.getLength();j++){Node x=c.item(j);String name=x.getLocalName()==null?x.getNodeName():x.getLocalName();if("name".equalsIgnoreCase(name)&&x.getTextContent()!=null&&!x.getTextContent().trim().isEmpty())actions.add(x.getTextContent().trim());}}
  return new UpnpServiceDescription(actions);
 }
}