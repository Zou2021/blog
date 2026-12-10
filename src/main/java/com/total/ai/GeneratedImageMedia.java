package com.total.ai;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.imageio.*;
import javax.imageio.stream.ImageInputStream;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.*;
import org.xml.sax.*;

/** Bounded media validation; animation/alpha/vector bytes are preserved, never flattened. */
public final class GeneratedImageMedia {
    public final byte[] bytes;
    public final String format,extension,contentType;
    public final int width,height,frames;
    public final int durationMs;
    public final boolean transparent;
    private GeneratedImageMedia(byte[] bytes,String format,int width,int height,int frames){this(bytes,format,width,height,frames,0,false);}
    private GeneratedImageMedia(byte[] bytes,String format,int width,int height,int frames,int durationMs,boolean transparent){this.durationMs=durationMs;this.transparent=transparent;this.bytes=bytes;this.format=format;this.extension="jpeg".equals(format)?"jpg":format;this.contentType="svg".equals(format)?"image/svg+xml":"image/"+format;this.width=width;this.height=height;this.frames=frames;}
    public static GeneratedImageMedia inspect(byte[] bytes)throws IOException{
        if(bytes==null||bytes.length<1||bytes.length>36*1024*1024)throw new IOException("Invalid media length");
        String beginning=new String(bytes,0,Math.min(bytes.length,512),StandardCharsets.UTF_8).replace("\uFEFF","").trim();
        if(beginning.startsWith("<svg")||beginning.startsWith("<?xml"))return svg(bytes);
        if(bytes.length>=30&&bytes[0]=='R'&&bytes[1]=='I'&&bytes[2]=='F'&&bytes[3]=='F'&&bytes[8]=='W'&&bytes[9]=='E'&&bytes[10]=='B'&&bytes[11]=='P')return webp(bytes);
        ImageReader reader=null;
        try(ImageInputStream input=ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))){
            Iterator<ImageReader> readers=ImageIO.getImageReaders(input);if(!readers.hasNext())throw new IOException("Unsupported image encoding");reader=readers.next();reader.setInput(input,false,true);
            String format=reader.getFormatName().toLowerCase(Locale.ROOT);if(format.equals("jpg"))format="jpeg";
            if(!Arrays.asList("png","jpeg","webp","gif").contains(format))throw new IOException("Unsupported image encoding");
            int width=reader.getWidth(0),height=reader.getHeight(0),frames="gif".equals(format)?reader.getNumImages(true):1;
            if("gif".equals(format)){Node logical=find(reader.getStreamMetadata().getAsTree("javax_imageio_gif_stream_1.0"),"LogicalScreenDescriptor");if(logical!=null){width=Integer.parseInt(logical.getAttributes().getNamedItem("logicalScreenWidth").getNodeValue());height=Integer.parseInt(logical.getAttributes().getNamedItem("logicalScreenHeight").getNodeValue());}}
            if(width<1||height<1||(long)width*height>16777216||frames<1||frames>64||(frames>1&&(long)width*height*frames>ImageRequestOptions.MAX_PIXELS))throw new IOException("Image dimensions exceed bounds");
            int duration=0;boolean transparent=false;
            for(int i=0;i<frames;i++){
                int frameWidth=reader.getWidth(i),frameHeight=reader.getHeight(i);if(frameWidth<1||frameHeight<1||frameWidth>width||frameHeight>height||(long)frameWidth*frameHeight>16777216)throw new IOException("Invalid frame dimensions");
                java.awt.image.BufferedImage decoded=reader.read(i);if(decoded==null)throw new IOException("Invalid image pixels");
                if(i==0&&decoded.getColorModel().hasAlpha())outer:for(int y=0;y<decoded.getHeight();y++)for(int x=0;x<decoded.getWidth();x++)if((decoded.getRGB(x,y)>>>24)<255){transparent=true;break outer;}
                if("gif".equals(format)){Node meta=reader.getImageMetadata(i).getAsTree("javax_imageio_gif_image_1.0");Node control=find(meta,"GraphicControlExtension");if(control!=null)duration+=Integer.parseInt(control.getAttributes().getNamedItem("delayTime").getNodeValue())*10;}
            }
            if("gif".equals(format)){Node logical=find(reader.getStreamMetadata().getAsTree("javax_imageio_gif_stream_1.0"),"LogicalScreenDescriptor");if(logical!=null){width=Integer.parseInt(logical.getAttributes().getNamedItem("logicalScreenWidth").getNodeValue());height=Integer.parseInt(logical.getAttributes().getNamedItem("logicalScreenHeight").getNodeValue());if((long)width*height*frames>ImageRequestOptions.MAX_PIXELS)throw new IOException("GIF canvas exceeds bounds");}}
            return new GeneratedImageMedia(bytes,format,width,height,frames,duration,transparent);
        }finally{if(reader!=null)reader.dispose();}
    }
    public void validateReference(){if(frames>1&&!"gif".equals(format))throw new ImageOperationException("目前不支持直接修改动画 WebP，请上传静态图片。");if("gif".equals(format))throw new ImageOperationException("目前官方接口不支持修改 GIF 动图，请上传 PNG、JPEG 或 WebP 静态图片。");if("svg".equals(format))throw new ImageOperationException("目前官方接口不支持把 SVG 作为改图输入，请先上传 PNG、JPEG 或 WebP 图片。");}
    private static GeneratedImageMedia webp(byte[] bytes)throws IOException{
        if(little(bytes,4,4)+8!=bytes.length)throw new IOException("Invalid WebP length");
        int width=0,height=0,frames=0;boolean transparent=false;
        for(long offset=12;offset+8<=bytes.length;){int at=(int)offset;long length=little(bytes,at+4,4);if(length<0||offset+8+length>bytes.length)throw new IOException("Invalid WebP chunk");String type=new String(bytes,at,4,StandardCharsets.US_ASCII);int d=at+8;
            if("VP8X".equals(type)&&length>=10){transparent=(bytes[d]&16)!=0;width=1+(int)little(bytes,d+4,3);height=1+(int)little(bytes,d+7,3);}
            if("VP8L".equals(type)&&length>=5&&bytes[d]==0x2f){transparent=(bytes[d+4]&16)!=0;width=1+((bytes[d+1]&255)|((bytes[d+2]&63)<<8));height=1+(((bytes[d+2]&192)>>6)|((bytes[d+3]&255)<<2)|((bytes[d+4]&15)<<10));}
            if("VP8 ".equals(type)&&length>=10&&(bytes[d+3]&255)==0x9d&&bytes[d+4]==1&&bytes[d+5]==0x2a){width=(int)little(bytes,d+6,2)&0x3fff;height=(int)little(bytes,d+8,2)&0x3fff;}
            if("ANMF".equals(type))frames++;
            offset+=8+length+(length&1);
        }
        frames=Math.max(1,frames);if(width<1||height<1||(long)width*height>16777216||frames>64||frames>1&&(long)width*height*frames>ImageRequestOptions.MAX_PIXELS)throw new IOException("Invalid WebP dimensions");return new GeneratedImageMedia(bytes,"webp",width,height,frames,0,transparent);
    }
    private static Node find(Node root,String name){if(root==null)return null;if(root.getNodeName().equals(name))return root;for(Node child=root.getFirstChild();child!=null;child=child.getNextSibling()){Node n=find(child,name);if(n!=null)return n;}return null;}
    private static long little(byte[] data,int offset,int size){long value=0;for(int i=0;i<size;i++)value|=(long)(data[offset+i]&255)<<(8*i);return value;}
    private static GeneratedImageMedia svg(byte[] bytes)throws IOException{
        if(bytes.length>2*1024*1024)throw new IOException("SVG exceeds size limit");
        try{
            DocumentBuilderFactory factory=DocumentBuilderFactory.newInstance();factory.setNamespaceAware(true);factory.setXIncludeAware(false);factory.setExpandEntityReferences(false);factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING,true);factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);factory.setFeature("http://xml.org/sax/features/external-general-entities",false);factory.setFeature("http://xml.org/sax/features/external-parameter-entities",false);factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD,"");factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA,"");
            javax.xml.parsers.DocumentBuilder builder=factory.newDocumentBuilder();builder.setErrorHandler(new org.xml.sax.helpers.DefaultHandler(){@Override public void fatalError(SAXParseException e)throws SAXException{throw e;}});
            Document document=builder.parse(new ByteArrayInputStream(bytes));Element root=document.getDocumentElement();
            if(!"svg".equals(root.getLocalName())||!"http://www.w3.org/2000/svg".equals(root.getNamespaceURI()))throw new IOException("Invalid SVG root");
            Deque<Node> queue=new ArrayDeque<>();queue.push(document);while(!queue.isEmpty()){Node current=queue.pop();if(current.getNodeType()==Node.PROCESSING_INSTRUCTION_NODE)throw new IOException("SVG processing instructions denied");for(Node child=current.getFirstChild();child!=null;child=child.getNextSibling())queue.push(child);}
            NodeList nodes=document.getElementsByTagName("*");if(nodes.getLength()>20000)throw new IOException("SVG complexity exceeds bounds");
            Set<String> blocked=new HashSet<>(Arrays.asList("script","foreignobject","iframe","image","audio","video","animate","animatetransform","animatemotion","set"));
            for(int i=0;i<nodes.getLength();i++){
                Element element=(Element)nodes.item(i);String name=element.getLocalName().toLowerCase(Locale.ROOT);
                if(!"http://www.w3.org/2000/svg".equals(element.getNamespaceURI())||blocked.contains(name))throw new IOException("Non-static SVG content denied");
                NamedNodeMap attrs=element.getAttributes();if(attrs.getLength()>128)throw new IOException("SVG attributes exceed bounds");
                for(int j=0;j<attrs.getLength();j++){
                    Node attr=attrs.item(j);String key=attr.getNodeName().toLowerCase(Locale.ROOT),value=attr.getNodeValue().trim().toLowerCase(Locale.ROOT);
                    if(key.equals("xml:base")||key.startsWith("on")||key.endsWith("href")&&!value.startsWith("#")||unsafeCss(value))throw new IOException("Unsafe SVG attribute");
                }
                if("style".equals(name)&&unsafeCss(element.getTextContent().toLowerCase(Locale.ROOT)))throw new IOException("Unsafe SVG style");
            }
            int width=dimension(root.getAttribute("width")),height=dimension(root.getAttribute("height"));
            if(width==0||height==0){String[] box=root.getAttribute("viewBox").trim().split("[ ,]+");if(box.length!=4)throw new IOException("SVG dimensions missing");width=dimension(box[2]);height=dimension(box[3]);}
            if(width<1||height<1||width>3840||height>3840||(long)width*height>ImageRequestOptions.MAX_PIXELS)throw new IOException("SVG dimensions exceed bounds");
            return new GeneratedImageMedia(bytes,"svg",width,height,1);
        }catch(IOException e){throw e;}catch(Exception e){throw new IOException("Invalid or unsafe SVG");}
    }
    private static int dimension(String text)throws IOException{if(text==null||text.trim().isEmpty()||text.trim().matches("[0-9.]+(?:%|cm|mm|in|pt|pc|em|ex)"))return 0;try{double n=Double.parseDouble(text.trim().replaceAll("px$",""));if(!Double.isFinite(n)||n<=0||n>3840)throw new IOException("Invalid SVG size");return (int)Math.ceil(n);}catch(NumberFormatException e){throw new IOException("Invalid SVG size");}}
    private static boolean unsafeCss(String value){
        if(value.contains("@import")||value.contains("javascript:")||value.contains("data:")||value.contains("expression(")||value.contains("\\"))return true;
        java.util.regex.Matcher refs=java.util.regex.Pattern.compile("url\\s*\\(([^)]*)\\)").matcher(value);
        while(refs.find()){String target=refs.group(1).trim().replaceAll("^[\"']|[\"']$","");if(!target.matches("#[a-z_][a-z0-9_.:-]*"))return true;}
        return false;
    }
}
