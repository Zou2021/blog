package com.total.ai;

import javax.imageio.*;
import javax.imageio.stream.ImageInputStream;
import org.w3c.dom.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;

/** Samples GIF frames for vision only; original animation is retained for capability checks. */
public final class ImageReferencePreview {
 private ImageReferencePreview(){}
 public static String forVision(String data){
  if(data.startsWith("data:image/svg+xml;"))throw new ImageOperationException("当前识图接口不能直接读取 SVG，请上传 PNG、JPEG 或 WebP 预览图。");
  if(!data.startsWith("data:image/gif;"))return data;
  ImageReader reader=null;
  try{
   byte[] bytes=Base64.getDecoder().decode(data.substring(data.indexOf(',')+1));if(bytes.length>20*1024*1024)throw new IOException();
   try(ImageInputStream in=ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))){
    Iterator<ImageReader> readers=ImageIO.getImageReadersByFormatName("gif");if(!readers.hasNext())throw new IOException();reader=readers.next();reader.setInput(in,false,false);
    int count=reader.getNumImages(true);Node stream=reader.getStreamMetadata().getAsTree("javax_imageio_gif_stream_1.0");Node logical=find(stream,"LogicalScreenDescriptor");int width=number(logical,"logicalScreenWidth"),height=number(logical,"logicalScreenHeight");
    if(count<1||count>256||width<1||height<1||(long)width*height*count>67108864L)throw new IOException();
    int samples=Math.min(8,count),columns=Math.min(4,samples),rows=(samples+columns-1)/columns;
    BufferedImage sheet=new BufferedImage(columns*256,rows*280,BufferedImage.TYPE_INT_RGB),canvas=new BufferedImage(width,height,BufferedImage.TYPE_INT_ARGB);Graphics2D target=sheet.createGraphics();target.setColor(Color.WHITE);target.fillRect(0,0,sheet.getWidth(),sheet.getHeight());target.setFont(new Font("SansSerif",Font.PLAIN,12));
    int sample=0;long elapsed=0;
    try{for(int i=0;i<count;i++){
     Node meta=reader.getImageMetadata(i).getAsTree("javax_imageio_gif_image_1.0"),desc=find(meta,"ImageDescriptor"),control=find(meta,"GraphicControlExtension");int left=number(desc,"imageLeftPosition"),top=number(desc,"imageTopPosition");String disposal=attribute(control,"disposalMethod");
     int fw=reader.getWidth(i),fh=reader.getHeight(i);if(fw<1||fh<1||left<0||top<0||fw>width||fh>height||(long)left+fw>width||(long)top+fh>height)throw new IOException();
     BufferedImage previous="restoreToPrevious".equals(disposal)?copy(canvas):null;BufferedImage frame=reader.read(i);Graphics2D paint=canvas.createGraphics();paint.drawImage(frame,left,top,null);paint.dispose();
     int wanted=samples==1?0:(int)Math.round(sample*(count-1d)/(samples-1));
     if(sample<samples&&i==wanted){int x=(sample%columns)*256,y=(sample/columns)*280;double scale=Math.min(256d/width,256d/height);target.drawImage(canvas,x+(256-(int)(width*scale))/2,y+(256-(int)(height*scale))/2,(int)(width*scale),(int)(height*scale),null);target.setColor(Color.DARK_GRAY);target.drawString("Frame "+(i+1)+" / "+count+"   "+elapsed+"ms",x+8,y+272);sample++;}
     elapsed+=number(control,"delayTime")*10L;
     if("restoreToBackgroundColor".equals(disposal)){Graphics2D clear=canvas.createGraphics();clear.setComposite(AlphaComposite.Clear);clear.fillRect(left,top,frame.getWidth(),frame.getHeight());clear.dispose();}else if(previous!=null)canvas=previous;
    }}finally{target.dispose();}
    ByteArrayOutputStream out=new ByteArrayOutputStream();if(!ImageIO.write(sheet,"jpeg",out))throw new IOException();return "data:image/jpeg;base64,"+Base64.getEncoder().encodeToString(out.toByteArray());
   }
  }catch(Exception e){if(e instanceof ImageOperationException)throw (ImageOperationException)e;throw new ImageOperationException("动图暂时无法读取或尺寸过大，请换一张图片重试。");}finally{if(reader!=null)reader.dispose();}
 }
 private static BufferedImage copy(BufferedImage source){BufferedImage copy=new BufferedImage(source.getWidth(),source.getHeight(),BufferedImage.TYPE_INT_ARGB);Graphics2D g=copy.createGraphics();g.drawImage(source,0,0,null);g.dispose();return copy;}
 private static Node find(Node root,String name){if(root==null)return null;if(root.getNodeName().equals(name))return root;for(Node child=root.getFirstChild();child!=null;child=child.getNextSibling()){Node n=find(child,name);if(n!=null)return n;}return null;}
 private static String attribute(Node n,String name){if(n==null||n.getAttributes()==null||n.getAttributes().getNamedItem(name)==null)return "";return n.getAttributes().getNamedItem(name).getNodeValue();}
 private static int number(Node n,String name){String v=attribute(n,name);return v.isEmpty()?0:Integer.parseInt(v);}
}
