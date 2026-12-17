package ru.yasn198020.marfatv.discovery;
import org.w3c.dom.Document;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
public final class UpnpDeviceDescriptionParser {
 private static final int MAX_XML_BYTES=65536;
 private UpnpDeviceDescriptionParser(){}
 public static DeviceDescription parse(InputStream input)throws Exception {
  if(input==null)throw new IllegalArgumentException("input");
  byte[] bytes=readBounded(input);
  Document doc=UpnpXml.newBuilder(bytes).parse(new java.io.ByteArrayInputStream(bytes));
  NodeList devices=doc.getElementsByTagNameNS("*","device");
  Node device=devices.getLength()>0?devices.item(0):doc.getDocumentElement();
  List<UpnpService> services=new ArrayList<>();
  NodeList nodes=doc.getElementsByTagNameNS("*","service");
  for(int i=0;i<nodes.getLength();i++){Node n=nodes.item(i);services.add(new UpnpService(value(n,"serviceType"),value(n,"serviceId"),value(n,"SCPDURL"),value(n,"controlURL"),value(n,"eventSubURL")));}
  return new DeviceDescription(value(device,"friendlyName"),value(device,"manufacturer"),value(device,"modelName"),value(device,"modelNumber"),value(device,"modelDescription"),value(device,"UDN"),value(device,"deviceType"),services);
 }
 private static byte[] readBounded(InputStream in)throws IOException {
  ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[4096];int n;
  while((n=in.read(b))!=-1){if(out.size()+n>MAX_XML_BYTES)throw new IOException("UPnP description too large");out.write(b,0,n);}
  return out.toByteArray();
 }
 private static String value(Node p,String local) {
  NodeList c=p.getChildNodes();for(int i=0;i<c.getLength();i++){Node n=c.item(i);String name=n.getLocalName()==null?n.getNodeName():n.getLocalName();if(local.equalsIgnoreCase(name))return n.getTextContent();}
  return null;
 }
}