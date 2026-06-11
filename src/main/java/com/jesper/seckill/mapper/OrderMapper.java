package com.jesper.seckill.mapper;

import com.jesper.seckill.entity.OrderInfo;
import com.jesper.seckill.entity.SeckillOrder;
import org.apache.ibatis.annotations.*;

/**
 * Created by jiangyunxiong on 2018/5/23.
 */
@Mapper
public interface OrderMapper {


    @Select("select * from sk_order where request_id = #{requestId}")
    public SeckillOrder getOrderByRequestId(@Param("requestId") String requestId);


    /**
     * 通过@SelectKey使insert成功后返回主键id，也就是订单id
     * @param orderInfo
     * @return
     */
    @Insert("insert into sk_order_info(user_id, goods_id, goods_name, goods_count, goods_price, order_channel, status, create_date)values("
            + "#{userId}, #{goodsId}, #{goodsName}, #{goodsCount}, #{goodsPrice}, #{orderChannel},#{status},#{createDate} )")
    @SelectKey(keyColumn = "id", keyProperty = "id", resultType = long.class, before = false, statement = "select last_insert_id()")
    public long insert(OrderInfo orderInfo);


    @Insert("insert into sk_order (user_id, goods_id, order_id, request_id)values(#{userId}, #{goodsId}, #{orderId}, #{requestId})")
    public int insertSeckillOrder(SeckillOrder order);

    @Update("update sk_order_info set status = 1, pay_date = #{payDate} where id = #{orderId} and user_id = #{userId} and status = 0")
    public int payOrder(@Param("orderId") long orderId, @Param("userId") long userId, @Param("payDate") java.util.Date payDate);

    @Update("update sk_order_info set status = 6 where id = #{orderId} and status = 0")
    public int closeUnpaidOrder(@Param("orderId") long orderId);

    @Select("select * from sk_order_info where id = #{orderId}")
    public OrderInfo getOrderById(@Param("orderId")long orderId);

}
