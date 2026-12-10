package com.zou.blog.service.miniapp;

import lombok.Data;

/** 订单分页 + 近 24 小时 / 30 天到账金额（分，只算现网）。 */
@Data
public class MiniappOrderPage {
    private MiniappPage<MiniappOrder> page;
    private long revenueFen24h;
    private long revenueFen30d;

    public String getRevenue24hText() { return MiniappOrder.yuan(revenueFen24h); }
    public String getRevenue30dText() { return MiniappOrder.yuan(revenueFen30d); }
}
