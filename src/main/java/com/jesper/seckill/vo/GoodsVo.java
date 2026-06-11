package com.jesper.seckill.vo;

import com.jesper.seckill.dto.GoodsDto;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * 商品前端展示对象。
 */
public class GoodsVo {
    private Long id;
    private String goodsName;
    private String goodsTitle;
    private String goodsImg;
    private String goodsDetail;
    private Double goodsPrice;
    private Integer goodsStock;
    private Double seckillPrice;
    private Integer stockCount;
    private Date startDate;
    private Date endDate;
    private Integer version;

    public static GoodsVo fromDto(GoodsDto dto) {
        if (dto == null) {
            return null;
        }
        GoodsVo vo = new GoodsVo();
        vo.setId(dto.getId());
        vo.setGoodsName(dto.getGoodsName());
        vo.setGoodsTitle(dto.getGoodsTitle());
        vo.setGoodsImg(dto.getGoodsImg());
        vo.setGoodsDetail(dto.getGoodsDetail());
        vo.setGoodsPrice(dto.getGoodsPrice());
        vo.setGoodsStock(dto.getGoodsStock());
        vo.setSeckillPrice(dto.getSeckillPrice());
        vo.setStockCount(dto.getStockCount());
        vo.setStartDate(dto.getStartDate());
        vo.setEndDate(dto.getEndDate());
        vo.setVersion(dto.getVersion());
        return vo;
    }

    public static List<GoodsVo> fromDtoList(List<GoodsDto> dtoList) {
        if (dtoList == null) {
            return null;
        }
        List<GoodsVo> voList = new ArrayList<GoodsVo>(dtoList.size());
        for (GoodsDto dto : dtoList) {
            voList.add(fromDto(dto));
        }
        return voList;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getGoodsName() {
        return goodsName;
    }

    public void setGoodsName(String goodsName) {
        this.goodsName = goodsName;
    }

    public String getGoodsTitle() {
        return goodsTitle;
    }

    public void setGoodsTitle(String goodsTitle) {
        this.goodsTitle = goodsTitle;
    }

    public String getGoodsImg() {
        return goodsImg;
    }

    public void setGoodsImg(String goodsImg) {
        this.goodsImg = goodsImg;
    }

    public String getGoodsDetail() {
        return goodsDetail;
    }

    public void setGoodsDetail(String goodsDetail) {
        this.goodsDetail = goodsDetail;
    }

    public Double getGoodsPrice() {
        return goodsPrice;
    }

    public void setGoodsPrice(Double goodsPrice) {
        this.goodsPrice = goodsPrice;
    }

    public Integer getGoodsStock() {
        return goodsStock;
    }

    public void setGoodsStock(Integer goodsStock) {
        this.goodsStock = goodsStock;
    }

    public Double getSeckillPrice() {
        return seckillPrice;
    }

    public void setSeckillPrice(Double seckillPrice) {
        this.seckillPrice = seckillPrice;
    }

    public Integer getStockCount() {
        return stockCount;
    }

    public void setStockCount(Integer stockCount) {
        this.stockCount = stockCount;
    }

    public Date getStartDate() {
        return startDate;
    }

    public void setStartDate(Date startDate) {
        this.startDate = startDate;
    }

    public Date getEndDate() {
        return endDate;
    }

    public void setEndDate(Date endDate) {
        this.endDate = endDate;
    }

    public Integer getVersion() {
        return version;
    }

    public void setVersion(Integer version) {
        this.version = version;
    }
}
