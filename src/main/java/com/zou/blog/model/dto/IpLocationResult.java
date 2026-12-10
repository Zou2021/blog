package com.zou.blog.model.dto;

import lombok.Data;

/**
 * IP定位结果DTO
 * 对应接口盒子API返回的数据结构
 *
 * @author zxf
 * @version v1.0.0
 * @date 2026/4/1
 */
@Data
public class IpLocationResult {

    /**
     * 状态码(200成功，400错误)
     */
    private int code;

    /**
     * 消息内容或位置描述
     */
    private String msg;

    /**
     * 大洲名称
     */
    private String zhou;

    /**
     * 国家名称
     */
    private String guo;

    /**
     * 省级名称
     */
    private String sheng;

    /**
     * 市级名称
     */
    private String shi;

    /**
     * 区级名称(县级)
     */
    private String qu;

    /**
     * 运营商名称
     */
    private String isp;

    /**
     * 纬度坐标
     */
    private String lat;

    /**
     * 经度坐标
     */
    private String lon;

    /**
     * 国家代码
     */
    private String guocode;

    /**
     * 被查询的IP地址
     */
    private String ip;

    /**
     * 省级区划代码
     */
    private String shengcode;

    /**
     * 市级区划代码
     */
    private String shicode;

    /**
     * 区级区划代码
     */
    private String qucode;

    /**
     * 获取完整的地理位置字符串（省市区）
     * 例如：湖南省衡阳市蒸湘区
     *
     * @return 完整地理位置
     */
    public String getFullLocation() {
        StringBuilder location = new StringBuilder();

        // 添加省份
        if (isNotEmpty(sheng)) {
            location.append(sheng);
        }

        // 添加城市
        if (isNotEmpty(shi) && !"0".equals(shi)) {
            location.append(shi);
        }

        // 添加区县
        if (isNotEmpty(qu) && !"0".equals(qu)) {
            location.append(qu);
        }

        return location.toString();
    }

    /**
     * 获取简化的地理位置字符串（省市）
     * 例如：湖南省衡阳市
     *
     * @return 简化地理位置
     */
    public String getSimpleLocation() {
        StringBuilder location = new StringBuilder();

        // 添加省份
        if (isNotEmpty(sheng)) {
            location.append(sheng);
        }

        // 添加城市
        if (isNotEmpty(shi) && !"0".equals(shi)) {
            location.append(shi);
        }

        return location.toString();
    }

    /**
     * 获取带国家的完整地理位置
     * 例如：中国湖南省衡阳市蒸湘区
     *
     * @return 带国家的完整地理位置
     */
    public String getFullLocationWithCountry() {
        StringBuilder location = new StringBuilder();

        // 添加国家（如果是中国则不添加）
        if (isNotEmpty(guo) && !"中国".equals(guo)) {
            location.append(guo);
        }

        location.append(getFullLocation());
        return location.toString();
    }

    /**
     * 判断是否为中国IP
     *
     * @return true表示中国IP
     */
    public boolean isChinaIp() {
        return "中国".equals(guo);
    }

    /**
     * 判断字符串是否不为空
     */
    private boolean isNotEmpty(String str) {
        return str != null && !str.trim().isEmpty() && !"0".equals(str);
    }
}
