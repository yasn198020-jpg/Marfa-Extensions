package ru.yasn198020.marfatv.discovery;
import org.xml.sax.InputSource;
import org.xml.sax.SAXNotRecognizedException;
import org.xml.sax.SAXNotSupportedException;
import java.io.IOException;
import java.io.StringReader;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;

/** Android-compatible, bounded and XXE-safe DOM builder for UPnP XML. */
final class UpnpXml {
 private UpnpXml() {}
 static DocumentBuilder newBuilder(byte[] xml) throws Exception {
  if(xml==null) throw new IllegalArgumentException("xml");
  rejectDoctype(xml);
  DocumentBuilderFactory f=DocumentBuilderFactory.newInstance();
  f.setNamespaceAware(true);
  // XInclude is disabled by default; some Android providers throw even when set false.
  f.setExpandEntityReferences(false);
  optionalFeature(f,"http://apache.org/xml/features/disallow-doctype-decl",true);
  optionalFeature(f,"http://xml.org/sax/features/external-general-entities",false);
  optionalFeature(f,"http://xml.org/sax/features/external-parameter-entities",false);
  optionalAttribute(f,"http://javax.xml.XMLConstants/property/accessExternalDTD","");
  optionalAttribute(f,"http://javax.xml.XMLConstants/property/accessExternalSchema","");
  DocumentBuilder b=f.newDocumentBuilder();
  b.setEntityResolver((publicId,systemId)->new InputSource(new StringReader("")));
  return b;
 }
 private static void optionalFeature(DocumentBuilderFactory f,String n,boolean v) {
  try { f.setFeature(n,v); }
  catch(ParserConfigurationException ignored) {}
  catch(SAXNotRecognizedException ignored) {}
  catch(SAXNotSupportedException ignored) {}
 }
 private static void optionalAttribute(DocumentBuilderFactory f,String n,String v) {
  try { f.setAttribute(n,v); }
  catch(IllegalArgumentException ignored) {}
  catch(UnsupportedOperationException ignored) {}
 }
 private static void rejectDoctype(byte[] b)throws IOException {
  for(int i=0;i<b.length;i++) if(ascii(b,i)||be(b,i)||le(b,i))
   throw new IOException("DOCTYPE запрещён в UPnP XML");
 }
 private static boolean ascii(byte[] b,int i) {
  byte[] t={'<','!','D','O','C','T','Y','P','E'};
  if(i+t.length>b.length)return false;
  for(int j=0;j<t.length;j++)if(b[i+j]!=t[j])return false;
  return true;
 }
 private static boolean be(byte[] b,int i) {
  byte[] t={'<','!','D','O','C','T','Y','P','E'};
  if(i+t.length*2>b.length)return false;
  for(int j=0;j<t.length;j++)if(b[i+j*2]!=t[j]||b[i+j*2+1]!=0)return false;
  return true;
 }
 private static boolean le(byte[] b,int i) {
  byte[] t={'<','!','D','O','C','T','Y','P','E'};
  if(i+t.length*2>b.length)return false;
  for(int j=0;j<t.length;j++)if(b[i+j*2]!=0||b[i+j*2+1]!=t[j])return false;
  return true;
 }
}