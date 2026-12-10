package com.zou.blog.service.miniapp;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import lombok.Data;

/** 会员 / 次数包订单（小程序虚拟支付）。金额单位分。 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class MiniappOrder {
    private Long id;
    private String outTradeNo;
    private Long userId;
    private String username;
    private String productId;
    private String productName;
    private Integer priceFen;
    private Integer paidFen;
    private Integer env;
    private String status;
    private String deliverSource;
    private String transactionId;
    private String createdAt;
    private String paidAt;
    private String deliveredAt;
    private String refundedAt;
    /** 最后变更时间（超时未支付 / 已取消时就是关闭时间） */
    private String updatedAt;

    public String getPriceText() {
        return MiniappOrder.yuan(priceFen);
    }

    public String getCreatedAtText() {
        return MiniappTimes.displaySeconds(createdAt);
    }

    public String getPaidAtText() {
        return MiniappTimes.displaySeconds(paidAt);
    }

    public String getDeliveredAtText() {
        return MiniappTimes.displaySeconds(deliveredAt);
    }

    public String getRefundedAtText() {
        return MiniappTimes.displaySeconds(refundedAt);
    }

    /** 实收：推送带了实付金额用实付，否则用标价。 */
    public String getPaidText() {
        return MiniappOrder.yuan(paidFen != null ? paidFen : priceFen);
    }

    /** 实付与标价不同（比如平台优惠）时为 true，页面上补一行标价。 */
    public boolean isPaidDiffers() {
        return paidFen != null && priceFen != null && !paidFen.equals(priceFen);
    }

    public String getDeliverSourceText() {
        if ("PUSH".equals(deliverSource)) return "发货推送";
        if (deliverSource == null) return "";
        return "查单补发";
    }

    public boolean isSandbox() {
        return env != null && env == 1;
    }

    public String getStatusText() {
        if ("DELIVERED".equals(status)) return "已到账";
        if ("REFUNDED".equals(status)) return "已退款";
        if ("EXPIRED".equals(status)) return "超时未支付";
        if ("CANCELLED".equals(status)) return "已取消";
        return "未支付";
    }

    /** 超时未支付 / 已取消：订单已关闭（之后收到付款仍会照常到账） */
    public boolean isClosed() {
        return "EXPIRED".equals(status) || "CANCELLED".equals(status);
    }

    public String getUpdatedAtText() {
        return MiniappTimes.displaySeconds(updatedAt);
    }

    /** 分 → 「12.00」。 */
    public static String yuan(Number fen) {
        if (fen == null) return "-";
        return String.format("%.2f", fen.longValue() / 100.0);
    }
}
