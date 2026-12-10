package com.zou.blog.util;

import com.alibaba.fastjson.JSON;
import com.zou.blog.config.IpApiConfig;
import com.zou.blog.model.dto.IpLocationResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestTemplate;

import javax.servlet.http.HttpServletRequest;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.List;
import java.util.Objects;

/**
 * ip解析工具
 * 使用接口盒子API获取定位信息（支持县级行政区划）
 *
 * @author zxf
 * @version v2.0.0
 * @date 2024/7/14 20:26
 */
@Slf4j
public class IpParseUtil {

    private static volatile IpApiConfig ipApiConfig;
    private static volatile RestTemplate restTemplate;

    /**
     * 初始化配置（在Spring容器启动后调用）
     */
    public static void init(IpApiConfig config, RestTemplate template) {
        ipApiConfig = config;
        restTemplate = template;
    }

    /**
     * 解析ip地址 - 使用接口盒子API（支持县级定位）
     *
     * @param ipStr 字符串类型ip 例:192.168.0.1
     * @return 返回结果形式(国家 | 区域 | 省份 | 城市 | 区县 | ISP) 例 [中国, 0, 湖南省, 衡阳市, 蒸湘区, 电信]
     */
    public static List<String> parse(String ipStr) {
        return parse(ipStr, null);
    }

    /**
     * 自定义解析ip地址 - 使用接口盒子API（支持县级定位）
     *
     * @param ipStr ip 字符串类型ip
     * @param index 想要获取的区间 例如:只想获取 省,市,区 index = [2,3,4]
     * @return 返回结果例 [湖南省, 衡阳市, 蒸湘区]
     */
    public static List<String> parse(String ipStr, int[] index) {
        IpLocationResult apiResult = parseByApi(ipStr);
        if (apiResult != null && apiResult.getCode() == 200) {
            List<String> regionList = convertApiResultToList(apiResult);
            log.info("接口盒子API定位成功，IP: {}, 位置: {}", ipStr, apiResult.getFullLocation());
            return selectRegionFields(regionList, index);
        }

        log.warn("接口盒子API调用失败或返回错误，IP定位不可用，IP: {}", ipStr);
        return selectRegionFields(Arrays.asList("0", "0", "0", "0", "0", "0"), index);
    }

    /**
     * 通过接口盒子API解析IP地址
     *
     * @param ipStr IP地址
     * @return IP定位结果
     */
    public static IpLocationResult parseByApi(String ipStr) {
        if (ipApiConfig == null || restTemplate == null
                || TextUtils.isBlank(ipApiConfig.getId())
                || TextUtils.isBlank(ipApiConfig.getKey())
                || TextUtils.isBlank(ipApiConfig.getUrl())) {
            log.debug("接口盒子API未配置，跳过API调用");
            return null;
        }

        // 检查是否为本地IP
        if (isLocalIp(ipStr)) {
            log.info("本地IP地址，使用默认测试IP: {}", ipStr);
            ipStr = "111.23.23.55"; // 默认使用湖南衡阳IP
        }

        try {
            // 构建请求URL
            StringBuilder urlBuilder = new StringBuilder(ipApiConfig.getUrl());
            urlBuilder.append("?id=").append(URLEncoder.encode(ipApiConfig.getId(), StandardCharsets.UTF_8.name()));
            urlBuilder.append("&key=").append(URLEncoder.encode(ipApiConfig.getKey(), StandardCharsets.UTF_8.name()));
            urlBuilder.append("&ip=").append(URLEncoder.encode(ipStr, StandardCharsets.UTF_8.name()));
            urlBuilder.append("&td=").append(ipApiConfig.getChannel());

            String url = urlBuilder.toString();
            log.debug("正在调用接口盒子IP定位API，IP: {}", ipStr);

            // 设置请求头
            HttpHeaders headers = new HttpHeaders();
            headers.add("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36");
            headers.add("Accept", "application/json");
            HttpEntity<String> requestEntity = new HttpEntity<>(headers);

            // 发送请求
            ResponseEntity<String> response = restTemplate.exchange(
                    url,
                    HttpMethod.GET,
                    requestEntity,
                    String.class
            );

            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                IpLocationResult result = JSON.parseObject(response.getBody(), IpLocationResult.class);
                if (result != null) {
                    result.setIp(ipStr); // 确保IP地址被设置
                }
                return result;
            }
        } catch (Exception e) {
            // 调用方负责按业务语义记录一次降级日志，避免同一失败重复 WARN/ERROR。
            log.debug("接口盒子API调用异常, IP: {}, 错误: {}", ipStr, e.getMessage());
        }

        return null;
    }

    /**
     * 将API返回结果转换为列表格式（兼容原有接口）
     * 格式: [国家, 区域, 省份, 城市, 区县, ISP]
     */
    private static List<String> convertApiResultToList(IpLocationResult result) {
        List<String> list = new ArrayList<>();
        list.add(result.getGuo() != null ? result.getGuo() : "0");           // 0: 国家
        list.add(result.getZhou() != null ? result.getZhou() : "0");         // 1: 大洲/区域
        list.add(result.getSheng() != null ? result.getSheng() : "0");       // 2: 省份
        list.add(result.getShi() != null ? result.getShi() : "0");           // 3: 城市
        list.add(result.getQu() != null ? result.getQu() : "0");             // 4: 区县（新增）
        list.add(result.getIsp() != null ? result.getIsp() : "0");           // 5: ISP
        return list;
    }

    private static List<String> selectRegionFields(List<String> regionList, int[] index) {
        if (index == null) {
            return regionList;
        }
        List<String> result = new ArrayList<>();
        for (int i : index) {
            if (i >= 0 && i < regionList.size()) {
                result.add(regionList.get(i));
            }
        }
        return result;
    }

    /**
     * 判断是否为本地IP
     */
    private static boolean isLocalIp(String ip) {
        return Objects.equals(ip, "0:0:0:0:0:0:0:1") ||
                Objects.equals(ip, "127.0.0.1") ||
                Objects.equals(ip, "localhost");
    }


    /**
     * 获取IP方法
     *
     * @author zxf
     */
    public static String getIpAddr(HttpServletRequest request) {
        if (request == null) {
            return "unknown";
        }
        String remoteAddress = request.getRemoteAddr();
        // Nginx reaches the application over loopback and overwrites this
        // single header with $remote_addr. Forwarded/X-Forwarded-For are not
        // trusted because a public client can prepend arbitrary values.
        if (isLoopback(remoteAddress)) {
            String realIp = singleRealIp(request);
            if (realIp != null) {
                return realIp;
            }
        }
        return TextUtils.isBlank(remoteAddress) ? "unknown" : remoteAddress.trim();
    }

    private static boolean isLoopback(String value) {
        return "127.0.0.1".equals(value) || "::1".equals(value)
                || "0:0:0:0:0:0:0:1".equals(value);
    }

    private static String singleRealIp(HttpServletRequest request) {
        Enumeration<String> values = request.getHeaders("X-Real-IP");
        if (values == null || !values.hasMoreElements()) {
            return null;
        }
        String value = values.nextElement();
        if (values.hasMoreElements() || value == null || value.length() > 45
                || !value.equals(value.trim())) {
            return null;
        }
        return value.indexOf(':') >= 0 ? normalizedIpv6(value) : normalizedIpv4(value);
    }

    private static String normalizedIpv4(String value) {
        String[] parts = value.split("\\.", -1);
        if (parts.length != 4) {
            return null;
        }
        StringBuilder normalized = new StringBuilder(15);
        for (int index = 0; index < parts.length; index++) {
            String part = parts[index];
            if (part.isEmpty() || part.length() > 3
                    || (part.length() > 1 && part.charAt(0) == '0')) {
                return null;
            }
            int octet = 0;
            for (int digit = 0; digit < part.length(); digit++) {
                char character = part.charAt(digit);
                if (character < '0' || character > '9') {
                    return null;
                }
                octet = (octet * 10) + (character - '0');
            }
            if (octet > 255) {
                return null;
            }
            if (index > 0) {
                normalized.append('.');
            }
            normalized.append(octet);
        }
        return normalized.toString();
    }

    private static String normalizedIpv6(String value) {
        if (!value.matches("[0-9a-fA-F:.]{2,45}")) {
            return null;
        }
        try {
            InetAddress parsed = InetAddress.getByName(value);
            return parsed instanceof Inet6Address ? parsed.getHostAddress() : null;
        } catch (UnknownHostException invalidLiteral) {
            return null;
        }
    }

    /**
     * 获取完整的县级定位信息
     * 例如：湖南省衡阳市蒸湘区
     *
     * @param ipStr IP地址
     * @return 完整地理位置
     */
    public static String getFullLocation(String ipStr) {
        IpLocationResult result = parseByApi(ipStr);
        if (result != null && result.getCode() == 200) {
            String location = result.getFullLocation();
            if (!TextUtils.isBlank(location)) {
                return location;
            }
        }
        return "IP未知";
    }

    /**
     * 获取带国家的完整定位信息
     * 例如：中国湖南省衡阳市蒸湘区
     *
     * @param ipStr IP地址
     * @return 带国家的完整地理位置
     */
    public static String getFullLocationWithCountry(String ipStr) {
        IpLocationResult result = parseByApi(ipStr);
        if (result != null && result.getCode() == 200) {
            String location = result.getFullLocationWithCountry();
            if (!TextUtils.isBlank(location)) {
                return location;
            }
        }
        return "IP未知";
    }
}
