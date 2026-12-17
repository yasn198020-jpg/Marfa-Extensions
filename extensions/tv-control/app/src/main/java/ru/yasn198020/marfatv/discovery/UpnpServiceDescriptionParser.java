package ru.yasn198020.marfatv.discovery;
import org.w3c.dom.Document;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashSet;
import java.util.Set;
public final class UpnpServiceDescriptionParser {
 private static final int MAX_XML_BYTES=65536;
 private UpnpServiceDescriptionParser(){}
 public static UpnpServiceDescription parse(InputStream input)throws Exception {
  if(input==null)throw new IllegalArgumentException("input");
  ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[4096];int n;
  while((n=input.read(b))!=-1){if(out.size()+n>MAX_XML_BYTES)throw new IOException("UPnP SCPD too large");out.write(b,0,n);}
  byte[] bytes=out.toByteArray();
  Document d=UpnpXml.newBuilder(bytes).parse(new java.io.ByteArrayInputStream(bytes));
  NodeList nodes=d.getElementsByTagNameNS("*","action");Set<String> actions=new LinkedHashSet<>();
  for(int i=0;i<nodes.getLength();i++){NodeList c=nodes.item(i).getChildNodes();for(int j=0;j<c.getLength();j++){Node x=c.item(j);String name=x.getLocalName()==null?x.getNodeName():x.getLocalName();if("name".equalsIgnoreCase(name)&&x.getTextContent()!=null&&!x.getTextContent().trim().isEmpty())actions.add(x.getTextContent().trim());}}
  return new UpnpServiceDescription(actions);
 }
}