package com.jesper.seckill.controller;

import com.jesper.seckill.dto.GoodsDto;
import com.jesper.seckill.entity.OrderInfo;
import com.jesper.seckill.entity.User;
import com.jesper.seckill.result.CodeMsg;
import com.jesper.seckill.result.Result;
import com.jesper.seckill.service.GoodsService;
import com.jesper.seckill.service.OrderService;
import com.jesper.seckill.vo.GoodsVo;
import com.jesper.seckill.vo.OrderVo;
import com.jesper.seckill.vo.OrderDetailVo;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

/**
 * Created by jiangyunxiong on 2018/5/28.
 */
@Controller
@RequestMapping("/order")
public class OrderController {

    @Autowired
    OrderService orderService;

    @Autowired
    GoodsService goodsService;

    @RequestMapping("/detail")
    @ResponseBody
    public Result<OrderDetailVo> info(Model model, User user,
                                      @RequestParam("orderId") long orderId) {
        if(user == null) {
            return Result.error(CodeMsg.SESSION_ERROR);
        }
        OrderInfo order = orderService.getOrderById(orderId);
        if(order == null) {
            return Result.error(CodeMsg.ORDER_NOT_EXIST);
        }
        long goodsId = order.getGoodsId();
        GoodsDto goodsDto = goodsService.getGoodsDtoByGoodsId(goodsId);
        GoodsVo goods = GoodsVo.fromDto(goodsDto);
        OrderDetailVo vo = new OrderDetailVo();
        vo.setOrder(OrderVo.fromEntity(order));
        vo.setGoods(goods);
        return Result.success(vo);
    }

    @RequestMapping(value = "/pay", method = RequestMethod.POST)
    @ResponseBody
    public Result<OrderVo> pay(User user, @RequestParam("orderId") long orderId) {
        if(user == null) {
            return Result.error(CodeMsg.SESSION_ERROR);
        }
        try {
            OrderInfo order = orderService.payOrder(user, orderId);
            if (order == null) {
                return Result.error(CodeMsg.ORDER_PAY_FAIL);
            }
            return Result.success(OrderVo.fromEntity(order));
        } catch (Exception e) {
            return Result.error(CodeMsg.ORDER_PAY_FAIL);
        }
    }

}
