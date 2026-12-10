package com.zou.blog.service;

import com.total.ai.AiAdmission;
import com.zou.blog.util.IpParseUtil;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import javax.servlet.http.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.net.URI;
import java.util.*;

/** Signed, cookie-bound browser intent plus atomic IP/global budgets. The token is not a provider credential. */
@Component
public class PublicAiGuard {
 private final byte[] secret;
 private final Set<String> origins;
 private final AiAdmission chat=new AiAdmission(1000,8),comments=new AiAdmission(1500,8),images=new AiAdmission(60,4);
 private final com.github.benmanes.caffeine.cache.Cache<Integer,Integer> imageComments=
         com.github.benmanes.caffeine.cache.Caffeine.newBuilder().maximumSize(20000).expireAfterWrite(48,java.util.concurrent.TimeUnit.HOURS).build();
 public PublicAiGuard(@Value("${ai.security.public-csrf-secret:}")String configured,@Value("${ai.security.public-origins:http://localhost:8091,http://127.0.0.1:8091}")String allowed){
  if(configured==null||configured.isEmpty()){secret=new byte[32];new SecureRandom().nextBytes(secret);}else{if(configured.length()<32)throw new IllegalArgumentException("Public AI nonce secret is too short");secret=configured.getBytes(StandardCharsets.UTF_8);}
  origins=new HashSet<>(Arrays.asList(allowed.split(",")));
 }
 public String issue(String clientId){if(!validClient(clientId))return "";long hour=System.currentTimeMillis()/3600000L;return hour+"."+sign(clientId,hour);}
 public void verify(HttpServletRequest request){
  String source=request.getHeader("Origin");if(source==null||source.isEmpty())source=request.getHeader("Referer");
  try{URI u=URI.create(source==null?"":source);String origin=u.getScheme()+"://"+u.getAuthority();if(!origins.contains(origin)||u.getUserInfo()!=null)throw new IllegalArgumentException();}catch(Exception e){throw deny();}
  String client=null;if(request.getCookies()!=null)for(Cookie c:request.getCookies())if("blog_client_id".equals(c.getName()))client=c.getValue();
  String token=request.getHeader("X-AI-PAGE-TOKEN");if(token==null)token=request.getParameter("_ai_token");
  if(!validClient(client)||token==null||token.length()>160)throw deny();
  try{String[] parts=token.split("\\.",-1);if(parts.length!=2)throw new IllegalArgumentException();long hour=Long.parseLong(parts[0]),now=System.currentTimeMillis()/3600000L;if(hour>now||hour<now-23)throw new IllegalArgumentException();if(!MessageDigest.isEqual(parts[1].getBytes(StandardCharsets.US_ASCII),sign(client,hour).getBytes(StandardCharsets.US_ASCII)))throw new IllegalArgumentException();}
  catch(Exception e){throw deny();}
 }
 public AiAdmission.Lease article(HttpServletRequest request,String question){verify(request);return articleExecution(IpParseUtil.getIpAddr(request));}
 public AiAdmission.Lease articleExecution(String ip){try{return chat.acquire(ip,12,60,2);}catch(AiAdmission.Limit e){throw limited();}}
 public void articleImage(HttpServletRequest request,int units){verify(request);articleImage(IpParseUtil.getIpAddr(request),units);}
 public void articleImage(String ip,int units){try{images.count(ip,2,6,units);}catch(AiAdmission.Limit e){throw limited();}}
 public void comment(HttpServletRequest request,String content){verify(request);try{comments.count(IpParseUtil.getIpAddr(request),10,60);}catch(AiAdmission.Limit e){throw limited();}}
 /** Charged only after semantic routing requests pixels, once per saved comment across retries. */
 public void commentImage(com.zou.blog.model.domain.Comments comment){commentImage(comment,1);}
 public void commentImage(com.zou.blog.model.domain.Comments comment,int units){
  if(comment==null||comment.getId()==null)throw deny();
  String ip=comment.getIp()==null?"unknown":comment.getIp().split("\\|",2)[0].replaceFirst("^(?:guest|owner|ai):","");
  synchronized(imageComments){
   Integer charged=imageComments.getIfPresent(comment.getId());int additional=Math.max(0,units-(charged==null?0:charged));if(additional==0)return;
   try{images.count(ip,2,6,additional);}catch(AiAdmission.Limit e){throw limited();}
   imageComments.put(comment.getId(),units);
  }
 }
 private boolean validClient(String id){return id!=null&&id.length()>=8&&id.length()<=128&&id.matches("[A-Za-z0-9_-]+$");}
 private String sign(String client,long hour){try{Mac mac=Mac.getInstance("HmacSHA256");mac.init(new SecretKeySpec(secret,"HmacSHA256"));return Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal((client+"|"+hour).getBytes(StandardCharsets.UTF_8)));}catch(Exception e){throw new IllegalStateException("HMAC unavailable");}}
 private ResponseStatusException deny(){return new ResponseStatusException(HttpStatus.FORBIDDEN,"页面验证已更新，请保留输入内容并刷新后重试。");}
 private ResponseStatusException limited(){return new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"AI 请求频率或24小时体验额度已达上限，请稍后再试。");}
}
